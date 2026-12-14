package com.example

import com.example.data.*
import com.example.domain.InsuranceUtils
import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.domain.ReadinessCategoryKey
import com.example.vault.domain.ReadinessScoringEngine
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.ui.VaultSection
import com.example.widget.computeWidgetFinancialSnapshot
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

/**
 * Comprehensive pure-JVM regression test suite for the Expense Manager & Family Legacy Vault
 * technical audit: financial calculation accuracy, credit-card non-double-counting, global
 * DD-MM-YYYY date standardization & UTC-safe picker conversion, and full Family Legacy Vault
 * nominee lifecycle & Readiness Score integration.
 */
class AuditRegressionUnitTest {

    // =========================================================================
    // 1. FINANCIAL CALCULATION INTEGRITY & ZERO CARD BILL DOUBLE-COUNTING
    // =========================================================================

    @Test
    fun `credit card bill payment is excluded from operating expenses across helpers widget and excel`() {
        val cardSpend = TransactionEntity(
            id = 1L,
            amount = 5000.0,
            category = "Shopping",
            isIncome = false,
            note = "Headphones",
            tags = "",
            date = "2026-12-10",
            paymentMode = "c:1"
        )
        val cardBillPay = TransactionEntity(
            id = 2L,
            amount = 5000.0,
            category = "Credit Card",
            isIncome = false,
            note = "Paid Visa bill",
            tags = "card-payment,card:1",
            date = "2026-12-12",
            paymentMode = "a:1"
        )
        val grocery = TransactionEntity(
            id = 3L,
            amount = 1200.0,
            category = "Groceries",
            isIncome = false,
            note = "Supermarket",
            tags = "",
            date = "2026-12-12",
            paymentMode = "a:1"
        )
        val salary = TransactionEntity(
            id = 4L,
            amount = 80000.0,
            category = "Income",
            isIncome = true,
            note = "Salary",
            tags = "",
            date = "2026-12-01",
            paymentMode = "a:1"
        )

        assertTrue(MoneyUtils.isCardBillPayment(cardBillPay))
        assertFalse(MoneyUtils.isOperatingExpense(cardBillPay))
        assertTrue(MoneyUtils.isOperatingExpense(cardSpend))
        assertTrue(MoneyUtils.isOperatingExpense(grocery))
        assertFalse(MoneyUtils.isOperatingExpense(salary))
        assertEquals(1L, MoneyUtils.extractCardIdFromTags(cardBillPay.tags))

        val txs = listOf(salary, cardSpend, cardBillPay, grocery)
        val totalOperatingExpense = txs.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
        // Must be 5,000 + 1,200 = 6,200 (NEVER 11,200)
        assertEquals(6200.0, totalOperatingExpense, 0.001)

        // Widget snapshot must also exclude cardBillPay from todaySpent and monthExpense
        val snap = computeWidgetFinancialSnapshot(
            accounts = listOf(AccountEntity(1L, "HDFC Bank", 73800.0)),
            transactions = txs,
            cards = listOf(CreditCardEntity(1L, "Visa", "4242", 100000.0, 0.0, 25)),
            loans = emptyList(),
            recurring = emptyList(),
            prefs = AppPreferences(currency = "₹", monthlyBudget = 20000.0),
            todayYmd = "2026-12-12",
            yearMonth = 2026 to 11
        )
        assertEquals(1200.0, snap.todaySpent, 0.001)
        assertEquals(1, snap.todayCount)
        assertEquals(6200.0, snap.monthExpense, 0.001)
        assertEquals(13800.0, snap.budgetRemaining ?: -1.0, 0.001)

        // Excel XML export must report operating expense (6200) rather than double-counted 11200
        val xml = MoneyUtils.exportToExcelXml(
            transactions = txs,
            accounts = listOf(AccountEntity(1L, "HDFC Bank", 73800.0)),
            cards = emptyList(),
            loans = emptyList(),
            currency = "₹"
        )
        assertTrue(xml.contains("<Data ss:Type=\"Number\">6200.0</Data>"))
        assertFalse(xml.contains("<Data ss:Type=\"Number\">11200.0</Data>"))
        // Exported dates must be DD-MM-YYYY
        assertTrue(xml.contains("12-12-2026"))
        assertTrue(xml.contains("10-12-2026"))
    }

