package com.example

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.SpendScreen
import com.example.ui.theme.ExpenseManagerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoanInterestTrustTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: ExpenseDatabase
    private lateinit var repo: ExpenseRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ExpenseRepository(db.expenseDao(), PreferencesRepository(ctx), db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun estimateLoanEmiSplitReconstructsBalanceAtThatDateAndMarksEstimated() {
        val loan = LoanEntity(
            id = 5L,
            name = "Home Loan",
            originalAmount = 1_000_000.0,
            outstanding = 800_000.0,
            emi = 20_000.0,
            interestRate = 12.0,
            dueDay = 10
        )
        // Older unsplit EMI in Nov 2026
        val olderUnsplitEmi = TransactionEntity(
            id = 101L,
            amount = 20_000.0,
            category = "Bills",
            isIncome = false,
            note = "EMI – Home Loan",
            tags = "emi,loan:5,loan_no_bal",
            date = "2026-11-10",
            paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name
        )
        // Newer Dec 2026 EMI that reduced loan balance by ₹10,000
        val newerPaidEmi = TransactionEntity(
            id = 102L,
            amount = 20_000.0,
            category = "Bills",
            isIncome = false,
            note = "EMI – Home Loan",
            tags = "emi,loan:5",
            date = "2026-12-10",
            paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = 10_000.0,
            interestPart = 10_000.0
        )

        val estimated = FinancialAnalyticsEngine.estimateLoanEmiSplitAtDate(
            tx = olderUnsplitEmi,
            loan = loan,
            allTransactions = listOf(olderUnsplitEmi, newerPaidEmi)
        )

        // Balance at 2026-11-10 = 800,000 + 10,000 (subsequent Dec principal) = 810,000
        // Interest at 12% p.a. = 810,000 * 12 / 1200 = 8,100; Principal = 20,000 - 8,100 = 11,900
        assertTrue(estimated.isEstimated)
        assertEquals(810_000.0, estimated.outstandingBefore!!, 0.01)
        assertEquals(8_100.0, estimated.interest, 0.01)
        assertEquals(11_900.0, estimated.principal, 0.01)
        assertEquals(798_100.0, estimated.outstandingAfter!!, 0.01)
    }

    @Test
    fun updateAndReverseEmiSplitAreExactOnLoanAndAccountBalances() = runBlocking {
        val account = AccountEntity(id = 1L, name = "HDFC", balance = 100_000.0)
        val loan = LoanEntity(
            id = 10L,
            name = "Car Loan",
            originalAmount = 500_000.0,
            outstanding = 200_000.0,
            emi = 15_000.0,
            interestRate = 9.0,
            dueDay = 5
        )
        db.expenseDao().upsertAccount(account)
        db.expenseDao().upsertLoan(loan)

        // Post an unsplit EMI linked to loan 10: unsplit EMI deducts full 15,000 principal initially
        val unsplitTx = TransactionEntity(
            id = 501L,
            amount = 15_000.0,
            category = "Bills",
            isIncome = false,
            note = "Car Loan EMI",
            tags = "emi,loan:10",
            date = "2026-12-05",
            paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name
        )
        repo.saveTransaction(unsplitTx, existing = null, adjustBalance = true)
        assertEquals(85_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.01)
        assertEquals(185_000.0, db.expenseDao().getLoanById(10L)!!.outstanding, 0.01)

        // Apply an estimated split (e.g., 1,500 interest, 13,500 principal)
        repo.updateTransactionEmiSplit(
            tx = unsplitTx,
            interestPart = 1_500.0,
            principalPart = 13_500.0,
            isEstimated = true,
            matchedLoan = loan,
            balBefore = 200_000.0,
            balAfter = 186_500.0,
            rate = 9.0
        )
        val withEst = db.expenseDao().getAllTransactions().single { it.id == 501L }
        assertEquals(13_500.0, withEst.principalPart, 0.01)
        assertEquals(1_500.0, withEst.interestPart, 0.01)
        assertTrue(withEst.tags.contains("interest_src:estimated"))
        assertTrue(FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(withEst, listOf(loan)).isEstimated)
        // Bank still deducted once (85,000); Loan is now 200,000 - 13,500 = 186,500
        assertEquals(85_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.01)
        assertEquals(186_500.0, db.expenseDao().getLoanById(10L)!!.outstanding, 0.01)

        // Reverse the split back to unsplit state
        repo.clearTransactionEmiSplit(withEst)
        val reverted = db.expenseDao().getAllTransactions().single { it.id == 501L }
        assertEquals(0.0, reverted.principalPart, 0.01)
        assertEquals(0.0, reverted.interestPart, 0.01)
        assertFalse(reverted.tags.contains("interest_src:"))
        assertEquals(85_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.01)
        assertEquals(185_000.0, db.expenseDao().getLoanById(10L)!!.outstanding, 0.01)

        // Full delete returns account and loan to original balances
        repo.deleteTransaction(reverted)
        assertEquals(100_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.01)
        assertEquals(200_000.0, db.expenseDao().getLoanById(10L)!!.outstanding, 0.01)
    }

    @Test
    fun savingsRateWithAndWithoutMissingEmiInterestComputesTrustUpperBound() {
        val acc = listOf(AccountEntity(1L, "Bank", 100_000.0))
        val loan = listOf(LoanEntity(1L, "Home Loan", 2_000_000.0, 1_500_000.0, 20_000.0, 9.0, 5))
        val incomeTx = TransactionEntity(1L, 100_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1")
        val foodTx = TransactionEntity(2L, 40_000.0, "Food", false, "Groceries", "", "2026-12-03", "a:1")

        // 2 EMIs with NO stored interest split
        val emi1Missing = TransactionEntity(3L, 20_000.0, "Bills", false, "Home Loan EMI", "emi,loan:1", "2026-12-05", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name)
        val emi2Missing = TransactionEntity(4L, 15_000.0, "Bills", false, "Car Loan EMI", "emi", "2026-12-10", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name)

        val missingSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = listOf(incomeTx, foodTx, emi1Missing, emi2Missing),
            transfers = emptyList(),
            accounts = acc,
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            loans = loan
        )
        assertEquals(2, missingSummary.missingInterestEmiCount)
        assertEquals(60.0, missingSummary.savingsRatePercent!!, 0.01)
        val missingTrust = FinancialAnalyticsEngine.formatSavingsRateTrust(missingSummary)
        assertTrue(missingTrust.isAmberWarning)
        assertEquals("up to 60%", missingTrust.label)
        assertEquals("2 EMIs without interest", missingTrust.note)

        // Now both EMIs have stored interest (11,250 + 4,750 = 16,000 interest -> 40k + 16k = 56k expenses -> 44% saved)
        val emi1Split = emi1Missing.copy(principalPart = 8_750.0, interestPart = 11_250.0, tags = "emi,loan:1,interest_src:statement")
        val emi2Split = emi2Missing.copy(principalPart = 10_250.0, interestPart = 4_750.0, tags = "emi,interest_src:estimated")
        val resolvedSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = listOf(incomeTx, foodTx, emi1Split, emi2Split),
            transfers = emptyList(),
            accounts = acc,
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            loans = loan
        )
        assertEquals(0, resolvedSummary.missingInterestEmiCount)
        assertEquals(44.0, resolvedSummary.savingsRatePercent!!, 0.01)
        val resolvedTrust = FinancialAnalyticsEngine.formatSavingsRateTrust(resolvedSummary)
        assertFalse(resolvedTrust.isAmberWarning)
        assertEquals("44% saved", resolvedTrust.label)
        assertNull(resolvedTrust.note)
    }

    @Test
    fun homeAndReportsDisplayUpToSavingsRateAndMissingInterestNoteWhenEmiInterestMissing() {
        val state = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(AccountEntity(1L, "HDFC", 90_000.0)),
            loans = listOf(LoanEntity(1L, "Home Loan", 2_000_000.0, 1_500_000.0, 20_000.0, 9.0, 5)),
            transactions = listOf(
                TransactionEntity(1L, 100_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
                TransactionEntity(2L, 40_000.0, "Food", false, "Groceries", "", "2026-12-03", "a:1"),
                TransactionEntity(3L, 20_000.0, "Bills", false, "Home Loan EMI", "emi,loan:1", "2026-12-05", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name),
                TransactionEntity(4L, 15_000.0, "Bills", false, "Car Loan EMI", "emi", "2026-12-10", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name)
            )
        )

        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                SpendScreen(
                    uiState = state,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    onPrevMonth = {},
                    onNextMonth = {},
                    onToggleHideBalances = {},
                    onSearchChange = {},
                    onEditBudget = {},
                    onToggleCategoryFilter = {},
                    onClearCategoryFilter = {},
                    onQuickAdd = { _, _ -> },
                    onOpenCardDetail = {},
                    onQuickAddCard = {},
                    onGoToAccounts = {},
                    onGoToReports = {},
                    onOpenSpendingFlow = {},
                    onGoToMore = {},
                    onOpenUpdateSheet = {},
                    onDismissUpdateBanner = {},
                    onEditTransaction = {},
                    onDeleteTransaction = {},
                    onAddRecurring = {},
                    onEditRecurring = {},
                    onConfirmRecurring = {},
                    onUnskipRecurring = {},
                    onDeleteRecurring = {},
                    onPayLoan = {},
                    onPayCard = {},
                    onAdjustBalances = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_savings_rate_badge", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("up to 60%", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_missing_interest_note", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2 EMIs without interest", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun reportsScreenDisplaysUpToSavingsRateAndMissingInterestNote() {
        val state = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(AccountEntity(1L, "HDFC", 90_000.0)),
            transactions = listOf(
                TransactionEntity(1L, 100_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
                TransactionEntity(2L, 40_000.0, "Food", false, "Groceries", "", "2026-12-03", "a:1"),
                TransactionEntity(3L, 20_000.0, "Bills", false, "Home Loan EMI", "emi", "2026-12-05", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name),
                TransactionEntity(4L, 15_000.0, "Bills", false, "Car Loan EMI", "emi", "2026-12-10", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name)
            )
        )

        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                InsightsScreen(
                    uiState = state,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    onOpenSpendingFlow = {},
                    onOpenPdfReport = { _, _ -> },
                    onTagFilterChange = { _, _, _ -> },
                    onExportFilteredCsv = { _, _ -> },
                    onCreateGoal = { _, _, _ -> },
                    onAddFundsToGoal = { _, _, _ -> },
                    onDeleteGoal = { _, _ -> },
                    onShowToast = {}
                )
            }
        }

        composeRule.onNodeWithTag("reports_savings_rate_badge").assertIsDisplayed()
        composeRule.onNodeWithText("up to 60%").assertIsDisplayed()
        composeRule.onNodeWithTag("reports_missing_interest_note").assertIsDisplayed()
        composeRule.onNodeWithText("2 EMIs without interest").assertIsDisplayed()
    }
}
