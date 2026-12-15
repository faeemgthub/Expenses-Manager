package com.example

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.vault.data.*
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.pdf.PdfPasswordEncryptor
import com.example.vault.security.VaultSecurityManager
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import javax.crypto.KeyGenerator

class FamilyVaultUnitTest {

    @Before
    fun setUpTestKey() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        VaultSecurityManager.testKeyProvider = { key }
        VaultSecurityManager.clearCachedMasterKey()
    }

    @After
    fun tearDownTestKey() {
        VaultSecurityManager.testKeyProvider = null
        VaultSecurityManager.clearCachedMasterKey()
    }

    @Test
    fun fieldAndByteEncryptionRoundTrip() {
        val secretAcct = "50100234891234"
        val encrypted = VaultSecurityManager.encryptField(secretAcct)
        assertTrue(encrypted.startsWith("FLV2."))
        assertNotEquals(secretAcct, encrypted)
        assertEquals(secretAcct, VaultSecurityManager.decryptField(encrypted))

        val rawBytes = "Confidential Term Life Policy PDF bytes".toByteArray(Charsets.UTF_8)
        val encBytes = VaultSecurityManager.encryptBytes(rawBytes)
        assertFalse(rawBytes.contentEquals(encBytes))
        assertArrayEquals(rawBytes, VaultSecurityManager.decryptBytes(encBytes))
    }

    @Test
    fun vaultPasscodePbkdf2AndBackupEncryption() {
        val (hash, salt) = VaultSecurityManager.createVaultPasscodeHash("482910")
        assertTrue(VaultSecurityManager.verifyVaultPasscode("482910", hash, salt))
        assertFalse(VaultSecurityManager.verifyVaultPasscode("482911", hash, salt))
        assertFalse(VaultSecurityManager.verifyVaultPasscode("", hash, salt))

        val json = """{"schema":"family_legacy_vault_v1","members":[{"name":"Aarav"}]}"""
        val encryptedBackup = VaultSecurityManager.encryptVaultBackup(json, "MyStrongPhrase#1")
        assertTrue(encryptedBackup.startsWith("FLVB2."))
        assertEquals(json, VaultSecurityManager.decryptVaultBackup(encryptedBackup, "MyStrongPhrase#1"))
        try {
            VaultSecurityManager.decryptVaultBackup(encryptedBackup, "WrongPassphrase")
            fail("Expected decryption failure for wrong passphrase")
        } catch (_: Exception) {
            // Expected AEADBadTagException
        }
    }

    @Test
    fun maskingProhibitedSecretsAndUrlSanitization() {
        assertEquals("•••• 1234", VaultSecurityManager.maskSensitiveNumber("5010 0234 8912 1234"))
        assertEquals("••••", VaultSecurityManager.maskSensitiveNumber("1234"))

        assertNotNull(VaultSecurityManager.detectProhibitedSecret("My ATM PIN is 4829"))
        assertNotNull(VaultSecurityManager.detectProhibitedSecret("Card CVV: 902"))
        assertNotNull(VaultSecurityManager.detectProhibitedSecret("UPI PIN = 123456"))
        assertNotNull(VaultSecurityManager.detectProhibitedSecret("Net banking password: abc"))
        assertNull(VaultSecurityManager.detectProhibitedSecret("HDFC Savings Account - Branch Manager Ramesh"))

        assertEquals("https://hdfcbank.com", VaultSecurityManager.sanitizeWebUrl("hdfcbank.com"))
        assertEquals("https://licindia.in", VaultSecurityManager.sanitizeWebUrl("https://licindia.in"))
        assertNull(VaultSecurityManager.sanitizeWebUrl("javascript:alert(1)"))
        assertNull(VaultSecurityManager.sanitizeWebUrl("file:///etc/passwd"))
    }

    @Test
    fun pathConfinementBlocksTraversal() {
        val baseDir = File(System.getProperty("java.io.tmpdir"), "flv_test_confined").apply { mkdirs() }
        try {
            val safe = VaultSecurityManager.resolveConfinedFile(baseDir, "doc_123.enc")
            assertTrue(safe.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
            try {
                VaultSecurityManager.resolveConfinedFile(baseDir, "../evil.txt")
                fail("Expected traversal to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
            try {
                VaultSecurityManager.resolveConfinedFile(baseDir, "sub/file.enc")
                fail("Expected subdirectory separator to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun summaryCalculatorReconcilesAssetsVerifiedSplitAndExpenseManagerRecords() {
        val self = VaultMember(id = 1L, fullName = "Aarav Sharma", relationship = "Self")
        val spouse = VaultMember(id = 2L, fullName = "Meera Sharma", relationship = "Spouse", consentConfirmed = true)

        val expAccounts = listOf(
            AccountEntity(id = 10L, name = "HDFC Salary", balance = 250_000.0)
        )
        val banks = VaultSummaryCalculator.resolveBankAccounts(
            vaultBanks = listOf(
                VaultBankAccount(
                    id = 1L,
                    memberId = 1L,
                    linkedExpenseAccountId = 10L,
                    bankName = "HDFC Bank",
                    accountType = "Salary",
                    approxBalance = 100_000.0, // Should resolve live from linked Expense Account (250,000)
                    nomineeName = "Meera Sharma",
                    verificationStatus = VaultVerificationStatus.VERIFIED
                ),
                VaultBankAccount(
                    id = 2L,
                    memberId = 2L,
                    bankName = "SBI",
                    accountType = "Fixed Deposit",
                    approxBalance = 500_000.0,
                    nomineeName = "", // Missing nominee!
                    verificationStatus = VaultVerificationStatus.ESTIMATE
                )
            ),
            expenseAccounts = expAccounts
        )
        assertEquals(250_000.0, banks[0].approxBalance, 0.01)

        val investments = listOf(
            VaultInvestment(
                id = 1L,
                memberId = 1L,
                category = "EPF",
                institutionName = "EPFO",
                approxValue = 800_000.0,
                nomineeName = "Meera Sharma",
                verificationStatus = VaultVerificationStatus.VERIFIED
            ),
            VaultInvestment(
                id = 2L,
                memberId = 1L,
                category = "Mutual Funds",
                institutionName = "Parag Parikh Flexi Cap",
                approxValue = 400_000.0,
                nomineeName = "", // Missing nominee!
                verificationStatus = VaultVerificationStatus.ESTIMATE
            )
        )

        val mergedInsurances = VaultSummaryCalculator.mergeInsurances(
            vaultInsurances = listOf(
                VaultInsurance(
                    id = 1L,
                    memberId = 1L,
                    linkedExpenseInsuranceId = 50L,
                    section = "Health",
                    insurer = "HDFC ERGO",
                    sumAssured = 1_500_000.0,
                    nomineeName = "Meera Sharma"
                )
            ),
            expenseInsurances = listOf(
                // Already linked via linkedExpenseInsuranceId = 50L -> must NOT double-count
                InsuranceEntity(id = 50L, name = "Optima Secure", type = "Health", insurer = "HDFC ERGO", coverageAmount = 1_500_000.0),
                // Unlinked policy -> must be surfaced automatically
                InsuranceEntity(id = 51L, name = "iProtect Smart", type = "Term", insurer = "ICICI Pru", coverageAmount = 10_000_000.0)
            ),
            defaultMemberId = 1L
        )
        assertEquals(2, mergedInsurances.size)

        val mergedLiabilities = VaultSummaryCalculator.mergeLiabilities(
            vaultLiabilities = emptyList(),
            expenseLoans = listOf(
                LoanEntity(id = 70L, name = "Home Loan", originalAmount = 4_000_000.0, outstanding = 3_200_000.0, emi = 32_000.0, dueDay = 10)
            ),
            expenseCards = listOf(
                CreditCardEntity(id = 80L, name = "HDFC Regalia", creditLimit = 300_000.0, outstanding = 25_000.0, dueDay = 15)
            ),
            defaultMemberId = 1L
        )
        assertEquals(2, mergedLiabilities.size)

        val summary = VaultSummaryCalculator.computeSummary(
            members = listOf(self, spouse),
            bankAccounts = banks,
            investments = investments,
            insurances = mergedInsurances,
            assets = listOf(
                VaultAsset(
                    id = 1L,
                    memberId = 1L,
                    assetType = "Gold & Jewellery",
                    description = "Family Gold",
                    approxValue = 300_000.0,
                    verificationStatus = VaultVerificationStatus.ESTIMATE
                )
            ),
            liabilities = mergedLiabilities,
            documents = emptyList(),
            contacts = emptyList()
        )

        // Bank (750k) + Investments (1.2M) + Assets (300k) = 2,250,000
        assertEquals(2_250_000.0, summary.totalFinancialAssets, 0.01)
        // Verified = HDFC (250k) + EPF (800k) = 1,050,000
        assertEquals(1_050_000.0, summary.verifiedAssetsTotal, 0.01)
        // Estimated = SBI FD (500k) + MF (400k) + Gold (300k) = 1,200,000
        assertEquals(1_200_000.0, summary.estimatedAssetsTotal, 0.01)
        // Liabilities = 3,200,000 + 25,000 = 3,225,000
        assertEquals(3_225_000.0, summary.totalLiabilities, 0.01)
        // Insurance cover = 1.5M + 10M = 11.5M
        assertEquals(11_500_000.0, summary.totalInsuranceCoverage, 0.01)
        // Retirement accounts = 1 (EPF)
        assertEquals(1, summary.retirementAccountCount)
        // Missing nominees: SBI FD + Mutual Fund + unlinked Term Policy + Family Gold = 4
        assertEquals(4, summary.missingNomineeCount)
    }

    @Test
    fun pdfPasswordEncryptorProducesValidEncryptedClassicXrefPdf() {
        val plainPdf = buildMinimalClassicPdf()
        val encrypted = PdfPasswordEncryptor.encryptPdf(
            plainPdfBytes = plainPdf,
            userPassword = "FamilyVault2026!",
            ownerPassword = "FamilyVault2026!"
        )
        val encText = String(encrypted, StandardCharsets.ISO_8859_1)

        assertTrue(encText.startsWith("%PDF-1.7"))
        assertTrue(encText.contains("/Filter /Standard"))
        assertTrue(encText.contains("/V 5"))
        assertTrue(encText.contains("/R 6"))
        assertTrue(encText.contains("/Length 256"))
        assertTrue(encText.contains("/CFM /AESV3"))
        assertTrue(encText.contains("/Encrypt "))
        assertTrue(encText.contains("/ID ["))
        assertTrue(encText.trimEnd().endsWith("%%EOF"))
        // Plaintext stream content must no longer appear in the clear
        assertFalse(encText.contains("Family Legacy Secret"))

        // Correct password unwraps the 32-byte AES-256 FEK; wrong password is rejected
        val fek = PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encrypted, "FamilyVault2026!")
        assertNotNull("Correct password must unwrap AES-256 FEK", fek)
        assertEquals(32, fek!!.size)
        assertNull(
            "Wrong password must be rejected",
            PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encrypted, "WrongPassword99")
        )

        // Verify startxref actually points to "xref"
        val startXrefIdx = encText.lastIndexOf("startxref")
        val xrefOff = encText.substring(startXrefIdx + 9).trim().lineSequence().first().toInt()
        assertTrue("xref offset must point directly to xref keyword", encText.startsWith("xref", xrefOff))
    }

    private fun buildMinimalClassicPdf(): ByteArray {
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        val offsets = mutableListOf<Int>()
        w("%PDF-1.4\n")
        offsets.add(out.size())
        w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        offsets.add(out.size())
        w("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        offsets.add(out.size())
        w("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n")
        val streamBody = "BT /F1 12 Tf 72 720 Td (Family Legacy Secret) Tj ET"
        offsets.add(out.size())
        w("4 0 obj\n<< /Length ${streamBody.length} >>\nstream\n$streamBody\nendstream\nendobj\n")
        val xrefPos = out.size()
        w("xref\n0 ${offsets.size + 1}\n")
        w("0000000000 65535 f \n")
        offsets.forEach { off -> w(String.format("%010d 00000 n \n", off)) }
        w("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        return out.toByteArray()
    }

    @Test
    fun fixedDepositAmountsCountInSummaryAndMaturityCalendar() {
        val fd = VaultBankAccount(
            id = 501L,
            memberId = 1L,
            bankName = "SBI",
            accountType = "Fixed Deposit",
            approxBalance = 0.0, // Not manually typed; should fall back to investmentAmount
            investmentAmount = 500_000.0,
            maturityAmount = 575_000.0,
            maturityDate = "2027-06-15",
            nomineeName = "Meera Sharma",
            verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val summary = VaultSummaryCalculator.computeSummary(
            members = listOf(VaultMember(1L, "Aarav Sharma", "Self")),
            bankAccounts = listOf(fd),
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList()
        )
        assertEquals(500_000.0, summary.totalBankDeposits, 0.01)
        assertEquals(500_000.0, summary.totalFinancialAssets, 0.01)
        assertEquals(500_000.0, summary.verifiedAssetsTotal, 0.01)
        assertEquals(575_000.0, fd.maturityAmount, 0.01)
    }

    @Test
    fun nomineeMemoryDeduplicatesMergesAndAutoFillsCorrectly() {
        val dedicated = listOf(
            VaultNominee(
                id = 1L,
                recordType = VaultNomineeRecordType.BANK,
                recordId = 10L,
                memberId = 1L,
                fullName = "Meera Sharma",
                relationship = "Spouse",
                dateOfBirth = "1990-05-12",
                contact = "9876543210",
                address = "12 MG Road, Pune",
                verifiedDate = "2026-10-01",
                updatedAt = 2000L
            ),
            VaultNominee(
                id = 2L,
                recordType = VaultNomineeRecordType.BANK,
                recordId = 11L,
                memberId = 1L,
                fullName = "Not Applicable",
                status = VaultNomineeStatus.NOT_APPLICABLE,
                updatedAt = 3000L
            )
        )
        val banks = listOf(
            VaultBankAccount(
                id = 10L,
                memberId = 1L,
                bankName = "HDFC",
                nomineeName = "meera sharma", // Same person, different case
                nomineeRelationship = "Spouse",
                nomineeContact = "9876543210",
                nomineeVerifiedDate = "2026-12-01",
                updatedAt = 5000L
            ),
            VaultBankAccount(
                id = 12L,
                memberId = 1L,
                bankName = "SBI",
                nomineeName = "Rohan Sharma",
                nomineeRelationship = "Son",
                nomineeContact = "9123456789",
                updatedAt = 4000L
            ),
            VaultBankAccount(
                id = 13L,
                memberId = 1L,
                bankName = "ICICI",
                nomineeName = "Meera Sharma (50%), Rohan Sharma (50%)", // Concatenated summary must be skipped
                updatedAt = 6000L
            )
        )
        val members = listOf(
            VaultMember(1L, "Aarav Sharma", "Self", mobile = "9999999999"),
            VaultMember(2L, "Rajesh Sharma", "Father", dateOfBirth = "1960-01-20", mobile = "9888888888")
        )

        val profiles = VaultNomineeMemory.collectSavedProfiles(
            nominees = dedicated,
            bankAccounts = banks,
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            members = members
        )

        // Should have Meera (most recent past nominee), Rohan (second past nominee), Rajesh (non-Self family member)
        // Must NOT contain "Not Applicable", concatenated summary string, or "Self"
        assertEquals(3, profiles.size)
        assertEquals("Meera Sharma", profiles[0].fullName)
        assertEquals("1990-05-12", profiles[0].dateOfBirth) // Preserved from dedicated nominee
        assertEquals("12 MG Road, Pune", profiles[0].address)
        assertEquals("2026-12-01", profiles[0].verifiedDate) // Latest verified date merged
        assertTrue(profiles[0].fromPastNominee)

        assertEquals("Rohan Sharma", profiles[1].fullName)
        assertTrue(profiles[1].fromPastNominee)

        assertEquals("Rajesh Sharma", profiles[2].fullName)
        assertFalse(profiles[2].fromPastNominee)

        // Default auto-fill returns most recently used past nominee
        val firstAuto = VaultNomineeMemory.defaultAutoFill(profiles)
        assertEquals("Meera Sharma", firstAuto?.fullName)

        // When Meera is already assigned on a record, auto-fill moves to next past nominee (Rohan)
        val secondAuto = VaultNomineeMemory.defaultAutoFill(profiles, excludeNames = setOf("Meera Sharma"))
        assertEquals("Rohan Sharma", secondAuto?.fullName)

        // When all past nominees are already assigned, auto-fill returns null (never auto-fills unused family profiles)
        val noneAuto = VaultNomineeMemory.defaultAutoFill(profiles, excludeNames = setOf("Meera Sharma", "Rohan Sharma"))
        assertNull(noneAuto)
    }
}

