package com.example

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.FinancialReportType
import com.example.domain.MoneyUtils
import com.example.domain.PdfStatementGenerator
import com.example.domain.TransactionKind
import com.example.vault.pdf.PdfPasswordEncryptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterAuditVerificationTest {

    @Test
    fun classificationSeparatesConsumptionLoanInvestmentInsuranceCardAndTransfer() {
        val grocery = TransactionEntity(1L, 1250.0, "Food", false, "DMart groceries", "", "2026-12-05", "a:1")
        val salary = TransactionEntity(2L, 85000.0, "Income", true, "Monthly Salary", "", "2026-12-01", "a:1")
        val emi = TransactionEntity(3L, 29285.0, "Bills", false, "EMI – Home Loan", "emi,loan:10", "2026-12-10", "a:1", principalPart = 8200.0, interestPart = 21085.0)
        val ppf = TransactionEntity(4L, 12500.0, "Other", false, "PPF deposit", "", "2026-12-06", "a:1")
        val health = TransactionEntity(5L, 18000.0, "Bills", false, "Star Health Insurance", "insurance,ins:1", "2026-12-08", "a:1")
        val cardBill = TransactionEntity(6L, 6400.0, "Bills", false, "Card bill – HDFC", "card-payment,card:2", "2026-12-09", "a:1")
        val overridden = grocery.copy(id = 7L, txKind = TransactionKind.INVESTMENT_CONTRIBUTION.name)

        assertEquals(TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(grocery))
        assertEquals(TransactionKind.INCOME, FinancialAnalyticsEngine.classifyTransaction(salary))
        assertEquals(TransactionKind.LOAN_EMI_REPAYMENT, FinancialAnalyticsEngine.classifyTransaction(emi))
        assertEquals(TransactionKind.INVESTMENT_CONTRIBUTION, FinancialAnalyticsEngine.classifyTransaction(ppf))
        assertEquals(TransactionKind.INSURANCE_PREMIUM, FinancialAnalyticsEngine.classifyTransaction(health))
        assertEquals(TransactionKind.CREDIT_CARD_PAYMENT, FinancialAnalyticsEngine.classifyTransaction(cardBill))
        assertEquals(TransactionKind.INVESTMENT_CONTRIBUTION, FinancialAnalyticsEngine.classifyTransaction(overridden))
    }

    @Test
    fun summarizePeriodSeparatesMetricsAndHandlesZeroIncomeAndDeficitSafely() {
        val accs = listOf(AccountEntity(1L, "HDFC Bank", 100_000.0))
        val txs = listOf(
            TransactionEntity(1L, 50_000.0, "Income", true, "Salary", "", "2026-11-01", "a:1"),
            TransactionEntity(2L, 10_000.0, "Food", false, "Groceries", "", "2026-11-05", "a:1"),
            TransactionEntity(3L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:1", "2026-11-10", "a:1", principalPart = 8000.0, interestPart = 21285.0),
            TransactionEntity(4L, 15_000.0, "Other", false, "SIP Nifty 50", "", "2026-11-12", "a:1")
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(txs, emptyList(), accs, "2026-11-01", "2026-11-30")
        assertEquals(50_000.0, summary.totalIncome, 0.01)
        assertEquals(10_000.0, summary.consumptionExpenses, 0.01)
        assertEquals(8_000.0, summary.loanPrincipalPaid, 0.01)
        assertEquals(21_285.0, summary.loanInterestPaid, 0.01)
        assertEquals(15_000.0, summary.investmentContributions, 0.01)
        assertEquals(54_285.0, summary.totalCashOutflow, 0.01)
        assertEquals(-4_285.0, summary.netCashFlow, 0.01)
        assertTrue(summary.isCashDeficit)
        assertNotNull(summary.savingsRatePercent)
        assertTrue(summary.savingsRatePercent!! < 0.0)

        // Zero-income period must return null savingsRatePercent (never NaN or Infinity)
        val noIncomeSummary = FinancialAnalyticsEngine.summarizePeriod(
            txs.filter { !it.isIncome }, emptyList(), accs, "2026-11-01", "2026-11-30"
        )
        assertNull(noIncomeSummary.savingsRatePercent)
        assertTrue(noIncomeSummary.isCashDeficit)
    }

    @Test
    fun accountReconciliationSatisfiesOpeningPlusCreditsMinusDebitsEqualsClosing() {
        val acc = AccountEntity(1L, "Primary Bank", 50_000.0)
        val txs = listOf(
            TransactionEntity(1L, 20_000.0, "Income", true, "Salary", "", "2026-10-05", "a:1"),
            TransactionEntity(2L, 5_000.0, "Food", false, "Groceries", "", "2026-10-12", "a:1"),
            TransactionEntity(3L, 10_000.0, "Shopping", false, "Post-period spend", "", "2026-11-02", "a:1")
        )
        val tr = listOf(TransferEntity(1L, 3_000.0, "a:1", "a:2", "2026-10-15"))

        val rows = FinancialAnalyticsEngine.summarizeByAccount(
            accounts = listOf(acc),
            transactions = txs,
            transfers = tr,
            startYmd = "2026-10-01",
            endYmd = "2026-10-31"
        )
        val row = rows.single()
        // Current = 50,000; after Oct 31 we spent 10,000 => Oct 31 closing was 60,000
        assertEquals(60_000.0, row.closingBalance, 0.01)
        assertEquals(20_000.0, row.totalCredits, 0.01)
        assertEquals(8_000.0, row.totalDebits, 0.01) // 5,000 tx + 3,000 transfer out
        assertEquals(48_000.0, row.openingBalance, 0.01)
        assertEquals(row.closingBalance, row.openingBalance + row.totalCredits - row.totalDebits, 0.01)
    }

    @Test
    fun duplicateDetectionAndDataQualityCatchDuplicateEmiAndMisclassifiedInvestment() {
        val txs = listOf(
            TransactionEntity(10L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:1", "2026-12-10", "a:1"),
            TransactionEntity(11L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:1", "2026-12-10", "a:1"),
            TransactionEntity(12L, 10_000.0, "Other", false, "PPF Contribution", "", "2026-12-11", "a:1"),
            TransactionEntity(13L, 250.0, "Food", false, "Lunch", "", "2026-12-11", "a:1")
        )
        val accs = listOf(AccountEntity(1L, "Bank", 10_000.0, lastReconciledAt = 0L))

        val dups = FinancialAnalyticsEngine.findPotentialDuplicates(txs)
        assertEquals(1, dups.size)
        assertEquals(29_285.0, dups.first().amount, 0.01)
        assertEquals(2, dups.first().transactions.size)

        val report = FinancialAnalyticsEngine.scanDataQuality(txs, accs)
        assertEquals(1, report.duplicateGroups.size)
        assertEquals(1, report.misclassifiedInvestments.size)
        assertEquals(0, report.invalidAmountOrDate.size)
        assertEquals(1, report.unreconciledAccounts.size)
        assertEquals(3, report.totalIssues)
    }

    @Test
    fun debtFreePlanEmergencyFundCalendarMerchantsAndYearlyWorkAccurately() {
        val loans = listOf(
            LoanEntity(1L, "Personal Loan", 200_000.0, 100_000.0, 6_000.0, 14.0, 5),
            LoanEntity(2L, "Car Loan", 300_000.0, 80_000.0, 5_000.0, 8.5, 10)
        )
        val cards = listOf(
            CreditCardEntity(1L, "HDFC Card", "1234", 100_000.0, 20_000.0, 15, statementBalance = 20_000.0, minDue = 2_000.0)
        )
        val plan = FinancialAnalyticsEngine.computeDebtFreePlan(loans, cards, extraMonthlyPayment = 5_000.0)
        assertEquals(200_000.0, plan.totalDebt, 0.01)
        assertTrue(plan.avalancheTotalInterest <= plan.snowballTotalInterest)
        assertEquals("HDFC Card", plan.avalancheOrder.first()) // 36% APR highest
        assertEquals("HDFC Card", plan.snowballOrder.first()) // 20k smallest balance

        val accounts = listOf(AccountEntity(1L, "Savings", 120_000.0))
        val txs = listOf(
            TransactionEntity(1L, 30_000.0, "Food", false, "Swiggy", "", "2026-11-05", "a:1"),
            TransactionEntity(2L, 10_000.0, "Food", false, "Swiggy", "", "2026-11-12", "a:1"),
            TransactionEntity(3L, 20_000.0, "Food", false, "Zomato", "", "2026-10-08", "a:1")
        )
        val ef = FinancialAnalyticsEngine.computeEmergencyFundStatus(accounts, txs, targetMonths = 6)
        assertEquals(120_000.0, ef.liquidCash, 0.01)
        assertEquals(30_000.0, ef.averageMonthlyEssentialBurn, 0.01) // (40k + 20k) / 2
        assertEquals(4.0, ef.monthsCovered, 0.01)
        assertEquals(60_000.0, ef.shortfall, 0.01)

        val merchants = FinancialAnalyticsEngine.computeMerchantAnalysis(txs)
        assertEquals("Swiggy", merchants.first().merchant)
        assertEquals(40_000.0, merchants.first().totalSpent, 0.01)
        assertEquals(2, merchants.first().txCount)

        val events = FinancialAnalyticsEngine.computeFinancialCalendarEvents(
            loans = loans,
            cards = cards,
            recurring = listOf(RecurringEntity(1L, "Broadband", 999.0, "Bills", 12)),
            insurances = listOf(InsuranceEntity(1L, "Health Plan", "Health", premiumAmount = 15_000.0, nextDueDate = "2026-12-20")),
            transactions = emptyList(),
            year = 2026,
            month = 11 // Dec
        )
        assertEquals(5, events.size)
        assertFalse(events.any { it.isPaid })

        val yearly = FinancialAnalyticsEngine.computeYearlyComparison(txs, 2026)
        assertEquals(12, yearly.size)
        assertEquals(40_000.0, yearly[10].consumption, 0.01) // Nov (index 10)
    }

    @Test
    fun pdfBoundsDateFormattingAndPdfPasswordPolicyWorkCorrectly() {
        val (yStart, yEnd, _) = PdfStatementGenerator.resolvePeriodBounds(2026, 11, FinancialReportType.YEARLY_FINANCIAL)
        assertEquals("2026-01-01", yStart)
        assertEquals("2026-12-31", yEnd)

        val (cStart, cEnd, _) = PdfStatementGenerator.resolvePeriodBounds(2026, 11, FinancialReportType.CUSTOM_DATE_RANGE, "2026-12-15", "2026-12-01")
        assertEquals("2026-12-01", cStart)
        assertEquals("2026-12-15", cEnd)

        assertTrue(MoneyUtils.isValidYmd("2026-12-10"))
        assertFalse(MoneyUtils.isValidYmd("2026-02-30"))
        assertEquals("10-12-2026", MoneyUtils.formatDisplayDate("2026-12-10"))

        // Verify AES-256 PDF encryptor rejects weak/mismatched passwords and accepts strong policy
        val weakCheck = PdfPasswordEncryptor.validatePassword("short", "short")
        assertFalse(weakCheck.isValid)
        val mismatchCheck = PdfPasswordEncryptor.validatePassword("FamilyVault#2026", "Different#2026")
        assertFalse(mismatchCheck.isValid)
        val strongCheck = PdfPasswordEncryptor.validatePassword("FamilyVault#2026", "FamilyVault#2026")
        assertTrue(strongCheck.isValid)
    }
}