    @Test
    fun `closing balance equals opening plus credits minus debits and transfers preserve total`() {
        val openingBank = 50000.0
        val openingCash = 5000.0
        val salaryCredit = 40000.0
        val expenseDebit = 12345.67
        val transferBankToCash = 8000.0

        val bankAfterCredit = MoneyUtils.addMoney(openingBank, salaryCredit)
        val bankAfterDebit = MoneyUtils.subMoney(bankAfterCredit, expenseDebit)
        val totalBeforeTransfer = MoneyUtils.addMoney(bankAfterDebit, openingCash)

        val bankAfterTransfer = MoneyUtils.subMoney(bankAfterDebit, transferBankToCash)
        val cashAfterTransfer = MoneyUtils.addMoney(openingCash, transferBankToCash)
        val totalAfterTransfer = MoneyUtils.addMoney(bankAfterTransfer, cashAfterTransfer)

        assertEquals(77654.33, bankAfterDebit, 0.0)
        assertEquals(totalBeforeTransfer, totalAfterTransfer, 0.0)
        assertEquals(82654.33, totalAfterTransfer, 0.0)
    }

    // =========================================================================
    // 2. GLOBAL DD-MM-YYYY STANDARDIZATION & UTC DATE PICKER SAFETY
    // =========================================================================

    @Test
    fun `dd mm yyyy formatting parsing leap years and year boundaries are exact`() {
        assertEquals("13-12-2026", MoneyUtils.formatDisplayDate("2026-12-13"))
        assertEquals("31-12-2026", MoneyUtils.formatDisplayDate("2026-12-31"))
        assertEquals("01-01-2027", MoneyUtils.formatDisplayDate("2027-01-01"))
        assertEquals("29-02-2024", MoneyUtils.formatDisplayDate("2024-02-29"))
        // Already DD-MM-YYYY stays idempotent
        assertEquals("13-12-2026", MoneyUtils.formatDisplayDate("13-12-2026"))
        // Non-date text passes through gracefully
        assertEquals("Day 5 monthly", MoneyUtils.formatDisplayDate("Day 5 monthly"))
        assertEquals("", MoneyUtils.formatDisplayDate(""))

        // Parsing back to canonical ISO storage YYYY-MM-DD
        assertEquals("2026-12-13", MoneyUtils.parseDmyToYmd("13-12-2026"))
        assertEquals("2024-02-29", MoneyUtils.parseDmyToYmd("29-02-2024"))
        assertEquals("2027-01-01", MoneyUtils.parseDmyToYmd("01-01-2027"))
        assertNull("2025 is not a leap year", MoneyUtils.parseDmyToYmd("29-02-2025"))
        assertNull("April only has 30 days", MoneyUtils.parseDmyToYmd("31-04-2026"))
        assertNull("Invalid month 13", MoneyUtils.parseDmyToYmd("10-13-2026"))

        // Leap-year helper boundaries
        assertTrue(MoneyUtils.isLeapYear(2024))
        assertFalse(MoneyUtils.isLeapYear(2025))
        assertFalse(MoneyUtils.isLeapYear(1900))
        assertTrue(MoneyUtils.isLeapYear(2000))
        assertEquals(29, MoneyUtils.daysInMonthExact(2024, 2))
        assertEquals(28, MoneyUtils.daysInMonthExact(2025, 2))
    }

