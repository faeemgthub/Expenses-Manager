package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.CategoryEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.IdGenerator
import com.example.domain.MoneyUtils
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.widget.computeWidgetFinancialSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end Phase 5, 6 & 7 verification suite exercising real Room + ExpenseRepository
 * transactions, balance reversibility, credit-card non-double-counting, refunds,
 * loan EMIs (regular, partial, extra principal, closure, mid-loan rate changes),
 * internal transfers, and cross-surface report consistency (Home/Reports/Alerts/Widget/Excel).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinancialAndDbConsistencyTest {

    private lateinit var context: Context
    private lateinit var db: ExpenseDatabase
    private lateinit var prefs: PreferencesRepository
    private lateinit var repo: ExpenseRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesRepository(context)
        repo = ExpenseRepository(db.expenseDao(), prefs, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun creditCardPurchasePartialAndFullSettlementAndRefundAreConsistentAcrossAllReports() = runTest {
        repo.saveAccount(AccountEntity(1L, "HDFC Bank", 10_000.0))
        repo.saveAccount(AccountEntity(2L, "Cash", 1_000.0))
        repo.saveCard(CreditCardEntity(1L, "HDFC Visa", "4242", 100_000.0, 0.0, 20))

        // 1. Credit-card grocery purchase: ₹1,000
        val cardGrocery = TransactionEntity(
            id = IdGenerator.nextId(),
            amount = 1_000.0,
            category = "Food",
            isIncome = false,
            note = "Grocery Store",
            tags = "",
            date = "2026-12-05",
            paymentMode = "c:1"
        )
        repo.saveTransaction(cardGrocery, existing = null)
        assertEquals(1_000.0, db.expenseDao().getCardById(1L)!!.outstanding, 0.001)
        assertEquals(10_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

        // 2. Partial credit-card payment: ₹400 from bank
        repo.payCardBill(
            card = db.expenseDao().getCardById(1L)!!,
            amount = 400.0,
            logInLedger = true,
            paidFromAccountKey = "a:1",
            dateYmd = "2026-12-08"
        )
        assertEquals(600.0, db.expenseDao().getCardById(1L)!!.outstanding, 0.001)
        assertEquals(9_600.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

        val partialTxs = db.expenseDao().getAllTransactions()
        val partialSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = partialTxs,
            transfers = emptyList(),
            accounts = db.expenseDao().getAllAccounts(),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals(1_000.0, partialSummary.consumptionExpenses, 0.001)
        assertEquals(400.0, partialSummary.creditCardPayments, 0.001)
        assertEquals(400.0, partialSummary.totalCashOutflow, 0.001)
        assertEquals(1_000.0, partialSummary.totalRealExpenses, 0.001)

        // 3. Remaining credit-card settlement: ₹600 from bank
        repo.payCardBill(
            card = db.expenseDao().getCardById(1L)!!,
            amount = 600.0,
            logInLedger = true,
            paidFromAccountKey = "a:1",
            dateYmd = "2026-12-10"
        )
        assertEquals(0.0, db.expenseDao().getCardById(1L)!!.outstanding, 0.001)
        assertEquals(9_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

        val settledTxs = db.expenseDao().getAllTransactions()
        val accounts = db.expenseDao().getAllAccounts()
        val cards = db.expenseDao().getAllCards()
        val settledSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = settledTxs,
            transfers = emptyList(),
            accounts = accounts,
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals(1_000.0, settledSummary.consumptionExpenses, 0.001)
        assertEquals(1_000.0, settledSummary.totalRealExpenses, 0.001)
        assertEquals(1_000.0, settledSummary.totalCashOutflow, 0.001)
        assertEquals(1_000.0, settledSummary.creditCardPayments, 0.001)

        // Widget, Excel XML, and Home alerts must all report exact ₹1,000.0 (never ₹2,000.0)
        val widgetSnap = computeWidgetFinancialSnapshot(
            accounts = accounts,
            transactions = settledTxs,
            cards = cards,
            loans = emptyList(),
            recurring = emptyList(),
            prefs = AppPreferences(monthlyBudget = 5_000.0),
            todayYmd = "2026-12-10",
            yearMonth = 2026 to 11
        )
        assertEquals(1_000.0, widgetSnap.monthExpense, 0.001)
        assertEquals(0.0, widgetSnap.todaySpent, 0.001)

        val excel = MoneyUtils.exportToExcelXml(settledTxs, accounts, cards, emptyList(), "₹")
        assertTrue(excel.contains("<Data ss:Type=\"Number\">1000.0</Data>"))
        assertFalse(excel.contains("<Data ss:Type=\"Number\">2000.0</Data>"))

        // 4. Refund of ₹250 on the credit card -> reduces net consumption to ₹750 and card balance to -₹250 credit
        val refundTx = TransactionEntity(
            id = IdGenerator.nextId(),
            amount = 250.0,
            category = "Food",
            isIncome = true,
            note = "Grocery partial refund",
            tags = "refund",
            date = "2026-12-12",
            paymentMode = "c:1"
        )
        repo.saveTransaction(refundTx, existing = null)
        assertEquals(-250.0, db.expenseDao().getCardById(1L)!!.outstanding, 0.001)
        val postRefundSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = db.expenseDao().getAllTransactions(),
            transfers = emptyList(),
            accounts = db.expenseDao().getAllAccounts(),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals(750.0, postRefundSummary.consumptionExpenses, 0.001)
        assertEquals(750.0, postRefundSummary.totalRealExpenses, 0.001)
    }

    @Test
    fun repositoryTransactionLifecycleEditAccountCategoryAmountTypeReversesExactlyOnce() = runTest {
        repo.saveAccount(AccountEntity(1L, "Bank A", 50_000.0))
        repo.saveAccount(AccountEntity(2L, "Cash B", 5_000.0))
        repo.saveCategory(null, CategoryEntity("Food", "🍽️", "#F59E0B", budgetLimit = 3_000.0, sortOrder = 0))
        repo.saveCategory(null, CategoryEntity("Shopping", "🛍️", "#EC4899", budgetLimit = 5_000.0, sortOrder = 1))

        val original = TransactionEntity(
            id = IdGenerator.nextId(),
            amount = 1_200.0,
            category = "Food",
            isIncome = false,
            note = "Supermarket",
            tags = "",
            date = "2026-12-02",
            paymentMode = "a:1"
        )
        // Create
        repo.saveTransaction(original, existing = null)
        assertEquals(48_800.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

        // Edit amount (1200 -> 2000)
        val editedAmount = original.copy(amount = 2_000.0)
        repo.saveTransaction(editedAmount, existing = original)
        assertEquals(48_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

        // Edit account (a:1 -> a:2) & category (Food -> Shopping)
        val editedAccount = editedAmount.copy(paymentMode = "a:2", category = "Shopping")
        repo.saveTransaction(editedAccount, existing = editedAmount)
        assertEquals(50_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
        assertEquals(3_000.0, db.expenseDao().getAccountById(2L)!!.balance, 0.001)

        // Edit transaction type (expense 2000 on Cash B -> income 2000 on Bank A)
        val editedToIncome = editedAccount.copy(isIncome = true, category = "Income", paymentMode = "a:1")
        repo.saveTransaction(editedToIncome, existing = editedAccount)
        assertEquals(52_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
        assertEquals(5_000.0, db.expenseDao().getAccountById(2L)!!.balance, 0.001)

        // Delete -> returns both accounts to exact opening balances
        val storedIncome = db.expenseDao().getAllTransactions().single { it.id == original.id }
        repo.deleteTransaction(storedIncome)
        assertEquals(50_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
        assertEquals(5_000.0, db.expenseDao().getAccountById(2L)!!.balance, 0.001)
        assertTrue(db.expenseDao().getAllTransactions().isEmpty())

        // Internal transfer lifecycle preserves combined cash & bank total and zero expense impact
        repo.recordTransfer("a:1", "a:2", 4_000.0, "2026-12-03")
        assertEquals(46_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
        assertEquals(9_000.0, db.expenseDao().getAccountById(2L)!!.balance, 0.001)
        val transfer = db.expenseDao().getAllTransfers().single()
        repo.editTransfer(transfer, "a:1", "a:2", 2_500.0, "2026-12-04")
        assertEquals(47_500.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
        assertEquals(7_500.0, db.expenseDao().getAccountById(2L)!!.balance, 0.001)
        val transferSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = emptyList(),
            transfers = db.expenseDao().getAllTransfers(),
            accounts = db.expenseDao().getAllAccounts(),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31"
        )
        assertEquals(0.0, transferSummary.totalIncome, 0.001)
        assertEquals(0.0, transferSummary.totalRealExpenses, 0.001)
        assertEquals(2_500.0, transferSummary.internalTransfers, 0.001)
        repo.deleteTransfer(db.expenseDao().getAllTransfers().single())
        assertEquals(50_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
        assertEquals(5_000.0, db.expenseDao().getAccountById(2L)!!.balance, 0.001)
    }

    @Test
    fun loanRateChangeMidLoanPrepaymentAndClosurePreserveHistoricalEmiReports() = runTest {
        repo.saveAccount(AccountEntity(1L, "Salary Bank", 500_000.0))
        val loan = LoanEntity(
            id = 50L,
            name = "Home Loan",
            originalAmount = 200_000.0,
            outstanding = 120_000.0,
            emi = 10_000.0,
            interestRate = 12.0,
            dueDay = 10
        )
        repo.saveLoan(loan)

        // Month 1 (Jan): regular EMI at 12% p.a. -> interest = 120,000 * 12 / 1200 = 1,200; principal = 8,800; outstanding = 111,200
        assertTrue(repo.payLoanEmi(loan, 10_000.0, 0.0, "2026-01-10", paidFromAccountKey = "a:1"))
        assertEquals(111_200.0, db.expenseDao().getLoanById(50L)!!.outstanding, 0.01)

        // Month 2 (Feb): MISSED EMI (no payment posted in Feb -> 0 loan outflow / 0 interest paid in Feb)
        val febSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = db.expenseDao().getAllTransactions(),
            transfers = emptyList(),
            accounts = db.expenseDao().getAllAccounts(),
            startYmd = "2026-02-01",
            endYmd = "2026-02-28",
            loans = db.expenseDao().getAllLoans()
        )
        assertEquals(0, febSummary.loanEmiCount)
        assertEquals(0.0, febSummary.totalLoanRepayments, 0.001)

        // Interest rate changes mid-loan from 12.0% to 9.0%
        val updatedRateLoan = db.expenseDao().getLoanById(50L)!!.copy(interestRate = 9.0)
        repo.saveLoan(updatedRateLoan)

        // Month 3 (Mar): regular EMI + extra principal prepayment of ₹20,000 at new 9.0% rate
        // Interest = round2(111,200 * 9 / 1200) = 834.0; EMI Principal = 9,166.0; Extra = 20,000 -> outstanding = 82,034.0
        assertTrue(repo.payLoanEmi(updatedRateLoan, 10_000.0, 20_000.0, "2026-03-10", paidFromAccountKey = "a:1"))
        assertEquals(82_034.0, db.expenseDao().getLoanById(50L)!!.outstanding, 0.01)

        // Historical Jan EMI report MUST preserve original 1,200 interest & 8,800 principal despite rate change to 9% & lower balance
        val janSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = db.expenseDao().getAllTransactions(),
            transfers = emptyList(),
            accounts = db.expenseDao().getAllAccounts(),
            startYmd = "2026-01-01",
            endYmd = "2026-01-31",
            loans = db.expenseDao().getAllLoans()
        )
        assertEquals(1_200.0, janSummary.loanInterestPaid, 0.01)
        assertEquals(8_800.0, janSummary.loanPrincipalPaid, 0.01)
        assertFalse(janSummary.hasEstimatedLoanSplits)

        // Month 4 (Apr): partial interest-only payment (e.g. moratorium/partial ₹800 with statement interest ₹800, principal ₹0)
        val aprLoan = db.expenseDao().getLoanById(50L)!!
        assertTrue(
            repo.payLoanEmi(
                loan = aprLoan,
                emiAmount = 800.0,
                extraPrepayment = 0.0,
                date = "2026-04-10",
                paidFromAccountKey = "a:1",
                manualInterestAmount = 800.0
            )
        )
        assertEquals(82_034.0, db.expenseDao().getLoanById(50L)!!.outstanding, 0.01)

        // Month 5 (May): final prepayment closure paying exact remaining principal + 0 statement interest -> loan closes at 0.0
        val beforeCloseLoan = db.expenseDao().getLoanById(50L)!!
        assertTrue(
            repo.payLoanEmi(
                loan = beforeCloseLoan,
                emiAmount = beforeCloseLoan.outstanding,
                extraPrepayment = 0.0,
                date = "2026-05-10",
                paidFromAccountKey = "a:1",
                manualInterestAmount = 0.0
            )
        )
        assertEquals(0.0, db.expenseDao().getLoanById(50L)!!.outstanding, 0.01)

        // Delete closure tx -> restores exact ₹82,034.0 balance
        val closureTx = db.expenseDao().getAllTransactions().first { it.date == "2026-05-10" }
        repo.deleteTransaction(closureTx)
        assertEquals(82_034.0, db.expenseDao().getLoanById(50L)!!.outstanding, 0.01)
    }

    @Test
    fun alertsInvestmentsTransfersAndDuplicateIdsStayConsistentAndCollisionFree() = runTest {
        // Rapid ID generation has zero collisions
        val ids = (1..100).map { IdGenerator.nextId() }.toSet()
        assertEquals(100, ids.size)

        val (cy, cm) = MoneyUtils.currentYearMonth()
        val ym = MoneyUtils.yearMonthKey(cy, cm)

        // Deposit 50,000 PPF + 10,000 transfer + 2,500 Food; duplicate Food entry by same ID should only count once
        val food = TransactionEntity(701L, 2_500.0, "Food", false, "Groceries", "", "$ym-05", "a:1")
        val ppf = TransactionEntity(702L, 50_000.0, "Bills", false, "PPF Deposit", "", "$ym-06", "a:1")
        val xfer = TransactionEntity(703L, 25_000.0, "Transfer", false, "Self transfer", "transfer", "$ym-07", "a:1")

        val state = ExpenseUiState(
            viewYear = cy,
            viewMonth = cm,
            accounts = listOf(AccountEntity(1L, "Bank", 20_000.0)),
            categories = listOf(
                CategoryEntity("Food", "🍽️", "#F59E0B", budgetLimit = 3_000.0, sortOrder = 0),
                CategoryEntity("Bills", "📄", "#64748B", budgetLimit = 5_000.0, sortOrder = 1)
            ),
            transactions = listOf(food, food, ppf, xfer),
            prefs = AppPreferences(monthlyBudget = 5_000.0)
        )
        // Alerts must NOT treat PPF (50,000) or internal transfer (25,000) or duplicate Food ID as budget breach
        val alerts = state.alerts()
        assertFalse("Monthly budget alert should not fire on PPF/Transfer when real expenses are 2,500", alerts.any { it.message.contains("Monthly budget") })
        assertFalse("Bills alert should not fire on PPF investment", alerts.any { it.message.contains("Bills") })
        assertTrue("Food should warn at 83% (2500 / 3000)", alerts.any { it.message.contains("Food") && it.message.contains("83%") })

        // Room account reconciliation persists audit record and updates lastReconciledAt
        repo.saveAccount(AccountEntity(1L, "Bank", 20_000.0))
        repo.reconcileAccountsBatch(listOf(Triple(db.expenseDao().getAccountById(1L)!!, 20_500.0, "Interest credited")))
        val recAcc = db.expenseDao().getAccountById(1L)!!
        assertEquals(20_500.0, recAcc.balance, 0.001)
        assertTrue(recAcc.lastReconciledAt > 0L)
        val reconLog = db.expenseDao().getAllReconciliations().single()
        assertEquals(500.0, reconLog.difference, 0.001)
        assertEquals("Interest credited", reconLog.note)
    }

    @Test
    fun parseDecimalInputAndPhase9AnalyticsStayStrictlyLedgerDerived() {
        // Decimal parser handles Indian grouping commas, currency symbols, underscores, and invalid strings
        assertEquals(100_000.50, MoneyUtils.parseDecimalInput("1,00,000.50")!!, 0.001)
        assertEquals(25_000.0, MoneyUtils.parseDecimalInput("₹ 25,000")!!, 0.001)
        assertEquals(42_500.75, MoneyUtils.parseDecimalInput(" 42_500.75 ")!!, 0.001)
        assertEquals(-1_200.25, MoneyUtils.parseDecimalInput("-1,200.25")!!, 0.001)
        assertEquals(null, MoneyUtils.parseDecimalInput(""))
        assertEquals(null, MoneyUtils.parseDecimalInput("abc"))

        // Empty ledger cash-flow forecast must NOT fabricate historical income or variable spend
        val emptyForecast = FinancialAnalyticsEngine.computeCashFlowForecast(
            accounts = listOf(AccountEntity(1L, "Bank", 10_000.0)),
            recurring = emptyList(),
            loans = emptyList(),
            cards = emptyList(),
            insurances = emptyList(),
            transactions = emptyList(),
            baseYear = 2026,
            baseMonth = 11,
            horizonMonths = 3
        )
        assertEquals(0, emptyForecast.historicalMonthsUsed)
        assertEquals(0.0, emptyForecast.averageMonthlyIncome, 0.001)
        assertEquals(0.0, emptyForecast.averageMonthlyVariableSpend, 0.001)
        assertEquals(3, emptyForecast.months.size)
        assertTrue(emptyForecast.months.all { it.isEstimate && it.projectedClosingLiquidBalance == 10_000.0 })

        // Populated ledger forecast, subscription analysis, and health dashboard match recorded facts
        val txs = listOf(
            TransactionEntity(1L, 100_000.0, "Income", true, "Salary", "", "2026-10-01", "a:1"),
            TransactionEntity(2L, 30_000.0, "Food", false, "Living", "", "2026-10-10", "a:1"),
            TransactionEntity(3L, 100_000.0, "Income", true, "Salary", "", "2026-11-01", "a:1"),
            TransactionEntity(4L, 30_000.0, "Food", false, "Living", "", "2026-11-12", "a:1"),
            TransactionEntity(5L, 499.0, "Bills", false, "Fiber WiFi", "", "2026-12-02", "a:1")
        )
        val rec = listOf(
            com.example.data.RecurringEntity(1L, "Fiber WiFi", 499.0, "Bills", 2, lastPostedYearMonth = 2026 * 12 + 11)
        )
        val loans = listOf(
            LoanEntity(1L, "Car Loan", 500_000.0, 200_000.0, 12_000.0, 9.0, dueDay = 10)
        )
        val cards = listOf(
            CreditCardEntity(1L, "Millennia", "1234", 100_000.0, 15_000.0, dueDay = 15, statementBalance = 15_000.0)
        )
        val ins = listOf(
            InsuranceEntity(1L, "Health", "Health", "Star", "POL1", 500_000.0, 12_000.0, "Yearly", "2027-01-15")
        )

        val subs = FinancialAnalyticsEngine.computeSubscriptionRecurringAnalysis(
            recurring = rec,
            loans = loans,
            cards = cards,
            insurances = ins,
            transactions = txs,
            year = 2026,
            month = 11
        )
        assertEquals(4, subs.items.size)
        assertEquals(499.0, subs.recurringBillsMonthly, 0.01)
        assertEquals(12_000.0, subs.loanEmisMonthly, 0.01)
        assertEquals(15_000.0, subs.cardDuesMonthly, 0.01)
        assertEquals(1_000.0, subs.insuranceMonthlyEq, 0.01)

        val fc = FinancialAnalyticsEngine.computeCashFlowForecast(
            accounts = listOf(AccountEntity(1L, "Bank", 180_000.0)),
            recurring = rec,
            loans = loans,
            cards = cards,
            insurances = ins,
            transactions = txs,
            baseYear = 2026,
            baseMonth = 11,
            horizonMonths = 3
        )
        assertEquals(3, fc.historicalMonthsUsed)
        assertEquals(66_666.67, fc.averageMonthlyIncome, 0.01)
        assertTrue(fc.months.all { it.isEstimate })
        // Jan 2027 includes EMI ₹12,000 + recurring ₹499 + card statement ₹15,000 + insurance renewal ₹12,000 = ₹39,499
        val janFc = fc.months.first()
        assertEquals(39_499.0, janFc.scheduledCommitments, 0.01)

        val decSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = listOf(AccountEntity(1L, "Bank", 180_000.0)),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            loans = loans
        )
        val dq = FinancialAnalyticsEngine.scanDataQuality(txs, listOf(AccountEntity(1L, "Bank", 180_000.0)), loans)
        val health = FinancialAnalyticsEngine.computeFinancialHealthDashboard(
            summary = decSummary,
            accounts = listOf(AccountEntity(1L, "Bank", 180_000.0)),
            loans = loans,
            cards = cards,
            insurances = ins,
            transactions = txs,
            dataQuality = dq
        )
        assertTrue(health.hasEnoughData)
        assertTrue(health.overallScore in 1..100)
        assertEquals(15.0, health.creditCardUtilizationPercent!!, 0.01)
        assertEquals(1, health.activeInsuranceCount)
    }
}

