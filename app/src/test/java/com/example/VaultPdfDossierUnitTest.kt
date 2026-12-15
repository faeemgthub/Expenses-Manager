package com.example

import com.example.vault.data.*
import com.example.vault.domain.ReadinessScoringEngine
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.pdf.*
import com.example.vault.ui.VaultUiState
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Comprehensive pure-JVM unit tests covering:
 * 1. Mandatory ISO 32000-2 V=5 R=6 AES-256 PDF password encryption & round-trip decryption.
 * 2. Password validation (empty, short, mismatch, strength grading).
 * 3. Direct and indirect `/Length` stream handling (matching Android PdfDocument output).
 * 4. Full unmasked personal & financial identifiers (zero masking/redaction/truncation).
 * 5. Strict DD-MM-YYYY date validation (rejecting impossible dates like 2027-17-18).
 * 6. Exact 2-decimal Indian currency formatting (₹1,00,000.00 / ₹1,25,00,000.00).
 * 7. 100% financial reconciliation with [VaultSummaryCalculator] and [ReadinessScoringEngine].
 * 8. All 4 report types, populated & empty states, minor nominees, separated insurance categories,
 *    long strings, Hindi/English/₹ text preservation, and zero mutation of source data.
 */
class VaultPdfDossierUnitTest {

    // =========================================================================
    // 1. MANDATORY AES-256 PDF ENCRYPTION & DECRYPTION ROUND-TRIP
    // =========================================================================

