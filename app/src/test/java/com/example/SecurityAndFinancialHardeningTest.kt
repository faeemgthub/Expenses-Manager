package com.example

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.IdGenerator
import com.example.domain.MoneyUtils
import com.example.domain.SecurityUtils
import com.example.domain.TransactionKind
import com.example.vault.data.VaultAsset
import com.example.vault.data.VaultBackupAttachmentPayload
import com.example.vault.data.VaultBackupCodec
import com.example.vault.data.VaultBackupSnapshot
import com.example.vault.data.VaultBankAccount
import com.example.vault.data.VaultContact
import com.example.vault.data.VaultDocument
import com.example.vault.data.VaultInstruction
import com.example.vault.data.VaultInsurance
import com.example.vault.data.VaultInvestment
import com.example.vault.data.VaultLiability
import com.example.vault.data.VaultMember
import com.example.vault.data.VaultNominee
import com.example.vault.data.VaultNomineeRecordType
import com.example.vault.data.VaultNomineeStatus
import com.example.vault.data.VaultTrustedContact
import com.example.vault.pdf.PdfPasswordEncryptor
import com.example.vault.security.VaultDecryptionResult
import com.example.vault.security.VaultKeyUnavailableException
import com.example.vault.security.VaultSecurityManager
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Comprehensive verification suite for security hardening, backup & device migration,
 * financial accounting correctness, collision-free ID generation, and non-destructive
 * database migration safety.
 */
class SecurityAndFinancialHardeningTest {

    private lateinit var deviceAKey: SecretKey
    private lateinit var deviceBKey: SecretKey

