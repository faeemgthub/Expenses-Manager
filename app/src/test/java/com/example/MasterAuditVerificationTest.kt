package com.example

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.NetWorthSnapshotEntity
import com.example.data.RecurringEntity
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.AppUpdateManager
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.FinancialReportType
import com.example.domain.MoneyUtils
import com.example.domain.PdfStatementGenerator
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.RecurringItemSource
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.DangerRedDark
import com.example.ui.theme.DangerRedLight
import com.example.ui.theme.IncomeGreen
import com.example.ui.theme.IncomeGreenDeep
import com.example.ui.theme.KeptGoldDark
import com.example.ui.theme.KeptGoldLight
import com.example.ui.theme.TransferBlueDark
import com.example.ui.theme.TransferBlueLight
import com.example.ui.theme.WarningAmberDark
import com.example.ui.theme.WarningAmberLight
import com.example.vault.data.VaultAsset
import com.example.vault.data.VaultBankAccount
import com.example.vault.data.VaultInvestment
import com.example.vault.data.VaultLiability
import com.example.vault.pdf.PdfPasswordEncryptor
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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
        // Real expenses = consumption (10,000) + loan interest (21,285) = 31,285 (principal & SIP excluded)
        assertEquals(31_285.0, summary.totalRealExpenses, 0.01)
        assertEquals(18_715.0, summary.savingsAmount, 0.01)
        assertNotNull(summary.savingsRatePercent)
        assertEquals(37.43, summary.savingsRatePercent!!, 0.01)

        // Zero-income period must return null savingsRatePercent (never NaN or Infinity)
        val noIncomeSummary = FinancialAnalyticsEngine.summarizePeriod(
            txs.filter { !it.isIncome }, emptyList(), accs, "2026-11-01", "2026-11-30"
        )
        assertNull(noIncomeSummary.savingsRatePercent)
        assertTrue(noIncomeSummary.isCashDeficit)
    }

    @Test
    fun phase1EmiSplitUsesLoanFormulaExcludesPrincipalAndInvestmentsFromSpending() {
        val loan = LoanEntity(
            id = 5L,
            name = "Home Loan",
            originalAmount = 4_000_000.0,
            outstanding = 3_454_300.0,
            emi = 29_285.0,
            interestRate = 8.4,
            dueDay = 10
        )
        val txs = listOf(
            TransactionEntity(1L, 40_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
            // EMI with historical balance-before-payment tag -> splits using historical balance, marked estimated
            TransactionEntity(2L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:5,bal_before:3454300.0,rate:8.4", "2026-12-10", "a:1"),
            // PPF logged under Bills -> classified as Savings & Investments, NOT spending
            TransactionEntity(3L, 500.0, "Bills", false, "PPF", "", "2026-12-05", "a:1"),
            TransactionEntity(4L, 1_500.0, "Food", false, "Groceries", "", "2026-12-07", "a:1")
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = listOf(AccountEntity(1L, "Bank", 25_000.0)),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            loans = listOf(loan)
        )
        // Interest = round2(3,454,300 * 8.4 / 1200) = 24,180.10; Principal = 29,285 - 24,180.10 = 5,104.90
        assertEquals(24_180.10, summary.loanInterestPaid, 0.01)
        assertEquals(5_104.90, summary.loanPrincipalPaid, 0.01)
        assertEquals(29_285.0, summary.totalLoanRepayments, 0.01)
        assertEquals(500.0, summary.investmentContributions, 0.01)
        // Real expenses = 1,500 (Food) + 24,180.10 (Interest) = 25,680.10 (NOT 31,285!)
        assertEquals(25_680.10, summary.totalRealExpenses, 0.01)
        // Spending category filter excludes EMI and PPF
        val spendingCats = txs.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
        assertEquals(1, spendingCats.size)
        assertEquals("Food", spendingCats.single().category)
        // Legacy EMI with NO stored split and NO historical balance must NOT fabricate interest from today's balance
        val legacyUnsplit = TransactionEntity(9L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:5", "2025-01-10", "a:1")
        val legacySplit = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(legacyUnsplit, listOf(loan))
        assertTrue(legacySplit.isEstimated)
        assertEquals(0.0, legacySplit.interest, 0.001)
        assertEquals(29_285.0, legacySplit.principal, 0.001)
    }

    @Test
    fun phase1DuplicateEmiGuardAndDetectorCatchDoublePostedEmis() {
        val loan = LoanEntity(1L, "Home Loan", 4_000_000.0, 3_500_000.0, 29_285.0, 8.5, 10)
        val emi1 = TransactionEntity(100L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:1", "2026-12-10", "a:1")
        val emi2 = TransactionEntity(101L, 29_285.0, "Bills", false, "Home Loan EMI", "recurring", "2026-12-10", "")

        assertTrue(FinancialAnalyticsEngine.hasDuplicateLoanEmi(listOf(emi1), loan, "2026-12-10", 29_285.0))
        assertFalse(FinancialAnalyticsEngine.hasDuplicateLoanEmi(listOf(emi1), loan, "2026-12-11", 29_285.0))

        val dupGroups = FinancialAnalyticsEngine.findDuplicateEmiGroups(listOf(emi1, emi2), listOf(loan))
        assertEquals(1, dupGroups.size)
        assertEquals(2, dupGroups.first().transactions.size)
    }

    @Test
    fun phase1UnifiedNetWorthDeduplicatesLinkedVaultRecordsAndMatchesEveryScreen() {
        val accs = listOf(AccountEntity(1L, "HDFC", 50_000.0))
        val goals = listOf(SavingsGoalEntity(1L, "Emergency", 100_000.0, 20_000.0))
        val ious = listOf(
            IouEntity(1L, "Ravi", 5_000.0, isLent = true, date = "2026-12-01", isSettled = false),
            IouEntity(2L, "Amit", 2_000.0, isLent = false, date = "2026-12-01", isSettled = false)
        )
        val loans = listOf(LoanEntity(1L, "Home Loan", 4_000_000.0, 3_500_000.0, 29_285.0, 8.5, 10))
        val cards = listOf(CreditCardEntity(1L, "Visa", "1234", 100_000.0, 15_000.0, 20))
        // Vault has one linked bank (must NOT double-count) + one unlinked FD (100k) + one linked loan (must NOT double-count)
        val vBanks = listOf(
            VaultBankAccount(id = 1L, memberId = 1L, bankName = "HDFC", linkedExpenseAccountId = 1L, approxBalance = 50_000.0),
            VaultBankAccount(id = 2L, memberId = 1L, bankName = "SBI FD", linkedExpenseAccountId = null, approxBalance = 100_000.0)
        )
        val vInvestments = listOf(VaultInvestment(id = 1L, memberId = 1L, category = "PPF", institutionName = "SBI", approxValue = 25_000.0))
        val vAssets = listOf(VaultAsset(id = 1L, memberId = 1L, assetType = "Gold", description = "Coins", approxValue = 50_000.0))
        val vLiab = listOf(
            VaultLiability(id = 1L, memberId = 1L, linkedExpenseLoanId = 1L, liabilityType = "Home Loan", lender = "SBI", outstandingPrincipal = 3_500_000.0),
            VaultLiability(id = 2L, memberId = 1L, linkedExpenseLoanId = null, liabilityType = "Family Loan", lender = "Uncle", outstandingPrincipal = 10_000.0)
        )

        val nw = FinancialAnalyticsEngine.computeNetWorth(
            accounts = accs, goals = goals, ious = ious, loans = loans, cards = cards,
            vaultBanks = vBanks, vaultInvestments = vInvestments, vaultAssets = vAssets, vaultLiabilities = vLiab
        )
        // Total assets = 50k + 20k + 5k + (100k + 25k + 50k) = 250,000
        assertEquals(250_000.0, nw.totalAssets, 0.01)
        // Total liabilities = 3,500k + 15k + 2k + 10k = 3,527,000
        assertEquals(3_527_000.0, nw.totalLiabilities, 0.01)
        assertEquals(-3_277_000.0, nw.netWorth, 0.01)
    }

    @Test
    fun phase1NetWorthTrendDoesNotInventFlatHistoryAndUsesSnapshots() {
        // Only Dec 2026 exists -> must NOT invent 6 months of flat history
        val txs = listOf(TransactionEntity(1L, 1_000.0, "Food", false, "Lunch", "", "2026-12-05", "a:1"))
        val singleMonthTrend = FinancialAnalyticsEngine.buildNetWorthTrend(
            currentNetWorth = -100_000.0,
            snapshots = emptyList(),
            transactions = txs,
            viewYear = 2026,
            viewMonth = 11 // Dec
        )
        assertFalse(singleMonthTrend.hasEnoughHistory)
        assertEquals(1, singleMonthTrend.points.size)
        assertTrue(singleMonthTrend.historyStartLabel.startsWith("History starts"))

        // With 2 months of saved snapshots -> shows 2 real points matching saved values
        val snaps = listOf(
            NetWorthSnapshotEntity(1L, "2026-11-30", 50_000.0, 0.0, 100_000.0, -50_000.0),
            NetWorthSnapshotEntity(2L, "2026-12-10", 60_000.0, 0.0, 100_000.0, -40_000.0)
        )
        val snapTrend = FinancialAnalyticsEngine.buildNetWorthTrend(
            currentNetWorth = -40_000.0,
            snapshots = snaps,
            transactions = txs,
            viewYear = 2026,
            viewMonth = 11
        )
        assertTrue(snapTrend.hasEnoughHistory)
        assertEquals(2, snapTrend.points.size)
        assertEquals(-50_000.0, snapTrend.points[0].second, 0.01)
        assertEquals(-40_000.0, snapTrend.points[1].second, 0.01)
    }

    @Test
    fun phase1InsightsReportOverspendingAndOutliersInsteadOfSteadyMessage() {
        val txs = listOf(
            TransactionEntity(1L, 10_000.0, "Income", true, "Freelance", "", "2026-12-01", "a:1"),
            TransactionEntity(2L, 50_000.0, "Shopping", false, "Laptop Repair", "", "2026-12-04", "a:1"),
            TransactionEntity(3L, 6_000.0, "Food", false, "Groceries", "", "2026-12-06", "a:1"),
            TransactionEntity(4L, 4_000.0, "Transport", false, "Fuel", "", "2026-12-08", "a:1")
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(
            txs, emptyList(), listOf(AccountEntity(1L, "Bank", 5_000.0)), "2026-12-01", "2026-12-31"
        )
        val insights = FinancialAnalyticsEngine.generatePeriodInsights(
            summary = summary,
            periodTransactions = txs,
            previousTransactions = emptyList(),
            monthlyBudget = 20_000.0,
            currency = "₹"
        )
        assertTrue(insights.any { it.isWarning && it.message.contains("6.0×") })
        assertTrue(insights.any { it.isWarning && it.message.contains("Unusual single expense") })
        assertTrue(insights.any { it.message.contains("Shopping") })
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

    @Test
    fun phase3MoneyExact2AlwaysIncludesTwoDecimalPlaces() {
        assertEquals("₹448.60", MoneyUtils.formatMoneyExact2(448.6, "₹"))
        assertEquals("₹500.00", MoneyUtils.formatMoneyExact2(500.0, "₹"))
        assertEquals("₹29,285.00", MoneyUtils.formatMoneyExact2(29_285.0, "₹"))
        assertEquals("-₹1,250.50", MoneyUtils.formatMoneyExact2(-1_250.5, "₹"))
    }

    @Test
    fun phase3ReportsBarFallbackTriggersAbove90PercentAndTop5LargestTransactions() {
        assertTrue(FinancialAnalyticsEngine.shouldUseBarFallback(listOf(100.0)))
        assertTrue(FinancialAnalyticsEngine.shouldUseBarFallback(listOf(60.0, 40.0)))
        assertTrue(FinancialAnalyticsEngine.shouldUseBarFallback(listOf(92.0, 5.0, 3.0)))
        assertFalse(FinancialAnalyticsEngine.shouldUseBarFallback(listOf(50.0, 30.0, 20.0)))
        assertFalse(FinancialAnalyticsEngine.shouldUseBarFallback(emptyList()))

        val txs = listOf(
            TransactionEntity(1L, 80_000.0, "Salary", true, "Monthly Salary", "", "2026-12-01", "a:1", txKind = "INCOME"),
            TransactionEntity(2L, 25_000.0, "Transfer", false, "Self Transfer", "transfer", "2026-12-02", "a:1", txKind = "INTERNAL_TRANSFER"),
            TransactionEntity(3L, 12_000.0, "Rent", false, "House Rent", "", "2026-12-03", "a:1"),
            TransactionEntity(4L, 29_285.0, "Bills", false, "Home Loan EMI", "emi", "2026-12-10", "a:1", txKind = "LOAN_EMI_REPAYMENT"),
            TransactionEntity(5L, 4_500.0, "Food", false, "Groceries", "", "2026-12-05", "a:1"),
            TransactionEntity(6L, 1_800.0, "Transport", false, "Fuel", "", "2026-12-06", "a:1"),
            TransactionEntity(7L, 3_200.0, "Shopping", false, "Clothes", "", "2026-12-07", "a:1"),
            TransactionEntity(8L, 650.0, "Food", false, "Coffee", "", "2026-12-08", "a:1")
        )
        val top5 = FinancialAnalyticsEngine.topLargestTransactions(txs, limit = 5)
        assertEquals(5, top5.size)
        assertEquals(listOf(29_285.0, 12_000.0, 4_500.0, 3_200.0, 1_800.0), top5.map { it.amount })
    }

    @Test
    fun phase3CommitmentsIncludeInsuranceSortUnpaidFirstWithExplicitDates() {
        val state = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11, // December 2026
            recurring = listOf(
                RecurringEntity(1L, "Internet Bill", 999.0, "Bills", 5, lastPostedYearMonth = 2026 * 12 + 11),
                RecurringEntity(2L, "House Rent", 15_000.0, "Rent", 20)
            ),
            loans = listOf(
                LoanEntity(1L, "Home Loan", 4_000_000.0, 3_500_000.0, 29_285.0, 8.5, 10)
            ),
            insurances = listOf(
                InsuranceEntity(1L, "Family Health Plan", "Health", premiumAmount = 18_500.0, frequency = "Yearly", nextDueDate = "2026-12-15")
            ),
            transactions = listOf(
                TransactionEntity(10L, 999.0, "Bills", false, "Internet Bill", "recurring", "2026-12-05", "a:1")
            )
        )
        val summary = state.recurringMonthSummary(2026, 11)
        assertEquals(4, summary.items.size)
        // Unpaid items must come BEFORE the paid Internet Bill, sorted by earliest due date
        val firstThree = summary.items.take(3)
        assertTrue(firstThree.all { !it.isPostedForMonth })
        assertEquals(listOf("2026-12-10", "2026-12-15", "2026-12-20"), firstThree.map { it.dueDateYmd })
        assertTrue(firstThree.any { it.source == RecurringItemSource.INSURANCE && it.dueLabel.contains("15 Dec") })
        // Paid item comes last
        assertTrue(summary.items.last().isPostedForMonth)
        assertEquals("Internet Bill", summary.items.last().name)
        assertEquals(18_500.0, summary.insuranceDueTotal, 0.01)
    }

    @Test
    fun phase3AppUpdateRepoOwnerRestrictionAndSha256Verification() {
        val allowedOwner = AppUpdateManager.allowedRepoOwner("myuser/expense-manager", defaultRepo = "")
        assertEquals("myuser", allowedOwner)

        val ok = AppUpdateManager.validateAllowedRepo("myuser/expense-manager-beta", allowedOwner)
        assertTrue(ok.isSuccess)
        assertEquals("myuser/expense-manager-beta", ok.getOrNull())

        val blocked = AppUpdateManager.validateAllowedRepo("attacker/evil-fork", allowedOwner)
        assertTrue(blocked.isFailure)

        val tempFile = File.createTempFile("apk-verify-test", ".bin")
        try {
            tempFile.writeText("verified-apk-payload-bytes")
            val digest = AppUpdateManager.computeFileSha256(tempFile)
            assertEquals(64, digest.length)
            assertTrue(AppUpdateManager.verifyFileSha256(tempFile, digest))
            assertFalse(AppUpdateManager.verifyFileSha256(tempFile, "0".repeat(64)))
            assertEquals(digest, AppUpdateManager.extractSha256FromText("Release checksum SHA-256: $digest"))
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun phase3VaultPdfPasswordIsMandatoryWithNoEmptyBypass() {
        val emptyCheck = PdfPasswordEncryptor.validatePassword("", "")
        assertFalse(emptyCheck.isValid)
        val blankCheck = PdfPasswordEncryptor.validatePassword("     ", "     ")
        assertFalse(blankCheck.isValid)
        var threwOnEmpty = false
        try {
            PdfPasswordEncryptor.encryptPdf(ByteArray(0), "")
        } catch (_: IllegalArgumentException) {
            threwOnEmpty = true
        }
        assertTrue(threwOnEmpty)
    }

    @Test
    fun phase5TopSpendingCategoryShareNeverExceeds100PercentAndMatchesSummary() {
        val loans = listOf(LoanEntity(1L, "Home Loan", 4_000_000.0, 3_500_000.0, 29_285.0, 8.5, 10))
        val emi = TransactionEntity(1L, 29_285.0, "Bills", false, "EMI – Home Loan", "emi,loan:1", "2026-12-10", "a:1", principalPart = 4_493.33, interestPart = 24_791.67)
        val ppf = TransactionEntity(2L, 500.0, "Bills", false, "PPF deposit", "", "2026-12-11", "a:1")
        val electricity = TransactionEntity(3L, 1_800.0, "Bills", false, "Electricity bill", "", "2026-12-12", "a:1")
        val groceries = TransactionEntity(4L, 600.0, "Food", false, "Groceries", "", "2026-12-13", "a:1")
        val salary = TransactionEntity(5L, 50_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1")
        // Include an intentional duplicate ID to ensure deduplication matches summarizePeriod
        val txs = listOf(emi, ppf, electricity, electricity, groceries, salary)

        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = listOf(AccountEntity(1L, "Bank", 50_000.0)),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            loans = loans
        )
        val top = FinancialAnalyticsEngine.computeTopSpendingCategory(
            transactions = txs,
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            summary = summary
        )
        assertNotNull(top)
        assertEquals("Bills", top!!.category)
        assertEquals(1_800.0, top.amount, 0.01)
        assertTrue("Top share must be in 0..100, got ${top.sharePct}", top.sharePct in 0.0..100.0)
        // Denominator is max(totalSpendingCategories = 2400, totalRealExpenses = 27191.67) = 27191.67 -> ~6.62%
        val expectedPct = MoneyUtils.round2((1_800.0 / summary.totalRealExpenses) * 100.0)
        assertEquals(expectedPct, top.sharePct, 0.01)
    }

    @Test
    fun phase5ShortDateFormatsAndPeriodSummaryAlignment() {
        assertEquals("Sun, 13 Dec", MoneyUtils.formatShortDate("2026-12-13"))
        assertEquals("3 Jan", MoneyUtils.formatDueShortDate("2026-01-03"))

        val state = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(AccountEntity(1L, "Bank", 20_000.0)),
            transactions = listOf(
                TransactionEntity(1L, 40_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
                TransactionEntity(2L, 10_000.0, "Rent", false, "House Rent", "", "2026-12-05", "a:1"),
                TransactionEntity(3L, 2_000.0, "Food", false, "Groceries", "", "2026-12-06", "a:1")
            )
        )
        val summary = state.periodSummary()
        assertEquals(12_000.0, summary.totalRealExpenses, 0.01)
        assertEquals(70.0, summary.savingsRatePercent!!, 0.01)
        val top = FinancialAnalyticsEngine.computeTopSpendingCategory(
            transactions = state.transactions,
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            summary = summary
        )
        assertEquals("Rent", top!!.category)
        assertEquals(83.33, top.sharePct, 0.01)
    }

    @Test
    fun phase5LightAndDarkThemeContrastMeetsWcagAA() {
        fun channelLum(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        fun relativeLuminance(color: Color): Double =
            0.2126 * channelLum(color.red) + 0.7152 * channelLum(color.green) + 0.0722 * channelLum(color.blue)
        fun contrastRatio(fg: Color, bg: Color): Double {
            val l1 = relativeLuminance(fg)
            val l2 = relativeLuminance(bg)
            return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
        }

        // Verify all palettes in dark mode meet >= 4.5:1 for muted text on darkCard & darkBg
        for (p in AppPalettes) {
            val mutedOnCard = contrastRatio(p.darkMuted, p.darkCard)
            assertTrue("${p.key} darkMuted on darkCard ($mutedOnCard) < 4.5", mutedOnCard >= 4.5)
            val accentOnCard = contrastRatio(p.darkAccent, p.darkCard)
            assertTrue("${p.key} darkAccent on darkCard ($accentOnCard) < 4.5", accentOnCard >= 4.5)
        }

        // Verify all non-OLED palettes in light mode meet >= 4.5:1 on lightCard AND lightBg
        for (p in AppPalettes.filter { !it.forceDark }) {
            val mutedOnCard = contrastRatio(p.lightMuted, p.lightCard)
            val mutedOnBg = contrastRatio(p.lightMuted, p.lightBg)
            val accentOnCard = contrastRatio(p.lightAccent, p.lightCard)
            val accentOnBg = contrastRatio(p.lightAccent, p.lightBg)
            assertTrue("${p.key} lightMuted on lightCard ($mutedOnCard) < 4.5", mutedOnCard >= 4.5)
            assertTrue("${p.key} lightMuted on lightBg ($mutedOnBg) < 4.5", mutedOnBg >= 4.5)
            assertTrue("${p.key} lightAccent on lightCard ($accentOnCard) < 4.5", accentOnCard >= 4.5)
            assertTrue("${p.key} lightAccent on lightBg ($accentOnBg) < 4.5", accentOnBg >= 4.5)
        }

        // Verify light & dark semantic tokens (income, warning, gold, transfer, danger)
        val lightWhite = Color.White
        val espressoLightBg = AppPalettes.first { it.key == "espresso" }.lightBg
        val espressoDarkCard = AppPalettes.first { it.key == "espresso" }.darkCard
        assertTrue(contrastRatio(IncomeGreenDeep, lightWhite) >= 4.5)
        assertTrue(contrastRatio(IncomeGreenDeep, espressoLightBg) >= 4.5)
        assertTrue(contrastRatio(WarningAmberLight, lightWhite) >= 4.5)
        assertTrue(contrastRatio(WarningAmberLight, espressoLightBg) >= 4.5)
        assertTrue(contrastRatio(KeptGoldLight, lightWhite) >= 4.5)
        assertTrue(contrastRatio(TransferBlueLight, lightWhite) >= 4.5)
        assertTrue(contrastRatio(DangerRedLight, lightWhite) >= 4.5)
        assertTrue(contrastRatio(DangerRedLight, espressoLightBg) >= 4.5)

        assertTrue(contrastRatio(IncomeGreen, espressoDarkCard) >= 4.5)
        assertTrue(contrastRatio(WarningAmberDark, espressoDarkCard) >= 4.5)
        assertTrue(contrastRatio(KeptGoldDark, espressoDarkCard) >= 4.5)
        assertTrue(contrastRatio(TransferBlueDark, espressoDarkCard) >= 4.5)
        assertTrue(contrastRatio(DangerRedDark, espressoDarkCard) >= 4.5)

        // Verify Material You label and distinct Rose Terracotta vs Copper & Espresso
        assertEquals("Material You (Android 12+)", AppPalettes.first { it.key == "material_you" }.displayName)
        val espresso = AppPalettes.first { it.key == "espresso" }
        val terra = AppPalettes.first { it.key == "terra" }
        assertTrue(espresso.lightAccent != terra.lightAccent)
        assertTrue(terra.displayName == "Rose Terracotta")
    }
}
