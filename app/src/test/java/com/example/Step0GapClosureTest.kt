package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.domain.QuickTextEntryParser
import com.example.ui.ExpenseUiState
import com.example.ui.screens.TransactionDetailAuditSheet
import com.example.ui.screens.TransactionsScreen
import com.example.ui.theme.ExpenseManagerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step0GapClosureTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun quickTextParserHandlesExpensesIncomeTagsAndPaymentModes() {
        val accounts = listOf(
            AccountEntity(id = 1L, name = "HDFC Bank", balance = 50_000.0, accountType = "Bank"),
            AccountEntity(id = 2L, name = "Cash Wallet", balance = 2_500.0, accountType = "Cash")
        )
        val cards = listOf(
            CreditCardEntity(id = 7L, name = "Millennia Card", last4 = "4321", creditLimit = 100_000.0, outstanding = 0.0, dueDay = 5, billingCycleDay = 15)
        )

        val lunch = QuickTextEntryParser.parse("Lunch 250 cash", accounts = accounts, cards = cards)
        assertNotNull(lunch)
        assertEquals(250.0, lunch!!.amount!!, 0.001)
        assertFalse(lunch.isIncome)
        assertEquals("Food", lunch.categoryName)
        assertEquals("a:2", lunch.paymentModeKey)
        assertEquals("Lunch", lunch.note)

        val uber = QuickTextEntryParser.parse("Uber ride 420.50 upi", accounts = accounts, cards = cards)
        assertNotNull(uber)
        assertEquals(420.50, uber!!.amount!!, 0.001)
        assertEquals("Transport", uber.categoryName)
        assertEquals("a:1", uber.paymentModeKey)

        val sub = QuickTextEntryParser.parse("Netflix 649 card #sub", accounts = accounts, cards = cards)
        assertNotNull(sub)
        assertEquals(649.0, sub!!.amount!!, 0.001)
        assertEquals("Entertainment", sub.categoryName)
        assertEquals("c:7", sub.paymentModeKey)
        assertEquals("sub", sub.tags)

        val salary = QuickTextEntryParser.parse("Salary +85000", accounts = accounts, cards = cards)
        assertNotNull(salary)
        assertEquals(85_000.0, salary!!.amount!!, 0.001)
        assertTrue(salary.isIncome)

        assertNull(QuickTextEntryParser.parse("   ", accounts = accounts, cards = cards))
    }

    @Test
    fun explainTransactionCountingProducesExactBucketsForAllKinds() {
        val bankSpend = TransactionEntity(
            id = 1L, amount = 500.0, category = "Food", isIncome = false,
            note = "Lunch", tags = "", date = "2026-12-10", paymentMode = "a:1"
        )
        val bankBreakdown = FinancialAnalyticsEngine.explainTransactionCounting(bankSpend)
        assertEquals(500.0, bankBreakdown.affectsSpending, 0.01)
        assertEquals(500.0, bankBreakdown.affectsCashOutflow, 0.01)
        assertEquals(-500.0, bankBreakdown.affectsNetWorth, 0.01)

        val cardSpend = bankSpend.copy(id = 2L, paymentMode = "c:1")
        val cardBreakdown = FinancialAnalyticsEngine.explainTransactionCounting(cardSpend)
        assertEquals(500.0, cardBreakdown.affectsSpending, 0.01)
        assertEquals(0.0, cardBreakdown.affectsCashOutflow, 0.01)
        assertEquals(-500.0, cardBreakdown.affectsNetWorth, 0.01)

        val emiSplit = TransactionEntity(
            id = 3L, amount = 25_000.0, category = "Bills", isIncome = false,
            note = "Home Loan EMI", tags = "txkind:emi,loan:1,intsrc:statement",
            date = "2026-12-05", paymentMode = "a:1",
            principalPart = 15_000.0, interestPart = 10_000.0
        )
        val emiBreakdown = FinancialAnalyticsEngine.explainTransactionCounting(emiSplit)
        assertEquals(0.0, emiBreakdown.affectsSpending, 0.01)
        assertEquals(15_000.0, emiBreakdown.affectsDebtRepaid, 0.01)
        assertEquals(10_000.0, emiBreakdown.affectsInterest, 0.01)
        assertEquals(25_000.0, emiBreakdown.affectsCashOutflow, 0.01)
        assertEquals(-10_000.0, emiBreakdown.affectsNetWorth, 0.01)

        val sip = TransactionEntity(
            id = 4L, amount = 10_000.0, category = MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS,
            isIncome = false, note = "Nifty 50 SIP", tags = "txkind:investment",
            date = "2026-12-03", paymentMode = "a:1"
        )
        val sipBreakdown = FinancialAnalyticsEngine.explainTransactionCounting(sip)
        assertEquals(0.0, sipBreakdown.affectsSpending, 0.01)
        assertEquals(10_000.0, sipBreakdown.affectsSavingsInvestments, 0.01)
        assertEquals(10_000.0, sipBreakdown.affectsCashOutflow, 0.01)
    }

    @Test
    fun transactionDetailShowsHowThisIsCountedCard() {
        val tx = TransactionEntity(
            id = 10L, amount = 25_000.0, category = "Bills", isIncome = false,
            note = "Home Loan EMI", tags = "txkind:emi,loan:1,intsrc:statement",
            date = "2026-12-05", paymentMode = "a:1",
            principalPart = 15_000.0, interestPart = 10_000.0
        )
        val state = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(AccountEntity(1L, "HDFC Bank", 100_000.0)),
            loans = listOf(LoanEntity(1L, "Home Loan", 2_000_000.0, 1_500_000.0, 25_000.0, 8.5, 5)),
            transactions = listOf(tx),
            isInitialized = true
        )

        composeRule.setContent {
            ExpenseManagerTheme {
                TransactionDetailAuditSheet(
                    tx = tx,
                    uiState = state,
                    onReclassify = {},
                    onConfirmAutoClassification = {},
                    onChangeClassification = {},
                    onLinkLoan = {},
                    onLinkCard = {},
                    onEdit = {},
                    onDuplicate = {},
                    onDelete = {},
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithTag("tx_detail_how_counted_card").assertIsDisplayed()
        composeRule.onNodeWithText("How this is counted").assertIsDisplayed()
        composeRule.onNodeWithText("Debt repaid").assertIsDisplayed()
        composeRule.onNodeWithText("Loan interest").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w960dp-h800dp")
    fun transactionsScreenRendersTwoPaneListDetailOnTabletWidth() {
        val tx = TransactionEntity(
            id = 1L, amount = 950.0, category = "Food", isIncome = false,
            note = "Cafe Latte", tags = "", date = "2026-12-10", paymentMode = "a:1"
        )
        val state = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(AccountEntity(1L, "HDFC Bank", 50_000.0)),
            transactions = listOf(tx),
            isInitialized = true
        )

        composeRule.setContent {
            ExpenseManagerTheme {
                TransactionsScreen(
                    uiState = state,
                    listState = rememberLazyListState(),
                    onPrevMonth = {},
                    onNextMonth = {},
                    onEditTransaction = {},
                    onDeleteTransaction = {},
                    onDuplicateTransaction = {},
                    onDeleteTransactionsBatch = {},
                    onDuplicateTransactionsBatch = {},
                    onDeleteTransfer = {}
                )
            }
        }

        composeRule.onNodeWithTag("activity_wide_detail_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("tx_detail_how_counted_card").assertIsDisplayed()
    }
}