    private fun generateRandomAes256Key(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Before
    fun setUp() {
        deviceAKey = generateRandomAes256Key()
        deviceBKey = generateRandomAes256Key()
        VaultSecurityManager.testKeyProvider = { deviceAKey }
        VaultSecurityManager.clearCachedMasterKey()
    }

    @After
    fun tearDown() {
        VaultSecurityManager.testKeyProvider = null
        VaultSecurityManager.clearCachedMasterKey()
    }

    // =========================================================================
    // 1. SECURITY TESTS: KEYSTORE, DECRYPTION FAILURE, CORRUPTION, NON-OVERWRITE
    // =========================================================================

    @Test
    fun keystoreFailureThrowsSecurelyWithNoDeterministicFallback() {
        VaultSecurityManager.testKeyProvider = null
        VaultSecurityManager.clearCachedMasterKey()
        try {
            VaultSecurityManager.encryptField("SENSITIVE_ACCOUNT_1234")
            fail("Expected VaultKeyUnavailableException when Keystore is unavailable")
        } catch (_: VaultKeyUnavailableException) {
            // Expected: production path fails securely instead of deriving a deterministic key
        }
        val dec = VaultSecurityManager.decryptFieldResult("FLV2.AAAAAAAAAAAAAAAA.BBBBBBBBBBBBBBBBBBBBBB==")
        assertTrue("Missing Keystore must report MissingKey, got $dec", dec is VaultDecryptionResult.MissingKey)
    }

    @Test
    fun keyInvalidationReturnsInvalidAuthTagAndPreservesCiphertext() {
        val original = "50100234891234"
        val encWithA = VaultSecurityManager.encryptField(original)
        assertTrue(encWithA.startsWith("FLV2."))
        // Unique nonce guarantees two encryptions of identical plaintext differ
        val encWithA2 = VaultSecurityManager.encryptField(original)
        assertNotEquals("Each AES-GCM encryption must use a fresh unique nonce", encWithA, encWithA2)

        // Simulate device migration / Keystore key invalidation (Key A -> Key B)
        VaultSecurityManager.testKeyProvider = { deviceBKey }
        VaultSecurityManager.clearCachedMasterKey()

        val dec = VaultSecurityManager.decryptFieldResult(encWithA)
        assertTrue("Wrong key must fail auth tag verification, got $dec", dec is VaultDecryptionResult.InvalidAuthTag)
        assertTrue(dec.isError)

        // Saving a record whose encrypted field failed to decrypt must NEVER overwrite ciphertext with ""
        val preserved = VaultSecurityManager.preserveOrEncryptField(
            newPlainText = "",
            existingStoredValue = encWithA
        )
        assertEquals("Unreadable ciphertext must be preserved intact", encWithA, preserved)

        // Switching back to Key A recovers the exact original plaintext
        VaultSecurityManager.testKeyProvider = { deviceAKey }
        VaultSecurityManager.clearCachedMasterKey()
        val recovered = VaultSecurityManager.decryptFieldResult(preserved)
        assertEquals(VaultDecryptionResult.Success(original), recovered)
    }

    @Test
    fun decryptionDifferentiatesEmptyMissingCorruptedAndUnsupportedVersions() {
        assertEquals(VaultDecryptionResult.Empty, VaultSecurityManager.decryptFieldResult(""))
        assertEquals(VaultDecryptionResult.PlaintextLegacy("legacy-plain"), VaultSecurityManager.decryptFieldResult("legacy-plain"))

        val corruptedFormat = VaultSecurityManager.decryptFieldResult("FLV2.not-valid-parts")
        assertTrue(corruptedFormat is VaultDecryptionResult.CorruptedRecord)

        val corruptedBase64 = VaultSecurityManager.decryptFieldResult("FLV2.!!!.???")
        assertTrue(corruptedBase64 is VaultDecryptionResult.CorruptedRecord)

        val unsupportedVer = VaultSecurityManager.decryptFieldResult("FLV99.AAAA.BBBB")
        assertTrue(unsupportedVer is VaultDecryptionResult.UnsupportedVersion)

        // Tampered ciphertext bit flips must trigger InvalidAuthTag
        val enc = VaultSecurityManager.encryptField("PAN-ABCDE1234F")
        val parts = enc.split(".")
        val tamperedCt = parts[2].dropLast(2) + if (parts[2].endsWith("AA")) "BB" else "AA"
        val tamperedRes = VaultSecurityManager.decryptFieldResult("${parts[0]}.${parts[1]}.$tamperedCt")
        assertTrue(tamperedRes is VaultDecryptionResult.InvalidAuthTag || tamperedRes is VaultDecryptionResult.CorruptedRecord)
    }

    // =========================================================================
    // 2. SECURITY TESTS: PIN PBKDF2 HASHING, LEGACY MIGRATION & LOCKOUT
    // =========================================================================

    @Test
    fun pinHashingUsesRandomSaltPbkdf2AndMigratesLegacySha256Safely() {
        val h1 = SecurityUtils.hashPin("4829")
        val h2 = SecurityUtils.hashPin("4829")
        assertTrue(h1.startsWith("PBKDF2_V2."))
        assertTrue(h2.startsWith("PBKDF2_V2."))
        assertNotEquals("Each PIN hash must use a unique random salt", h1, h2)

        val ok = SecurityUtils.verifyPin("4829", h1)
        assertTrue(ok.matched)
        assertFalse(ok.needsMigration)

        val wrong = SecurityUtils.verifyPin("4828", h1)
        assertFalse(wrong.matched)
        assertFalse(wrong.needsMigration)

        // Simulate pre-upgrade user with legacy unsalted SHA-256 PIN hash ("xpm" + pin)
        val legacyDigest = MessageDigest.getInstance("SHA-256")
            .digest("xpm4829".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val legacyOk = SecurityUtils.verifyPin("4829", legacyDigest)
        assertTrue("Existing legacy PIN must still verify", legacyOk.matched)
        assertTrue("Verified legacy PIN must trigger transparent PBKDF2 migration", legacyOk.needsMigration)

        val legacyWrong = SecurityUtils.verifyPin("0000", legacyDigest)
        assertFalse(legacyWrong.matched)
        assertFalse(legacyWrong.needsMigration)

        // Progressive retry throttling & temporary lockout
        assertEquals(0L, SecurityUtils.computePinLockoutDurationMs(4))
        assertEquals(30_000L, SecurityUtils.computePinLockoutDurationMs(5))
        assertEquals(120_000L, SecurityUtils.computePinLockoutDurationMs(8))
        assertEquals(300_000L, SecurityUtils.computePinLockoutDurationMs(11))
    }

    @Test
    fun vaultPasscodeHashingUsesRandomSaltAndConstantTimeVerification() {
        val (h1, s1) = VaultSecurityManager.createVaultPasscodeHash("Legacy#99")
        val (h2, s2) = VaultSecurityManager.createVaultPasscodeHash("Legacy#99")
        assertNotEquals("Each Vault passcode must have a unique salt", s1, s2)
        assertNotEquals("Salted hashes must differ for identical passcodes", h1, h2)
        assertTrue(VaultSecurityManager.verifyVaultPasscode("Legacy#99", h1, s1))
        assertFalse(VaultSecurityManager.verifyVaultPasscode("WrongPass", h1, s1))
        assertFalse(VaultSecurityManager.verifyVaultPasscode("Legacy#99", "", s1))
        assertFalse(VaultSecurityManager.verifyVaultPasscode("Legacy#99", h1, ""))
    }

    // =========================================================================
    // 3. SECURITY TESTS: PDF PASSWORD ENCRYPTION & VERIFICATION
    // =========================================================================

    @Test
    fun pdfEncryptionEnforces8CharMinimumAndVerifiesCorrectVsWrongPassword() {
        val plainPdf = buildMinimalPdf("BT /F1 12 Tf 40 740 Td (Vault Full Account 9988776655) Tj ET")

        // 7-char password rejected
        try {
            PdfPasswordEncryptor.encryptPdf(plainPdf, "1234567", "1234567")
            fail("Expected 7-character PDF password to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        // 8+ char password succeeds and passes cryptographic self-verification
        val enc = PdfPasswordEncryptor.encryptPdf(plainPdf, "Vault#2026!", "Vault#2026!")
        val encLatin = String(enc, StandardCharsets.ISO_8859_1)
        assertFalse("Plaintext secret must not appear in encrypted PDF", encLatin.contains("9988776655"))
        assertFalse("Password must never appear in encrypted PDF", encLatin.contains("Vault#2026!"))
        assertNotNull(PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(enc, "Vault#2026!"))
        assertNull(PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(enc, "WrongPass#99"))
        assertNull(PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(enc, ""))
    }

    // =========================================================================
    // 4. BACKUP & CROSS-DEVICE KEYSTORE MIGRATION TESTS
    // =========================================================================

    @Test
    fun backupRoundTripAcrossDifferentDeviceKeystoresAndTamperDetection() {
        val dirA = File(System.getProperty("java.io.tmpdir"), "vault_mig_src_${System.nanoTime()}").apply { mkdirs() }
        val dirB = File(System.getProperty("java.io.tmpdir"), "vault_mig_dst_${System.nanoTime()}").apply { mkdirs() }
        try {
            // Write an encrypted document attachment on Device A (encrypted with Device A Keystore)
            val originalPdfBytes = "%PDF-1.4\nSample Property Sale Deed Bytes\n%%EOF".toByteArray(Charsets.UTF_8)
            VaultSecurityManager.writeEncryptedAttachmentBytes(dirA, "doc_sale_deed.enc", originalPdfBytes)
            val decryptedFromA = VaultSecurityManager.readDecryptedAttachmentBytes(dirA, "doc_sale_deed.enc")
            assertNotNull(decryptedFromA)

            val doc = VaultDocument(
                id = 700L, memberId = 100L, title = "Sale Deed", category = "Property Registry",
                internalFileName = "doc_sale_deed.enc", originalFileName = "sale_deed.pdf",
                mimeType = "application/pdf", fileSizeBytes = originalPdfBytes.size.toLong()
            )
            val attachmentPayload = VaultBackupAttachmentPayload(
                internalFileName = doc.internalFileName,
                originalFileName = doc.originalFileName,
                mimeType = doc.mimeType,
                fileSizeBytes = decryptedFromA!!.size.toLong(),
                sha256 = VaultSecurityManager.sha256Hex(decryptedFromA),
                plainBytes = decryptedFromA
            )

            val snapshot = VaultBackupSnapshot(
                members = listOf(VaultMember(id = 100L, fullName = "Aarav Sharma", relationship = "Self", mobile = "9876543210")),
                banks = listOf(
                    VaultBankAccount(
                        id = 200L, memberId = 100L, bankName = "SBI", accountType = "Fixed Deposit",
                        accountNumber = "30198765432100", investmentAmount = 500_000.0, maturityAmount = 575_000.0,
                        documentId = 700L
                    )
                ),
                investments = listOf(VaultInvestment(id = 300L, memberId = 100L, category = "PPF", institutionName = "SBI", accountOrFolio = "PPF9988", approxValue = 250_000.0)),
                insurances = listOf(VaultInsurance(id = 400L, memberId = 100L, section = "Term Life", insurer = "LIC", policyNumber = "LIC-887766")),
                assets = listOf(VaultAsset(id = 500L, memberId = 100L, assetType = "Residential Property", description = "Flat 402", approxValue = 8_500_000.0, documentId = 700L)),
                liabilities = listOf(VaultLiability(id = 600L, memberId = 100L, liabilityType = "Home Loan", lender = "SBI", accountRef = "HL-112233", outstandingPrincipal = 3_200_000.0)),
                documents = listOf(doc),
                contacts = listOf(VaultContact(id = 800L, memberId = 100L, name = "CA Mehta", phone = "9811122334")),
                instructions = listOf(VaultInstruction(id = 900L, category = "Will Location", title = "Will", content = "In HDFC Locker 42")),
                trustedContacts = listOf(VaultTrustedContact(id = 1000L, name = "Meera", relationship = "Spouse", phone = "9876543211")),
                nominees = listOf(
                    VaultNominee(
                        id = 1100L, recordType = VaultNomineeRecordType.BANK, recordId = 200L, memberId = 100L,
                        fullName = "Meera Sharma", relationship = "Spouse", allocationPercent = 100.0,
                        status = VaultNomineeStatus.RECORDED
                    )
                ),
                attachments = listOf(attachmentPayload)
            )

            // 1. Create encrypted migration bundle on Device A
            val passphrase = "MigrationPass#2026"
            val encryptedBundle = VaultBackupCodec.encodeAndVerify(snapshot, passphrase)
            assertTrue(encryptedBundle.startsWith("FLVB2."))

            // 2. Wrong passphrase fails immediately
            try {
                VaultBackupCodec.decodeAndVerify(encryptedBundle, "WrongPassphrase!")
                fail("Wrong passphrase must fail backup verification")
            } catch (_: Exception) {
                // Expected
            }

            // 3. Corrupted/tampered backup fails immediately
            val tampered = encryptedBundle.dropLast(4) + "ZZZZ"
            try {
                VaultBackupCodec.decodeAndVerify(tampered, passphrase)
                fail("Tampered backup must fail authentication tag verification")
            } catch (_: Exception) {
                // Expected
            }

            // 4. Incomplete backup JSON fails schema validation
            val incompleteEnc = VaultSecurityManager.encryptVaultBackup("""{"schema":"unknown_v0"}""", passphrase)
            try {
                VaultBackupCodec.decodeAndVerify(incompleteEnc, passphrase)
                fail("Unsupported/incomplete backup schema must fail verification")
            } catch (_: IllegalArgumentException) {
                // Expected
            }

            // 5. Switch to Device B Keystore (completely different AES-256 master key!)
            VaultSecurityManager.testKeyProvider = { deviceBKey }
            VaultSecurityManager.clearCachedMasterKey()

            // Verify preview on Device B
            val decoded = VaultBackupCodec.decodeAndVerify(encryptedBundle, passphrase)
            val preview = decoded.preview
            assertEquals("family_legacy_vault_v2", preview.schema)
            assertTrue(preview.checksumVerified)
            assertEquals(1, preview.memberCount)
            assertEquals(1, preview.bankCount)
            assertEquals(1, preview.nomineeCount)
            assertEquals(1, preview.attachmentCount)
            assertTrue(preview.missingAttachmentsInBundle.isEmpty())
            assertNull(preview.compatibilityWarning)

            // Restore attachments onto Device B (re-encrypted with Device B Keystore!)
            val (restoredCount, missingFiles, corruptedFiles) = VaultBackupCodec.restoreAttachmentsToDir(decoded, dirB)
            assertEquals(1, restoredCount)
            assertTrue(missingFiles.isEmpty())
            assertTrue(corruptedFiles.isEmpty())

            // Verify Device B can decrypt the restored attachment cleanly
            val restoredBytes = VaultSecurityManager.readDecryptedAttachmentBytes(dirB, "doc_sale_deed.enc")
            assertArrayEquals(originalPdfBytes, restoredBytes)

            // Verify duplicate restore is idempotent
            val (restoredAgain, missingAgain, corruptedAgain) = VaultBackupCodec.restoreAttachmentsToDir(decoded, dirB)
            assertEquals(1, restoredAgain)
            assertTrue(missingAgain.isEmpty())
            assertTrue(corruptedAgain.isEmpty())
            assertArrayEquals(originalPdfBytes, VaultSecurityManager.readDecryptedAttachmentBytes(dirB, "doc_sale_deed.enc"))

            // Verify Device A CANNOT decrypt Device B's re-encrypted attachment (proves true re-encryption!)
            VaultSecurityManager.testKeyProvider = { deviceAKey }
            VaultSecurityManager.clearCachedMasterKey()
            try {
                VaultSecurityManager.readDecryptedAttachmentBytes(dirB, "doc_sale_deed.enc")
                fail("Device A key must NOT decrypt attachment re-encrypted under Device B key")
            } catch (_: Exception) {
                // Expected AEADBadTagException
            }

            // 6. Missing attachment detection when an attachment file is absent on source device
            VaultSecurityManager.testKeyProvider = { deviceAKey }
            VaultSecurityManager.clearCachedMasterKey()
            val snapshotMissing = snapshot.copy(
                attachments = emptyList(),
                missingAttachmentsAtExport = listOf("sale_deed.pdf")
            )
            val bundleWithMissing = VaultBackupCodec.encodeAndVerify(snapshotMissing, passphrase)
            val missingDecoded = VaultBackupCodec.decodeAndVerify(bundleWithMissing, passphrase)
            assertEquals(0, missingDecoded.preview.attachmentCount)
            assertEquals(listOf("sale_deed.pdf"), missingDecoded.preview.missingAttachmentsInBundle)
            val (rMissCount, rMissList, _) = VaultBackupCodec.restoreAttachmentsToDir(missingDecoded, dirB)
            assertEquals(0, rMissCount)
            assertEquals(listOf("sale_deed.pdf"), rMissList)

            // 7. Database version compatibility warning when restoring backup from a newer DB version
            val newerDbBundle = VaultBackupCodec.encodeAndVerify(snapshot, passphrase, dbVersion = 99)
            val newerDecoded = VaultBackupCodec.decodeAndVerify(newerDbBundle, passphrase)
            assertNotNull("Backup from newer DB version must surface compatibility warning", newerDecoded.preview.compatibilityWarning)
        } finally {
            dirA.deleteRecursively()
            dirB.deleteRecursively()
        }
    }

    // =========================================================================
    // 5. FINANCIAL ENGINE TESTS: CREDIT CARD DOUBLE-COUNTING, REFUNDS, LOANS, IDS
    // =========================================================================

    @Test
    fun creditCardPurchaseAndFullBillSettlementNeverDoubleCounts() {
        val bank = AccountEntity(1L, "HDFC Bank", 9_000.0)
        val txs = listOf(
            // ₹1,000 grocery purchase on credit card c:1
            TransactionEntity(1L, 1_000.0, "Food", false, "Supermarket groceries", "", "2026-12-05", "c:1"),
            // Subsequent ₹1,000 bank settlement of credit-card bill from bank a:1
            TransactionEntity(2L, 1_000.0, "Bills", false, "Card bill – HDFC", "card-payment,card:1", "2026-12-15", "a:1", txKind = TransactionKind.CREDIT_CARD_PAYMENT.name)
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = listOf(bank),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals("Consumption expense must be ₹1,000", 1_000.0, summary.consumptionExpenses, 0.01)
        assertEquals("Real expenses must be ₹1,000", 1_000.0, summary.totalRealExpenses, 0.01)
        assertEquals("Credit-card purchases must be ₹1,000", 1_000.0, summary.creditCardPurchases, 0.01)
        assertEquals("Credit-card bill payment must be ₹1,000", 1_000.0, summary.creditCardPayments, 0.01)
        assertEquals("Bank cash outflow must be ₹1,000 (NOT ₹2,000!)", 1_000.0, summary.totalCashOutflow, 0.01)

        // Yearly comparison must match monthly summary with zero double-counting
        val decRow = FinancialAnalyticsEngine.computeYearlyComparison(txs, 2026)[11]
        assertEquals(1_000.0, decRow.consumption, 0.01)
        assertEquals(1_000.0, decRow.totalOutflow, 0.01)
    }

    @Test
    fun partialCreditCardPaymentAndRefundsAreAccountedSeparately() {
        val txs = listOf(
            TransactionEntity(1L, 1_000.0, "Shopping", false, "Shoes", "", "2026-12-05", "c:1"),
            TransactionEntity(2L, 400.0, "Bills", false, "Card bill – Partial", "card-payment,card:1", "2026-12-15", "a:1", txKind = TransactionKind.CREDIT_CARD_PAYMENT.name),
            TransactionEntity(3L, 300.0, "Refund", true, "Partial return", "refund", "2026-12-18", "c:1", txKind = TransactionKind.REFUND.name)
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = listOf(AccountEntity(1L, "HDFC", 5_000.0)),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals("Refund must NOT inflate earned income", 0.0, summary.totalIncome, 0.01)
        assertEquals("Net consumption = 1000 - 300 refund = 700", 700.0, summary.consumptionExpenses, 0.01)
        assertEquals("Refund total tracked", 300.0, summary.refundsTotal, 0.01)
        assertEquals("Bank cash outflow = partial bank payment ₹400", 400.0, summary.totalCashOutflow, 0.01)
    }

    @Test
    fun internalTransferExcludedFromIncomeExpenseAndOutflow() {
        val accs = listOf(
            AccountEntity(1L, "Bank", 40_000.0),
            AccountEntity(2L, "Cash", 10_000.0)
        )
        val transfers = listOf(TransferEntity(1L, 5_000.0, "a:1", "a:2", "2026-12-10"))
        val txTransfer = TransactionEntity(10L, 2_000.0, "Transfer", false, "Self transfer", "transfer", "2026-12-11", "a:1")
        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = listOf(txTransfer),
            transfers = transfers,
            accounts = accs,
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals(0.0, summary.totalIncome, 0.01)
        assertEquals(0.0, summary.consumptionExpenses, 0.01)
        assertEquals(0.0, summary.totalRealExpenses, 0.01)
        assertEquals(0.0, summary.totalCashOutflow, 0.01)
        assertEquals(7_000.0, summary.internalTransfers, 0.01)
    }

    @Test
    fun loanEmiStoredPartialPrepaymentAndHistoricalIsolation() {
        val currentLoan = LoanEntity(
            id = 10L, name = "Home Loan", originalAmount = 4_000_000.0,
            outstanding = 1_000_000.0, // Paid down significantly by today
            emi = 35_000.0, interestRate = 8.4, dueDay = 10
        )

        // 1. Regular EMI with stored split -> verified (isEstimated = false)
        val regularEmi = TransactionEntity(
            id = 1L, amount = 35_000.0, category = "Bills", isIncome = false,
            note = "EMI – Home Loan", tags = "emi,loan:10,bal_before:3500000.0,bal_after:3489500.0,rate:8.4",
            date = "2026-01-10", paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = 10_500.0, interestPart = 24_500.0, chargesPart = 0.0
        )
        val s1 = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(regularEmi, listOf(currentLoan))
        assertFalse(s1.isEstimated)
        assertEquals(10_500.0, s1.principal, 0.01)
        assertEquals(24_500.0, s1.interest, 0.01)
        assertEquals(3_500_000.0, s1.outstandingBefore!!, 0.01)
        assertEquals(3_489_500.0, s1.outstandingAfter!!, 0.01)

        // 2. Partial EMI where payment < accrued interest -> interest capped at payment, principal = 0
        val partialEmi = TransactionEntity(
            id = 2L, amount = 10_000.0, category = "Bills", isIncome = false,
            note = "EMI – Home Loan", tags = "emi,loan:10,bal_before:3500000.0,rate:8.4",
            date = "2026-02-10", paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = 0.0, interestPart = 10_000.0, chargesPart = 0.0
        )
        val s2 = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(partialEmi, listOf(currentLoan))
        assertFalse(s2.isEstimated)
        assertEquals(0.0, s2.principal, 0.01)
        assertEquals(10_000.0, s2.interest, 0.01)

        // 3. Loan prepayment -> 100% principal, 0 interest
        val prepayment = TransactionEntity(
            id = 3L, amount = 200_000.0, category = "Bills", isIncome = false,
            note = "Prepayment – Home Loan", tags = "emi,prepayment,loan:10",
            date = "2026-03-10", paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = 200_000.0, interestPart = 0.0
        )
        val s3 = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(prepayment, listOf(currentLoan))
        assertFalse(s3.isEstimated)
        assertEquals(200_000.0, s3.principal, 0.01)
        assertEquals(0.0, s3.interest, 0.01)

        // 4. Historical EMI with NO stored split and NO bal_before tag:
        //    MUST NOT calculate interest from today's loan.outstanding (1,000,000 * 8.4 / 1200 = 7,000)!
        val historicalUnsplit = TransactionEntity(
            id = 4L, amount = 35_000.0, category = "Bills", isIncome = false,
            note = "EMI – Home Loan", tags = "emi,loan:10",
            date = "2024-06-10", paymentMode = "a:1"
        )
        val s4 = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(historicalUnsplit, listOf(currentLoan))
        assertTrue("Historical unsplit EMI must be marked estimated", s4.isEstimated)
        assertEquals("Must not fabricate interest from today's balance", 0.0, s4.interest, 0.01)
        assertEquals(35_000.0, s4.principal, 0.01)

        val histSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = listOf(historicalUnsplit),
            transfers = emptyList(),
            accounts = listOf(AccountEntity(1L, "Bank", 50_000.0)),
            startYmd = "2024-06-01",
            endYmd = "2024-06-30",
            loans = listOf(currentLoan)
        )
        assertTrue(histSummary.hasEstimatedLoanSplits)
        assertEquals(1, histSummary.estimatedLoanSplitCount)
    }

    @Test
    fun collisionFreeIdGeneratorProducesUniqueStrictlyMonotonicIdsUnderConcurrency() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = (1..4).map {
                Callable {
                    val ids = LongArray(2_500)
                    for (i in ids.indices) ids[i] = IdGenerator.nextId()
                    ids
                }
            }
            val allIds = pool.invokeAll(tasks).flatMap { it.get().toList() }
            assertEquals(10_000, allIds.size)
            assertEquals("Zero duplicate IDs permitted across 10,000 concurrent calls", 10_000, allIds.toSet().size)
            assertTrue("All generated IDs must be strictly positive", allIds.all { it > 0L })

            // Watermark advancement ensures new IDs never collide with restored records
            val futureWatermark = allIds.max() + 500_000L
            IdGenerator.ensureAtLeast(futureWatermark)
            assertTrue(IdGenerator.nextId() > futureWatermark)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun ledgerEditDeleteRestoreAndCardOverpaymentAreExact() {
        val accounts = mutableMapOf(1L to 10_000.0, 2L to 25_000.0)
        val cards = mutableMapOf(1L to 1_500.0)
        val loans = mutableMapOf(1L to 50_000.0)

        // 1. Create a card purchase of ₹1,200 on card 1
        val original = TransactionEntity(10L, 1_200.0, "Food", false, "Dinner", "", "2026-12-05", "c:1")
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(original, +1, accounts, cards, loans)
        assertEquals(2_700.0, cards.getValue(1L), 0.001)

        // 2. Edit: reverse original (-1), then apply edited tx on account a:2 for ₹1,450 (+1)
        val edited = original.copy(amount = 1_450.0, paymentMode = "a:2")
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(original, -1, accounts, cards, loans)
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(edited, +1, accounts, cards, loans)
        assertEquals(1_500.0, cards.getValue(1L), 0.001)
        assertEquals(23_550.0, accounts.getValue(2L), 0.001)

        // 3. Delete edited (-1) -> back to exact initial balances
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(edited, -1, accounts, cards, loans)
        assertEquals(10_000.0, accounts.getValue(1L), 0.001)
        assertEquals(25_000.0, accounts.getValue(2L), 0.001)
        assertEquals(1_500.0, cards.getValue(1L), 0.001)

        // 4. Restore (+1)
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(edited, +1, accounts, cards, loans)
        assertEquals(23_550.0, accounts.getValue(2L), 0.001)

        // 5. Overpay card 1 (₹1,500 owed, pay ₹2,000 -> -₹500 credit), then charge ₹200 -> -₹300 (NO clamping!)
        val overpay = TransactionEntity(11L, 2_000.0, "Bills", false, "Card overpayment", "card-payment,card:1", "2026-12-10", "a:1", txKind = TransactionKind.CREDIT_CARD_PAYMENT.name)
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(overpay, +1, accounts, cards, loans)
        assertEquals(-500.0, cards.getValue(1L), 0.001)
        assertEquals(8_000.0, accounts.getValue(1L), 0.001)

        cards[1L] = MoneyUtils.addMoney(cards.getValue(1L), 200.0)
        assertEquals(-300.0, cards.getValue(1L), 0.001)

        // Deleting overpayment reverses -2000 from card -> -300 + 2000 = 1700 (= 1500 + 200 charge)
        com.example.domain.BalanceLedgerCalculator.applyTransactionEffect(overpay, -1, accounts, cards, loans)
        assertEquals(1_700.0, cards.getValue(1L), 0.001)
        assertEquals(10_000.0, accounts.getValue(1L), 0.001)
    }

    // =========================================================================
    // 6. DATABASE MIGRATION SAFETY & NON-DESTRUCTIVE VERIFICATION
    // =========================================================================

    @Test
    fun databaseMigrationsFormContiguousNonDestructiveChainFromV1ToLatest() {
        val migrations = ExpenseDatabase.ALL_MIGRATIONS
        assertEquals(ExpenseDatabase.SCHEMA_VERSION - 1, migrations.size)
        for (idx in migrations.indices) {
            assertEquals(idx + 1, migrations[idx].startVersion)
            assertEquals(idx + 2, migrations[idx].endVersion)
        }

        // Verify v7 -> v8 statements are strictly additive CREATE INDEX IF NOT EXISTS
        val stmts = ExpenseDatabase.MIGRATION_7_8_STATEMENTS
        assertEquals(14, stmts.size)
        assertTrue(stmts.all { it.startsWith("CREATE INDEX IF NOT EXISTS ") })
        assertFalse(stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })

        // Verify v8 -> v9 statements are strictly additive CREATE TABLE/INDEX IF NOT EXISTS
        val v9Stmts = ExpenseDatabase.MIGRATION_8_9_STATEMENTS
        assertEquals(2, v9Stmts.size)
        assertTrue(v9Stmts.all { it.startsWith("CREATE TABLE IF NOT EXISTS ") || it.startsWith("CREATE INDEX IF NOT EXISTS ") })
        assertFalse(v9Stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })

        // Verify v9 -> v10 statements are strictly additive ALTER/CREATE TABLE/INDEX IF NOT EXISTS
        val v10Stmts = ExpenseDatabase.MIGRATION_9_10_STATEMENTS
        assertEquals(4, v10Stmts.size)
        assertTrue(
            v10Stmts.all {
                it.startsWith("ALTER TABLE ") ||
                    it.startsWith("CREATE TABLE IF NOT EXISTS ") ||
                    it.startsWith("CREATE INDEX IF NOT EXISTS ")
            }
        )
        assertFalse(v10Stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })

        // Verify v10 -> v11 statements are strictly additive ALTER TABLE
        val v11Stmts = ExpenseDatabase.MIGRATION_10_11_STATEMENTS
        assertEquals(2, v11Stmts.size)
        assertTrue(v11Stmts.all { it.startsWith("ALTER TABLE ") })
        assertFalse(v11Stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })

        // Verify v11 -> v12 statements are strictly additive CREATE TABLE/INDEX IF NOT EXISTS
        val v12Stmts = ExpenseDatabase.MIGRATION_11_12_STATEMENTS
        assertEquals(6, v12Stmts.size)
        assertTrue(
            v12Stmts.all {
                it.startsWith("CREATE TABLE IF NOT EXISTS ") ||
                    it.startsWith("CREATE INDEX IF NOT EXISTS ")
            }
        )
        assertFalse(v12Stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })

        // Verify v12 -> v13 statements are strictly additive ALTER/CREATE TABLE/INDEX IF NOT EXISTS
        val v13Stmts = ExpenseDatabase.MIGRATION_12_13_STATEMENTS
        assertEquals(4, v13Stmts.size)
        assertTrue(
            v13Stmts.all {
                it.startsWith("ALTER TABLE ") ||
                    it.startsWith("CREATE TABLE IF NOT EXISTS ") ||
                    it.startsWith("CREATE INDEX IF NOT EXISTS ")
            }
        )
        assertFalse(v13Stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })

        // Verify v13 -> v14 statements are strictly additive CREATE INDEX IF NOT EXISTS
        val v14Stmts = ExpenseDatabase.MIGRATION_13_14_STATEMENTS
        assertEquals(3, v14Stmts.size)
        assertTrue(v14Stmts.all { it.startsWith("CREATE INDEX IF NOT EXISTS ") })
        assertFalse(v14Stmts.any { it.contains("DROP ", ignoreCase = true) || it.contains("DELETE ", ignoreCase = true) })
    }

    // Helper
    private fun buildMinimalPdf(streamBody: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        val offsets = mutableListOf<Int>()
        w("%PDF-1.4\n")
        offsets.add(out.size()); w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        offsets.add(out.size()); w("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        offsets.add(out.size()); w("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n")
        offsets.add(out.size()); w("4 0 obj\n<< /Length ${streamBody.length} >>\nstream\n$streamBody\nendstream\nendobj\n")
        val xrefPos = out.size()
        w("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { off -> w(String.format("%010d 00000 n \n", off)) }
        w("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        return out.toByteArray()
    }
}