    @Test
    fun `utc date picker millis roundtrip has zero timezone day shift across timezones`() {
        val originalTz = TimeZone.getDefault()
        try {
            val testDates = listOf("2024-02-29", "2026-12-31", "2027-01-01", "1990-05-15")
            for (tzId in listOf("America/Los_Angeles", "UTC", "Asia/Kolkata", "Pacific/Auckland")) {
                TimeZone.setDefault(TimeZone.getTimeZone(tzId))
                for (ymd in testDates) {
                    val utcMillis = MoneyUtils.ymdToUtcMillis(ymd)
                    assertNotNull("Expected valid UTC millis for $ymd in $tzId", utcMillis)
                    val roundTripped = MoneyUtils.utcMillisToYmd(utcMillis!!)
                    assertEquals("Timezone shift detected for $ymd in $tzId", ymd, roundTripped)
                }
            }
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun `user facing date helpers across expense manager insurance and vault emit dd mm yyyy`() {
        val header = MoneyUtils.friendlyDateHeader("2026-12-13")
        assertTrue("Expected DD-MM-YYYY in friendlyDateHeader, got $header", header.endsWith(", 13-12-2026"))
        assertEquals("13-12-2026", MoneyUtils.formatDisplayDate("2026-12-13"))
        assertEquals("20-12-2026", MoneyUtils.formatDisplayDate("2026-12-20"))
        val loanDue = MoneyUtils.dueInfo(15)
        assertTrue("Expected DD-MM-YYYY in dueInfo label, got ${loanDue.label}", Regex(""".*\d{2}-\d{2}-\d{4}$""").matches(loanDue.label))

        val dueLater = InsuranceUtils.dueInfo("2027-08-15", "Yearly", todayYmd = "2026-12-13")
        assertEquals("Renews 15-08-2027", dueLater.label)

        val utcMidnight = MoneyUtils.ymdToUtcMillis("2026-12-13")!!
        // Formatted timestamp must match DD-MM-YYYY pattern
        val formattedTs = VaultSummaryCalculator.formatDateTimestamp(utcMidnight)
        assertTrue("Expected DD-MM-YYYY format, got $formattedTs", Regex("""^\d{2}-\d{2}-\d{4}$""").matches(formattedTs))
    }

    // =========================================================================
    // 3. COMPLETE FAMILY LEGACY VAULT NOMINEE MANAGEMENT & READINESS INTEGRATION
    // =========================================================================

    @Test
    fun `nominee validator enforces allocation bounds minor guardian and date rules`() {
        val today = "2026-12-13"
        val existing60 = VaultNominee(
            id = 1L,
            recordType = VaultNomineeRecordType.BANK,
            recordId = 10L,
            memberId = 1L,
            fullName = "Meera Sharma",
            relationship = "Spouse",
            dateOfBirth = "1990-07-20",
            allocationPercent = 60.0,
            status = VaultNomineeStatus.RECORDED
        )

        // Adding second nominee with 40% -> exactly 100%, valid with no warning
        val valid40 = VaultNominee(
            id = 0L,
            recordType = VaultNomineeRecordType.BANK,
            recordId = 10L,
            memberId = 1L,
            fullName = "Rohan Sharma",
            relationship = "Son",
            dateOfBirth = "2018-04-10",
            allocationPercent = 40.0,
            isMinor = true,
            guardianName = "Meera Sharma",
            guardianRelationship = "Mother",
            status = VaultNomineeStatus.RECORDED
        )
        val r1 = VaultNomineeValidator.validate(valid40, listOf(existing60), todayYmd = today)
        assertTrue(r1.isValid)
        assertNull(r1.warningMessage)

        // Adding second nominee with 50% -> total 110% -> rejected!
        val over50 = valid40.copy(allocationPercent = 50.0)
        val r2 = VaultNomineeValidator.validate(over50, listOf(existing60), todayYmd = today)
        assertFalse(r2.isValid)
        assertTrue(r2.errorMessage?.contains("100%") == true)

        // Adding partial 20% -> total 80% -> valid with allocation warning
        val partial20 = valid40.copy(allocationPercent = 20.0)
        val r3 = VaultNomineeValidator.validate(partial20, listOf(existing60), todayYmd = today)
        assertTrue(r3.isValid)
        assertNotNull(r3.warningMessage)

        // Minor without guardian name -> rejected!
        val minorNoGuardian = valid40.copy(guardianName = "")
        val r4 = VaultNomineeValidator.validate(minorNoGuardian, listOf(existing60), todayYmd = today)
        assertFalse(r4.isValid)
        assertTrue(r4.errorMessage?.contains("guardian", ignoreCase = true) == true)

        // Future DOB -> rejected!
        val futureDob = valid40.copy(dateOfBirth = "2028-01-01")
        val r5 = VaultNomineeValidator.validate(futureDob, listOf(existing60), todayYmd = today)
        assertFalse(r5.isValid)
        assertTrue(r5.errorMessage?.contains("future", ignoreCase = true) == true)

        // NOT_APPLICABLE status -> valid without name or allocation
        val naEntry = VaultNominee(
            id = 0L,
            recordType = VaultNomineeRecordType.BANK,
            recordId = 10L,
            memberId = 1L,
            fullName = "",
            relationship = "",
            allocationPercent = 0.0,
            status = VaultNomineeStatus.NOT_APPLICABLE,
            notes = "Joint Either-or-Survivor"
        )
        val r6 = VaultNomineeValidator.validate(naEntry, emptyList(), todayYmd = today)
        assertTrue(r6.isValid)
    }

    @Test
    fun `adding editing deleting and marking nominees NA updates vault summary and readiness score live`() {
        val now = System.currentTimeMillis()
        val today = ReadinessScoringEngine.formatEpochYmd(now)

        val self = VaultMember(
            id = 1L, fullName = "Aarav Sharma", relationship = "Self",
            dateOfBirth = "1988-03-15", mobile = "9876543210", email = "aarav@example.com",
            address = "Pune", emergencyContact = "Meera 9876543211", idRefs = "PAN: ABCDE1234F",
            updatedAt = now, lastVerifiedAt = now
        )
        val bankNoNominee = VaultBankAccount(
            id = 10L, memberId = 1L, bankName = "HDFC Bank", branch = "Andheri",
            accountHolder = "Aarav Sharma", accountType = "Savings Account",
            accountNumber = "50100234891234", ifsc = "HDFC0001234",
            nomineeName = "", nomineeVerifiedDate = "", branchContact = "18002026161",
            updatedAt = now, lastVerifiedAt = now, verificationStatus = VaultVerificationStatus.VERIFIED
        )
        val invNoNominee = VaultInvestment(
            id = 20L, memberId = 1L, category = "Mutual Funds", institutionName = "PPFAS",
            accountOrFolio = "98765432", nomineeName = "", nomineeVerifiedDate = "",
            statementDate = today, updatedAt = now, lastVerifiedAt = now,
            verificationStatus = VaultVerificationStatus.VERIFIED
        )

        // State 1: Both records missing nominees
        val s1 = VaultSummaryCalculator.computeSummary(
            members = listOf(self),
            bankAccounts = listOf(bankNoNominee),
            investments = listOf(invNoNominee),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            nominees = emptyList()
        )
        assertEquals(2, s1.missingNomineeCount)
        val r1 = ReadinessScoringEngine.evaluate(
            members = listOf(self),
            bankAccounts = listOf(bankNoNominee),
            investments = listOf(invNoNominee),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList(),
            nominees = emptyList(),
            nowMillis = now
        )
        val nomScoreBefore = r1.categories.first { it.category == ReadinessCategoryKey.NOMINEES }.earnedWeightPoints
        assertEquals(0.0, nomScoreBefore, 0.01)
        val missingGap = r1.criticalGaps.firstOrNull { it.id == "gap_bank_nominee" }
        assertNotNull(missingGap)
        assertEquals(VaultSection.NOMINEES, missingGap!!.targetSection)

        // State 2: Add two split nominees (60% + 40% = 100%) to bank, and mark investment as NOT_APPLICABLE
        val dedicatedNominees = listOf(
            VaultNominee(
                id = 101L, recordType = VaultNomineeRecordType.BANK, recordId = 10L, memberId = 1L,
                fullName = "Meera Sharma", relationship = "Spouse", allocationPercent = 60.0,
                status = VaultNomineeStatus.RECORDED, verifiedDate = today
            ),
            VaultNominee(
                id = 102L, recordType = VaultNomineeRecordType.BANK, recordId = 10L, memberId = 1L,
                fullName = "Rohan Sharma", relationship = "Son", allocationPercent = 40.0,
                isMinor = true, guardianName = "Meera Sharma", guardianRelationship = "Mother",
                status = VaultNomineeStatus.RECORDED, verifiedDate = today
            ),
            VaultNominee(
                id = 103L, recordType = VaultNomineeRecordType.INVESTMENT, recordId = 20L, memberId = 1L,
                fullName = "Not Applicable", relationship = "", allocationPercent = 0.0,
                status = VaultNomineeStatus.NOT_APPLICABLE, notes = "Joint Either-or-Survivor"
            )
        )
        val s2 = VaultSummaryCalculator.computeSummary(
            members = listOf(self),
            bankAccounts = listOf(bankNoNominee),
            investments = listOf(invNoNominee),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            nominees = dedicatedNominees
        )
        assertEquals(0, s2.missingNomineeCount)
        val bankTracker = s2.nomineeItems.first { it.recordCategoryKey == VaultNomineeRecordType.BANK }
        assertEquals(2, bankTracker.nominees.size)
        assertEquals(100.0, bankTracker.totalAllocationPercent, 0.01)
        assertEquals(VaultNomineeStatus.RECORDED, bankTracker.nomineeStatus)
        val invTracker = s2.nomineeItems.first { it.recordCategoryKey == VaultNomineeRecordType.INVESTMENT }
        assertEquals(VaultNomineeStatus.NOT_APPLICABLE, invTracker.nomineeStatus)

        val r2 = ReadinessScoringEngine.evaluate(
            members = listOf(self),
            bankAccounts = listOf(bankNoNominee),
            investments = listOf(invNoNominee),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            instructions = emptyList(),
            trustedContacts = emptyList(),
            nominees = dedicatedNominees,
            nowMillis = now
        )
        val nomScoreAfter = r2.categories.first { it.category == ReadinessCategoryKey.NOMINEES }.earnedWeightPoints
        assertTrue("Nominee score should increase significantly after adding nominees", nomScoreAfter > nomScoreBefore)
        assertNull(r2.criticalGaps.firstOrNull { it.id == "gap_bank_nominee" })
        assertTrue("Overall readiness score should improve", r2.overallScore > r1.overallScore)

        // State 3: Delete bank nominees -> missing nominee returns immediately
        val afterDelete = dedicatedNominees.filterNot { it.recordId == 10L }
        val s3 = VaultSummaryCalculator.computeSummary(
            members = listOf(self),
            bankAccounts = listOf(bankNoNominee),
            investments = listOf(invNoNominee),
            insurances = emptyList(),
            assets = emptyList(),
            liabilities = emptyList(),
            documents = emptyList(),
            contacts = emptyList(),
            nominees = afterDelete
        )
        assertEquals(1, s3.missingNomineeCount)
    }
}