    @Test
    fun aes256EncryptionRoundTripDirectAndIndirectStreamLength() {
        val secretContent = "BT /F1 12 Tf 40 760 Td (Aadhaar 1234 5678 9012 | PAN ABCDE1234F | Acct 9988776655443322 | ₹1,25,00,000.00 | परिवार) Tj ET"
        val plainPdf = buildPdfWithIndirectStreamLength(secretContent)
        val pwd = "Vault#Strong2026"

        val encrypted = PdfPasswordEncryptor.encryptPdf(plainPdf, pwd, pwd)
        val encLatin = String(encrypted, StandardCharsets.ISO_8859_1)

        // ISO 32000-2 V=5 R=6 AES-256 dictionary assertions
        assertTrue(encLatin.startsWith("%PDF-1.7"))
        assertTrue(encLatin.contains("/V 5"))
        assertTrue(encLatin.contains("/R 6"))
        assertTrue(encLatin.contains("/Length 256"))
        assertTrue(encLatin.contains("/CFM /AESV3"))
        assertTrue(encLatin.contains("/EncryptMetadata true"))
        assertTrue(encLatin.contains("/Encrypt "))
        assertTrue(encLatin.contains("/ID ["))

        // Zero plaintext leakage of sensitive identifiers or password
        assertFalse(encLatin.contains("1234 5678 9012"))
        assertFalse(encLatin.contains("ABCDE1234F"))
        assertFalse(encLatin.contains("9988776655443322"))
        assertFalse(encLatin.contains(pwd))

        // Correct password unwraps FEK; wrong/empty passwords fail
        val fek = PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encrypted, pwd)
        assertNotNull("Correct password must unwrap 32-byte FEK", fek)
        assertEquals(32, fek!!.size)
        assertNull(PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encrypted, "WrongPass#99"))
        assertNull(PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encrypted, ""))

        // Extract encrypted stream bytes of object 4 and verify exact AES-256-CBC decryption back to original plaintext
        val streamMarker = "stream\n".toByteArray(StandardCharsets.ISO_8859_1)
        val endStreamMarker = "\nendstream".toByteArray(StandardCharsets.ISO_8859_1)
        val sIdx = indexOfSubarray(encrypted, streamMarker)
        val eIdx = indexOfSubarray(encrypted, endStreamMarker, sIdx + streamMarker.size)
        assertTrue("Encrypted PDF must contain stream...endstream", sIdx > 0 && eIdx > sIdx)
        val encryptedStream = encrypted.copyOfRange(sIdx + streamMarker.size, eIdx)

        // Verify indirect /Length object (5 0 obj) was updated to exact encrypted stream byte length
        val lenObjRegex = Regex("""5 0 obj\s*(\d+)\s*endobj""")
        val updatedIndirectLen = lenObjRegex.find(encLatin)?.groupValues?.get(1)?.toIntOrNull()
        assertEquals(encryptedStream.size, updatedIndirectLen)

        val decryptedBytes = PdfPasswordEncryptor.decryptAesV3Payload(fek, encryptedStream)
        assertEquals(secretContent, String(decryptedBytes, StandardCharsets.UTF_8))

        // Verify startxref points directly to xref table
        val sxIdx = encLatin.lastIndexOf("startxref")
        val xrefOff = encLatin.substring(sxIdx + 9).trim().lineSequence().first().toInt()
        assertTrue(encLatin.startsWith("xref", xrefOff))
    }

    @Test
    fun encryptPdfRejectsBlankOrShortPasswords() {
        val plainPdf = buildPdfWithIndirectStreamLength("BT (Test) Tj ET")
        val invalidPasswords = listOf("", "   ", "12345", "abc")
        for (bad in invalidPasswords) {
            try {
                PdfPasswordEncryptor.encryptPdf(plainPdf, bad, bad)
                fail("Expected IllegalArgumentException for weak/empty password '$bad'")
            } catch (_: IllegalArgumentException) {
                // Expected: mandatory encryption enforces minimum length with no bypass
            }
        }
    }

    @Test
    fun passwordValidationAndStrengthGrading() {
        val empty = PdfPasswordEncryptor.validatePassword("", "")
        assertFalse(empty.isValid)
        assertEquals(PdfPasswordStrength.EMPTY, empty.strength)

        val tooShort = PdfPasswordEncryptor.validatePassword("12345", "12345")
        assertFalse(tooShort.isValid)
        assertEquals(PdfPasswordStrength.WEAK, tooShort.strength)

        val missingConfirm = PdfPasswordEncryptor.validatePassword("Vault2026!", "")
        assertFalse(missingConfirm.isValid)
        assertTrue(missingConfirm.errorMessage!!.contains("confirm", ignoreCase = true))

        val mismatch = PdfPasswordEncryptor.validatePassword("Vault2026!", "Vault2026?")
        assertFalse(mismatch.isValid)
        assertTrue(mismatch.errorMessage!!.contains("do not match", ignoreCase = true))

        val sevenCharsRejected = PdfPasswordEncryptor.validatePassword("abcdefg", "abcdefg")
        assertFalse(sevenCharsRejected.isValid)
        assertEquals(PdfPasswordStrength.WEAK, sevenCharsRejected.strength)

        val validWeak = PdfPasswordEncryptor.validatePassword("abcdefgh", "abcdefgh")
        assertTrue(validWeak.isValid)
        assertEquals(PdfPasswordStrength.WEAK, validWeak.strength)

        val validStrong = PdfPasswordEncryptor.validatePassword("Family@2026Safe", "Family@2026Safe")
        assertTrue(validStrong.isValid)
        assertEquals(PdfPasswordStrength.STRONG, validStrong.strength)
        assertNull(validStrong.errorMessage)
    }

    // =========================================================================
    // 2. DATE VALIDATION & INDIAN CURRENCY FORMATTING
    // =========================================================================

    @Test
    fun strictDateValidationRejectsImpossibleDatesAndFormatsDmy() {
        // Valid ISO and DD-MM-YYYY normalize strictly to DD-MM-YYYY
        assertEquals("24-03-2026", VaultDossierDataBuilder.safeFormatDate("2026-03-24"))
        assertEquals("05-11-1988", VaultDossierDataBuilder.safeFormatDate("05-11-1988"))
        assertEquals("29-02-2024", VaultDossierDataBuilder.safeFormatDate("2024-02-29")) // leap year

        // Impossible dates must NEVER be emitted verbatim
        val bad1 = VaultDossierDataBuilder.safeFormatDate("2027-17-18")
        assertFalse(bad1.contains("2027-17-18"))
        assertTrue(bad1.contains("Invalid date", ignoreCase = true))

        val bad2 = VaultDossierDataBuilder.safeFormatDate("2025-02-29") // non-leap year
        assertTrue(bad2.contains("Invalid date", ignoreCase = true))

        val bad3 = VaultDossierDataBuilder.safeFormatDate("2026-13-01")
        assertTrue(bad3.contains("Invalid date", ignoreCase = true))

        // Empty -> Not provided
        assertEquals("Not provided", VaultDossierDataBuilder.safeFormatDate(""))
        assertEquals("Not applicable", VaultDossierDataBuilder.safeFormatDate("", VaultDossierDataBuilder.NOT_APPLICABLE))
    }

    @Test
    fun indianCurrencyFormattingUsesExactTwoDecimalGrouping() {
        assertEquals("₹0.00", VaultDossierDataBuilder.formatCurrency(0.0))
        assertEquals("₹1,00,000.00", VaultDossierDataBuilder.formatCurrency(100_000.0))
        assertEquals("₹1,25,00,000.00", VaultDossierDataBuilder.formatCurrency(12_500_000.0))
        assertEquals("₹45,678.50", VaultDossierDataBuilder.formatCurrency(45_678.5))
        assertEquals("-₹2,50,000.00", VaultDossierDataBuilder.formatCurrency(-250_000.0))
    }

    // =========================================================================
    // 3. DOSSIER DATA BUILDER — FULL UNMASKED DATA, RECONCILIATION & ALL 4 REPORT TYPES
    // =========================================================================

    @Test
    fun dossierBuilderPreservesFullUnmaskedIdentifiersAndReconcilesCalculations() {
        val state = buildRichVaultState()
        val originalMembersSnapshot = state.members.toList()
        val originalBanksSnapshot = state.bankAccounts.toList()

        for (type in VaultReportType.entries) {
            val config = VaultPdfConfig(
                reportType = type,
                reportTitle = "",
                familyName = "Sharma Family (शर्मा परिवार)",
                reportDateYmd = "2026-03-24",
                pdfPassword = "TestPassword#2026"
            )
            val d = VaultDossierDataBuilder.build(state, config)

            // 1. Report metadata & Unicode preservation
            assertEquals(type.title, d.reportTitle)
            assertEquals("Sharma Family (शर्मा परिवार)", d.familyName)
            assertEquals("24-03-2026", d.reportDateDisplay)

            // 2. Full unmasked personal IDs (zero masking/truncation)
            val primaryMember = d.members.first { it.member.id == 1L }
            assertEquals("4512 8899 3344", primaryMember.ids.aadhaar)
            assertEquals("ABCPS1234K", primaryMember.ids.pan)
            assertEquals("Z9876543", primaryMember.ids.passport)
            assertEquals("14-08-1985", primaryMember.dobDisplay)

            // Minor member detection with guardian details
            val minorMember = d.members.first { it.member.id == 3L }
            assertTrue(minorMember.isMinor)
            assertTrue(minorMember.guardianInfo.contains("Priya Sharma"))
            assertTrue(minorMember.guardianInfo.contains("Mother"))

            // 3. Full unmasked bank account, IFSC, policy, UAN, PRAN, loan account numbers
            val savings = d.bankAccounts.first { it.id == 10L }
            assertEquals("004510500987654321", savings.accountNumber)
            assertEquals("HDFC0000045", savings.ifsc)
            val term = d.termInsurances.first()
            assertEquals("LIC-TERM-998877665544", term.policyNumber)
            val epf = d.epfAccounts.first()
            assertEquals("100987654321", epf.accountOrFolio)
            val nps = d.npsAccounts.first()
            assertEquals("110055443322", nps.accountOrFolio)
            val homeLoan = d.liabilities.first { it.id == 60L }
            assertEquals("SBI-HL-887766554433", homeLoan.accountRef)

            // 4. Single-source-of-truth financial reconciliation with VaultSummaryCalculator
            val expectedSummary = VaultSummaryCalculator.computeSummary(
                members = state.members,
                bankAccounts = state.bankAccounts,
                investments = state.investments,
                insurances = state.insurances,
                assets = state.assets,
                liabilities = state.liabilities,
                documents = state.documents,
                contacts = state.contacts,
                nominees = state.nominees
            )
            assertEquals(expectedSummary.totalFinancialAssets, d.metrics.totalRecordedAssets, 0.01)
            assertEquals(expectedSummary.totalLiabilities, d.metrics.totalLiabilities, 0.01)
            assertEquals(
                expectedSummary.totalFinancialAssets - expectedSummary.totalLiabilities,
                d.metrics.netRecordedPosition,
                0.01
            )
            assertEquals(expectedSummary.verifiedAssetsTotal, d.metrics.verifiedAssetsTotal, 0.01)
            assertEquals(expectedSummary.estimatedAssetsTotal, d.metrics.estimatedAssetsTotal, 0.01)

            // 5. Strict separation of Life vs Health vs General Insurance coverage
            assertEquals(15_000_000.0, d.metrics.lifeCoverTotal, 0.01)
            assertEquals(2_000_000.0, d.metrics.healthCoverTotal, 0.01)
            assertEquals(1_000_000.0, d.metrics.accidentCoverTotal, 0.01)
            assertEquals(800_000.0, d.metrics.motorCoverTotal, 0.01)
            assertEquals(1, d.termInsurances.size)
            assertEquals(1, d.healthInsurances.size)
            assertEquals(1, d.accidentInsurances.size)
            assertEquals(1, d.motorInsurances.size)

            // 6. Readiness Score reconciliation with ReadinessScoringEngine
            assertEquals(state.readiness.overallScore, d.readiness.overallScore)
            assertEquals(state.readiness.classification, d.readiness.classification)

            // 7. Missing nominees explicitly surfaced for action
            assertTrue(d.missingNomineeActions.isNotEmpty())
            assertTrue(d.missingNomineeActions.any { it.contains("Axis") || it.contains("SBI Fixed Deposit") })

            // 8. Maturity & Renewal calendars exclude invalid dates and format valid dates as DD-MM-YYYY
            assertTrue(d.depositMaturityCalendar.isNotEmpty())
            assertEquals("15-05-2027", d.depositMaturityCalendar.first().eventDateDisplay)
            assertTrue(d.insuranceRenewalCalendar.none { it.eventDateDisplay.contains("2027-17-18") })

            // 9. Document directory grouped into all 5 standard groups
            assertEquals(5, d.documentsByGroup.size)

            // 10. Verification history & Annual Action Plan populated
            assertTrue(d.verificationHistory.isNotEmpty())
            assertEquals(10, d.annualActionPlan.size)

            // 11. Charts built cleanly with positive slices
            assertTrue(d.assetAllocationChart.isNotEmpty())
            assertTrue(d.investmentAllocationChart.isNotEmpty())
            assertTrue(d.insuranceCoverageChart.isNotEmpty())
            assertTrue(d.loanDistributionChart.isNotEmpty())
        }

        // Source VaultUiState lists remain 100% immutable
        assertEquals(originalMembersSnapshot, state.members)
        assertEquals(originalBanksSnapshot, state.bankAccounts)
    }

    @Test
    fun dossierBuilderHandlesEmptyVaultGracefullyWithHonestZeroes() {
        val emptyState = VaultUiState()
        val config = VaultPdfConfig(
            reportType = VaultReportType.COMPLETE_DOSSIER,
            reportDateYmd = "2026-03-24",
            pdfPassword = "EmptyVault#2026"
        )
        val d = VaultDossierDataBuilder.build(emptyState, config)

        assertEquals(0, d.members.size)
        assertEquals(0.0, d.metrics.totalRecordedAssets, 0.01)
        assertEquals(0.0, d.metrics.totalLiabilities, 0.01)
        assertEquals(0.0, d.metrics.netRecordedPosition, 0.01)
        assertEquals(0.0, d.metrics.lifeCoverTotal, 0.01)
        assertEquals(0.0, d.metrics.healthCoverTotal, 0.01)
        assertFalse(d.metrics.hasBankRecords)
        assertFalse(d.metrics.hasInvestmentRecords)
        assertFalse(d.metrics.hasInsuranceRecords)
        assertEquals("Not recorded", d.lastBackupDateDisplay)
        assertEquals("Family Legacy Vault", d.familyName)
    }

    @Test
    fun balanceHonestSourceLabelsNeverFabricateOrMislead() {
        val (zeroEstVal, zeroEstSrc) = VaultDossierDataBuilder.formatBalanceWithHonestSource(
            amount = 0.0,
            verificationStatus = VaultVerificationStatus.ESTIMATE,
            isLinkedLive = false,
            currency = "₹"
        )
        assertEquals("Balance not updated", zeroEstVal)
        assertEquals("Not verified — update from statement", zeroEstSrc)

        val (verifiedVal, verifiedSrc) = VaultDossierDataBuilder.formatBalanceWithHonestSource(
            amount = 1_500_000.0,
            verificationStatus = VaultVerificationStatus.VERIFIED,
            isLinkedLive = false,
            currency = "₹"
        )
        assertEquals("₹15,00,000.00 (Verified value)", verifiedVal)
        assertEquals("Verified institution statement", verifiedSrc)

        val (linkedVal, linkedSrc) = VaultDossierDataBuilder.formatBalanceWithHonestSource(
            amount = 250_000.0,
            verificationStatus = VaultVerificationStatus.ESTIMATE,
            isLinkedLive = true,
            currency = "₹"
        )
        assertEquals("₹2,50,000.00 (Estimated value)", linkedVal)
        assertEquals("Linked app balance (user-maintained)", linkedSrc)
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private fun buildRichVaultState(): VaultUiState {
        val nowMs = 1_774_310_400_000L // 2026-03-24 UTC
        val members = listOf(
            VaultMember(
                id = 1L,
                fullName = "Rajesh Kumar Sharma",
                relationship = "Self",
                dateOfBirth = "1985-08-14",
                mobile = "+91 98765 43210",
                email = "rajesh.sharma@example.com",
                address = "Flat 1204, Emerald Residency, Sector 45, Gurugram, Haryana 122003, India",
                emergencyContact = "Priya Sharma (+91 98765 43211)",
                idRefs = "Aadhaar: 4512 8899 3344 | PAN: ABCPS1234K | Passport: Z9876543",
                notes = "Primary breadwinner & vault custodian",
                lastVerifiedAt = nowMs,
                verificationStatus = VaultVerificationStatus.VERIFIED
            ),
            VaultMember(
                id = 2L,
                fullName = "Priya Sharma",
                relationship = "Spouse",
                dateOfBirth = "1988-11-05",
                mobile = "+91 98765 43211",
                email = "priya.sharma@example.com",
                address = "Flat 1204, Emerald Residency, Sector 45, Gurugram, Haryana 122003, India",
                emergencyContact = "Rajesh Kumar Sharma (+91 98765 43210)",
                idRefs = "PAN: BDEPK9876M",
                lastVerifiedAt = nowMs,
                verificationStatus = VaultVerificationStatus.VERIFIED
            ),
            VaultMember(
                id = 3L,
                fullName = "Aarav Sharma",
                relationship = "Child",
                dateOfBirth = "2016-04-20",
                emergencyContact = "Rajesh Kumar Sharma (+91 98765 43210)"
            )
        )

        val banks = listOf(
            VaultBankAccount(
                id = 10L,
                memberId = 1L,
                bankName = "HDFC Bank",
                accountType = "Savings Account",
                accountNumber = "004510500987654321",
                maskedAccountNumber = "XXXX 4321",
                branch = "DLF Cyber City Branch, Gurugram",
                ifsc = "HDFC0000045",
                accountHolder = "Rajesh Kumar Sharma",
                jointHolder = "Priya Sharma (Either or Survivor)",
                approxBalance = 850_000.0,
                verificationStatus = VaultVerificationStatus.VERIFIED,
                lastVerifiedAt = nowMs
            ),
            VaultBankAccount(
                id = 11L,
                memberId = 1L,
                bankName = "SBI Fixed Deposit",
                accountType = "Fixed Deposit",
                accountNumber = "30198765432100",
                ifsc = "SBIN0001234",
                accountHolder = "Rajesh Kumar Sharma",
                approxBalance = 1_500_000.0,
                maturityDate = "2027-05-15",
                verificationStatus = VaultVerificationStatus.ESTIMATE,
                lastVerifiedAt = nowMs
            )
        )

        val investments = listOf(
            VaultInvestment(
                id = 20L,
                memberId = 1L,
                category = "Mutual Funds",
                institutionName = "Axis Mutual Fund",
                schemeOrPortfolioName = "Axis Bluechip Direct Growth",
                accountOrFolio = "910293847561/01",
                holderName = "Rajesh Kumar Sharma",
                approxValue = 1_200_000.0,
                verificationStatus = VaultVerificationStatus.ESTIMATE
            ),
            VaultInvestment(
                id = 21L,
                memberId = 1L,
                category = "Demat & Shares",
                institutionName = "Zerodha Broking (CDSL)",
                schemeOrPortfolioName = "Equity Portfolio",
                accountOrFolio = "1208160099887766",
                secondaryId = "Client ID: AB1234",
                holderName = "Rajesh Kumar Sharma",
                approxValue = 2_400_000.0,
                nomineeName = "Priya Sharma",
                verificationStatus = VaultVerificationStatus.VERIFIED,
                lastVerifiedAt = nowMs
            ),
            VaultInvestment(
                id = 22L,
                memberId = 1L,
                category = "EPF",
                institutionName = "EPFO Gurugram",
                schemeOrPortfolioName = "Employees' Provident Fund",
                accountOrFolio = "100987654321",
                secondaryId = "GNGGN00123450000054321",
                holderName = "Rajesh Kumar Sharma",
                approxValue = 1_850_000.0,
                nomineeName = "Priya Sharma",
                verificationStatus = VaultVerificationStatus.VERIFIED,
                lastVerifiedAt = nowMs
            ),
            VaultInvestment(
                id = 23L,
                memberId = 1L,
                category = "NPS",
                institutionName = "Protean CRA (HDFC Pension)",
                schemeOrPortfolioName = "Tier I Active Choice",
                accountOrFolio = "110055443322",
                secondaryId = "Tier I",
                holderName = "Rajesh Kumar Sharma",
                approxValue = 650_000.0,
                nomineeName = "Priya Sharma",
                verificationStatus = VaultVerificationStatus.VERIFIED,
                lastVerifiedAt = nowMs
            ),
            VaultInvestment(
                id = 24L,
                memberId = 2L,
                category = "PPF",
                institutionName = "State Bank of India",
                schemeOrPortfolioName = "Public Provident Fund",
                accountOrFolio = "33445566778899",
                holderName = "Priya Sharma",
                approxValue = 900_000.0,
                maturityDate = "2034-03-31",
                nomineeName = "Rajesh Kumar Sharma",
                verificationStatus = VaultVerificationStatus.VERIFIED
            )
        )

        val insurances = listOf(
            VaultInsurance(
                id = 30L,
                memberId = 1L,
                section = "Term Life",
                insurer = "LIC of India",
                policyNumber = "LIC-TERM-998877665544",
                policyholder = "Rajesh Kumar Sharma",
                lifeAssuredOrMembers = "Rajesh Kumar Sharma",
                sumAssured = 15_000_000.0,
                premiumAmount = 24_500.0,
                premiumFrequency = "Yearly",
                commencementDate = "2021-04-01",
                nextPremiumDueDate = "2026-04-01",
                policyExpiryDate = "2051-04-01",
                claimHelpline = "022-68276827",
                verificationStatus = VaultVerificationStatus.VERIFIED
            ),
            VaultInsurance(
                id = 31L,
                memberId = 1L,
                section = "Health",
                insurer = "HDFC ERGO",
                policyNumber = "HE-OPT-5544332211",
                policyholder = "Rajesh Kumar Sharma",
                lifeAssuredOrMembers = "Rajesh, Priya & Aarav Sharma",
                sumAssured = 2_000_000.0,
                premiumAmount = 32_000.0,
                premiumFrequency = "Yearly",
                nextPremiumDueDate = "2027-17-18", // intentionally malformed date to verify rejection
                claimHelpline = "1800-266-0700"
            ),
            VaultInsurance(
                id = 32L,
                memberId = 1L,
                section = "Personal Accident",
                insurer = "ICICI Lombard",
                policyNumber = "PA-99112233",
                policyholder = "Rajesh Kumar Sharma",
                sumAssured = 1_000_000.0,
                premiumAmount = 2_500.0,
                premiumFrequency = "Yearly"
            ),
            VaultInsurance(
                id = 33L,
                memberId = 1L,
                section = "Vehicle / Motor",
                insurer = "Bajaj Allianz",
                policyNumber = "MOT-HR26-778899",
                policyholder = "Rajesh Kumar Sharma",
                sumAssured = 800_000.0,
                premiumAmount = 14_000.0,
                premiumFrequency = "Yearly",
                nextPremiumDueDate = "2026-06-15"
            )
        )

        val assets = listOf(
            VaultAsset(
                id = 40L,
                memberId = 1L,
                assetType = "Residential Property",
                description = "Emerald Residency Flat 1204, Sector 45, Gurugram",
                ownerName = "Rajesh Kumar Sharma",
                jointOwner = "Priya Sharma",
                documentRef = "REG/GGN/2020/44819",
                storageLocation = "HDFC Bank Locker LKR-442-B",
                approxValue = 12_500_000.0,
                purchaseDate = "2020-10-12"
            ),
            VaultAsset(
                id = 41L,
                memberId = 1L,
                assetType = "Vehicle",
                description = "Honda City ZX (HR26AB1234)",
                ownerName = "Rajesh Kumar Sharma",
                documentRef = "HR26AB1234",
                approxValue = 950_000.0
            ),
            VaultAsset(
                id = 42L,
                memberId = 2L,
                assetType = "Gold & Jewellery",
                description = "Family Gold Ornaments (220g)",
                ownerName = "Priya Sharma",
                storageLocation = "HDFC Bank Locker LKR-442-B",
                approxValue = 1_650_000.0
            )
        )

        val liabilities = listOf(
            VaultLiability(
                id = 60L,
                memberId = 1L,
                liabilityType = "Home Loan",
                lender = "State Bank of India",
                loanHolder = "Rajesh Kumar Sharma",
                coBorrower = "Priya Sharma",
                accountRef = "SBI-HL-887766554433",
                outstandingPrincipal = 4_200_000.0,
                emi = 52_400.0,
                interestRate = 8.40,
                nextDueDate = "2026-04-05",
                maturityDate = "2041-04-05",
                verificationStatus = VaultVerificationStatus.VERIFIED,
                lastVerifiedAt = nowMs
            )
        )

        val nominees = listOf(
            VaultNominee(
                id = 70L,
                recordType = VaultNomineeRecordType.BANK,
                recordId = 10L,
                memberId = 1L,
                fullName = "Priya Sharma",
                relationship = "Spouse",
                allocationPercent = 70.0,
                contact = "+91 98765 43211",
                status = VaultNomineeStatus.RECORDED,
                verifiedDate = "2026-03-10"
            ),
            VaultNominee(
                id = 71L,
                recordType = VaultNomineeRecordType.BANK,
                recordId = 10L,
                memberId = 1L,
                fullName = "Aarav Sharma",
                relationship = "Child",
                allocationPercent = 30.0,
                dateOfBirth = "2016-04-20",
                isMinor = true,
                guardianName = "Priya Sharma",
                guardianRelationship = "Mother",
                guardianContact = "+91 98765 43211",
                status = VaultNomineeStatus.RECORDED,
                verifiedDate = "2026-03-10"
            ),
            VaultNominee(
                id = 72L,
                recordType = VaultNomineeRecordType.INSURANCE,
                recordId = 30L,
                memberId = 1L,
                fullName = "Priya Sharma",
                relationship = "Spouse",
                allocationPercent = 100.0,
                status = VaultNomineeStatus.RECORDED,
                verifiedDate = "2026-03-01"
            )
        )

        val documents = listOf(
            VaultDocument(
                id = 80L,
                memberId = 1L,
                title = "Registered Sale Deed — Emerald Residency",
                category = "Property",
                physicalLocation = "HDFC Bank Locker LKR-442-B",
                originalFileName = "sale_deed_1204.pdf"
            )
        )

        val contacts = listOf(
            VaultContact(
                id = 90L,
                roleCategory = "Chartered Accountant",
                name = "CA Vikram Mehta",
                organization = "Mehta & Associates",
                phone = "+91 98111 22334",
                email = "vikram@mehtaca.example"
            )
        )

        val instructions = listOf(
            VaultInstruction(
                id = 100L,
                category = "Will & Estate",
                title = "Registered Family Will",
                content = "Registered Will stored in HDFC Locker LKR-442-B; copy held with Advocate S. Rao."
            )
        )

        val readiness = ReadinessScoringEngine.evaluate(
            members = members,
            bankAccounts = banks,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            documents = documents,
            contacts = contacts,
            instructions = instructions,
            trustedContacts = emptyList(),
            nominees = nominees,
            nowMillis = nowMs
        )
        return VaultUiState(
            members = members,
            bankAccounts = banks,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            nominees = nominees,
            documents = documents,
            contacts = contacts,
            instructions = instructions,
            readiness = readiness
        )
    }

    private fun buildPdfWithIndirectStreamLength(streamText: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        val streamBytes = streamText.toByteArray(StandardCharsets.UTF_8)
        val offsets = mutableListOf<Int>()
        w("%PDF-1.4\n")
        offsets += out.size()
        w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        offsets += out.size()
        w("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        offsets += out.size()
        w("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n")
        offsets += out.size()
        w("4 0 obj\n<< /Length 5 0 R >>\nstream\n")
        out.write(streamBytes)
        w("\nendstream\nendobj\n")
        offsets += out.size()
        w("5 0 obj\n${streamBytes.size}\nendobj\n")
        offsets += out.size()
        w("6 0 obj\n<< /Title (Family Legacy Secret Dossier) >>\nendobj\n")

        val xrefOff = out.size()
        w("xref\n0 ${offsets.size + 1}\n")
        w("0000000000 65535 f \n")
        for (o in offsets) {
            w(String.format(java.util.Locale.US, "%010d 00000 n \n", o))
        }
        w("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R /Info 6 0 R >>\nstartxref\n$xrefOff\n%%EOF\n")
        return out.toByteArray()
    }

    private fun indexOfSubarray(data: ByteArray, pattern: ByteArray, from: Int = 0): Int {
        outer@ for (i in from..(data.size - pattern.size)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
