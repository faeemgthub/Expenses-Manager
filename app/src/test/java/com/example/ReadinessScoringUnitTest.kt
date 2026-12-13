package com.example

import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class ReadinessScoringUnitTest {

    @Test
    fun nineCategoriesSumToExactly100Points() {
        assertEquals(9, ReadinessCategoryKey.entries.size)
        assertEquals(100, ReadinessCategoryKey.entries.sumOf { it.weight })
    }

    @Test
    fun emptyVaultNeverAutoMarksCategoriesNotApplicableAndScoresZero() {
        val result = ReadinessScoringEngine.evaluate(
            members = emptyList(),
            bankAccounts = emptyList(),
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList()
        )
        assertEquals(0, result.overallScore)
        assertEquals(100, result.effectiveDenominator)
        assertTrue(result.excludedCategories.isEmpty())
        assertEquals(ReadinessClassification.CRITICAL, result.classification)
        assertTrue(result.criticalGaps.any { it.id == "gap_no_emergency_contact" })
        assertTrue(result.criticalGaps.any { it.id == "gap_no_instructions" })
        assertTrue(result.criticalGaps.any { it.id == "gap_no_will" })
        // Checklist items without evidence cannot be completed
        assertTrue(result.checklist.all { !it.hasSupportingEvidence && !it.isCompleted })
    }

    @Test
    fun explicitNotApplicableExcludesWeightProportionally() {
        val now = System.currentTimeMillis()
        val today = ReadinessScoringEngine.formatEpochYmd(now)
        val self = VaultMember(
            id = 1L,
            fullName = "Aarav Sharma",
            relationship = "Self",
            dateOfBirth = "1990-05-10",
            mobile = "9876543210",
            email = "aarav@example.com",
            address = "Mumbai",
            emergencyContact = "Meera 9876500000",
            idRefs = "PAN: ABCDE1234F",
            updatedAt = now,
            lastVerifiedAt = now
        )
        val bank = VaultBankAccount(
            id = 1L,
            memberId = 1L,
            bankName = "HDFC Bank",
            branch = "Andheri",
            accountHolder = "Aarav Sharma",
            accountType = "Savings Account",
            accountNumber = "50100234891234",
            ifsc = "HDFC0001234",
            nomineeName = "Meera Sharma",
            nomineeVerifiedDate = today,
            branchContact = "18002026161",
            updatedAt = now,
            lastVerifiedAt = now,
            verificationStatus = VaultVerificationStatus.VERIFIED
        )

        val baseline = ReadinessScoringEngine.evaluate(
            members = listOf(self),
            bankAccounts = listOf(bank),
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList(),
            nowMillis = now
        )
        assertEquals(100, baseline.effectiveDenominator)

        val withConfirmedNa = ReadinessScoringEngine.evaluate(
            members = listOf(self),
            bankAccounts = listOf(bank),
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList(),
            confirmedNaByScope = mapOf(
                "FAMILY" to mapOf(
                    ReadinessCategoryKey.PROPERTY_ASSETS.name to "Renting home",
                    ReadinessCategoryKey.LOANS_LIABILITIES.name to "Debt-free"
                )
            ),
            nowMillis = now
        )
        assertEquals(80, withConfirmedNa.effectiveDenominator)
        assertEquals(2, withConfirmedNa.excludedCategories.size)
        assertTrue(
            "Proportional scaling with confirmed N/A categories should raise percentage score",
            withConfirmedNa.overallScore > baseline.overallScore
        )
    }

    @Test
    fun outdatedRecordsLoseVerificationPointsAndFlagOutdatedCount() {
        val now = System.currentTimeMillis()
        val twoYearsAgo = now - TimeUnit.DAYS.toMillis(730L)
        val freshBank = VaultBankAccount(
            id = 1L,
            memberId = 1L,
            bankName = "HDFC",
            branch = "Bandra",
            accountHolder = "Aarav",
            accountNumber = "1234567890",
            ifsc = "HDFC0000012",
            branchContact = "1800",
            nomineeName = "Meera",
            nomineeVerifiedDate = ReadinessScoringEngine.formatEpochYmd(now),
            updatedAt = now,
            lastVerifiedAt = now,
            verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val staleBank = freshBank.copy(lastVerifiedAt = twoYearsAgo)

        val freshEval = ReadinessScoringEngine.evaluate(
            members = emptyList(),
            bankAccounts = listOf(freshBank),
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList(),
            nowMillis = now
        )
        val staleEval = ReadinessScoringEngine.evaluate(
            members = emptyList(),
            bankAccounts = listOf(staleBank),
            investments = emptyList(),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList(),
            nowMillis = now
        )

        val freshBankScore = freshEval.categories.first { it.category == ReadinessCategoryKey.BANK_ACCOUNTS }.earnedWeightPoints
        val staleBankScore = staleEval.categories.first { it.category == ReadinessCategoryKey.BANK_ACCOUNTS }.earnedWeightPoints
        assertEquals(10.0, freshBankScore, 0.01)
        assertTrue("Stale bank record must score strictly lower than fresh record", staleBankScore < freshBankScore)
        assertEquals(1, staleEval.outdatedRecordsCount)
    }

    @Test
    fun completeFamilyReachesExcellentAndDeduplicatesSharedRecordsWithHistoryDelta() {
        val now = System.currentTimeMillis()
        val today = ReadinessScoringEngine.formatEpochYmd(now)

        val self = VaultMember(
            id = 1L, fullName = "Aarav Sharma", relationship = "Self",
            dateOfBirth = "1988-03-15", mobile = "9876543210", email = "aarav@example.com",
            address = "Pune", emergencyContact = "Meera 9876543211", idRefs = "PAN: ABCDE1234F",
            updatedAt = now, lastVerifiedAt = now
        )
        val spouse = VaultMember(
            id = 2L, fullName = "Meera Sharma", relationship = "Spouse",
            dateOfBirth = "1990-07-20", mobile = "9876543211", email = "meera@example.com",
            address = "Pune", emergencyContact = "Aarav 9876543210", idRefs = "PAN: FGHIJ5678K",
            consentConfirmed = true, updatedAt = now, lastVerifiedAt = now
        )
        val jointBank = VaultBankAccount(
            id = 10L, memberId = 1L, bankName = "ICICI Bank", branch = "Kothrud",
            accountHolder = "Aarav Sharma", accountType = "Joint Account",
            accountNumber = "000401234567", ifsc = "ICIC0000004", jointHolder = "Meera Sharma",
            nomineeName = "Rohan Sharma", nomineeVerifiedDate = today, branchContact = "18001080",
            updatedAt = now, lastVerifiedAt = now, verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val epf = VaultInvestment(
            id = 20L, memberId = 1L, category = "EPF", institutionName = "EPFO",
            accountOrFolio = "100123456789", nomineeName = "Meera Sharma",
            nomineeVerifiedDate = today, statementDate = today,
            updatedAt = now, lastVerifiedAt = now, verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val term = VaultInsurance(
            id = 30L, memberId = 1L, section = "Term Life", insurer = "ICICI Pru",
            policyNumber = "POL998877", policyholder = "Aarav Sharma", lifeAssuredOrMembers = "Aarav Sharma",
            sumAssured = 15_000_000.0, nextPremiumDueDate = today, nomineeName = "Meera Sharma",
            nomineeVerifiedDate = today, claimHelpline = "18602667766",
            updatedAt = now, lastVerifiedAt = now, verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val floater = VaultInsurance(
            id = 31L, memberId = 1L, section = "Health", insurer = "HDFC ERGO",
            policyNumber = "HLT554433", policyholder = "Aarav Sharma", lifeAssuredOrMembers = "Aarav Sharma, Meera Sharma",
            planType = "Family Floater", sumAssured = 1_500_000.0, nextPremiumDueDate = today,
            nomineeName = "Meera Sharma", nomineeVerifiedDate = today, claimHelpline = "18002700700",
            updatedAt = now, lastVerifiedAt = now, verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val home = VaultAsset(
            id = 40L, memberId = 1L, assetType = "Residential Property", description = "Pune Flat",
            ownerName = "Aarav Sharma", jointOwner = "Meera Sharma", documentRef = "REG-2019-9921",
            storageLocation = "ICICI Bank Locker #12", updatedAt = now, lastVerifiedAt = now,
            verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val loan = VaultLiability(
            id = 50L, memberId = 1L, liabilityType = "Home Loan", lender = "SBI",
            outstandingPrincipal = 2_500_000.0, emi = 28_000.0, coBorrower = "Meera Sharma",
            lenderContact = "18001234", updatedAt = now, lastVerifiedAt = now,
            verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val docs = listOf(
            VaultDocument(id = 60L, memberId = 1L, title = "Insurance Policies", category = "Insurance Policy", physicalLocation = "Home Safe Folder A", updatedAt = now),
            VaultDocument(id = 61L, memberId = 1L, title = "Sale Deed", category = "Property Registry", physicalLocation = "Bank Locker #12", updatedAt = now),
            VaultDocument(id = 62L, memberId = null, title = "Family Will", category = "Will", physicalLocation = "Lawyer Office + Home Safe", updatedAt = now)
        )
        val contacts = listOf(
            VaultContact(id = 70L, name = "CA Rajesh", roleCategory = "CA", phone = "9999900000", updatedAt = now, lastVerifiedAt = now)
        )
        val instructions = listOf(
            VaultInstruction(id = 80L, category = "Physical Documents", title = "First 7 Days Guide", content = "All original deeds are in ICICI Locker #12.", isChecklistItem = false, updatedAt = now)
        )
        val trusted = listOf(
            VaultTrustedContact(id = 90L, name = "Meera Sharma", relationship = "Spouse", grantedAt = now)
        )

        val full = ReadinessScoringEngine.evaluate(
            members = listOf(self, spouse),
            bankAccounts = listOf(jointBank),
            investments = listOf(epf),
            insurances = listOf(term, floater),
            assets = listOf(home),
            liabilities = listOf(loan),
            documents = docs,
            contacts = contacts,
            instructions = instructions,
            trustedContacts = trusted,
            confirmedChecklistKeys = setOf("family_knows_report_location"),
            lastVaultReportAt = now,
            nowMillis = now
        )

        assertTrue("Well-documented family should reach Excellent (90-100), got ${full.overallScore}", full.overallScore >= 95)
        assertEquals(ReadinessClassification.EXCELLENT, full.classification)
        assertEquals(0, full.criticalIssuesCount)
        assertEquals(2, full.memberScores.size)
        // Joint Bank + Family Floater + Joint Property + Co-borrowed Loan = 4 shared records deduplicated
        assertEquals(4, full.sharedRecordsCount)
        assertTrue("Spouse member view should include shared records", full.memberScores.first { it.memberId == 2L }.sharedRecordCount >= 3)

        // Snapshot comparison verifies history delta calculation
        val priorSnapshot = VaultReadinessSnapshotEntity(
            id = 1L,
            recordedAt = now - TimeUnit.DAYS.toMillis(30L),
            dateYmd = "2026-11-13",
            scopeKey = "FAMILY",
            overallScore = 62,
            effectiveDenominator = 100,
            categoryScoresJson = """{"FAMILY_INFO":8,"BANK_ACCOUNTS":6,"NOMINEES":4,"EMERGENCY_PREP":4}"""
        )
        val delta = ReadinessScoringEngine.compareWithSnapshot(full, priorSnapshot)
        assertEquals(full.overallScore - 62, delta.delta)
        assertTrue(delta.completedActions.isNotEmpty())
        assertTrue(delta.newGaps.isEmpty())
    }
}
