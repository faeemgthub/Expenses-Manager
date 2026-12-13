package com.example

import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.widget.TodaySpendWidgetProvider
import com.example.widget.WidgetInsightKind
import com.example.widget.WidgetRoute
import com.example.widget.WidgetSizeClass
import com.example.widget.classifyWidgetSize
import com.example.widget.computeWidgetFinancialSnapshot
import com.example.widget.formatWidgetHeroMoney
import com.example.widget.formatWidgetTileMoney
import com.example.widget.formatWidgetUpdatedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyOverviewWidgetTest {

    @Test
    fun `responsive size classification maps compact medium and large bounds accurately`() {
        assertEquals(WidgetSizeClass.COMPACT, classifyWidgetSize(widthDp = 110, heightDp = 110))
        assertEquals(WidgetSizeClass.COMPACT, classifyWidgetSize(widthDp = 180, heightDp = 260))
        assertEquals(WidgetSizeClass.COMPACT, classifyWidgetSize(widthDp = 280, heightDp = 140))
        assertEquals(WidgetSizeClass.MEDIUM, classifyWidgetSize(widthDp = 250, heightDp = 160))
        assertEquals(WidgetSizeClass.MEDIUM, classifyWidgetSize(widthDp = 320, heightDp = 220))
        assertEquals(WidgetSizeClass.LARGE, classifyWidgetSize(widthDp = 250, heightDp = 250))
        assertEquals(WidgetSizeClass.LARGE, classifyWidgetSize(widthDp = 360, heightDp = 320))
    }

    @Test
    fun `widget snapshot reconciles bank cash available balance today spending and monthly summary`() {
        val prefs = AppPreferences(
            currency = "₹",
            monthlyBudget = 20000.0,
            hideBalances = false
        )
        val accounts = listOf(
            AccountEntity(id = 1L, name = "HDFC Bank", balance = 8483.0),
            AccountEntity(id = 2L, name = "SBI Savings", balance = 2000.0),
            AccountEntity(id = 3L, name = "Cash Wallet", balance = 2000.0)
        )
        val transactions = listOf(
            TransactionEntity(id = 1L, amount = 11300.0, category = "Income", date = "2026-12-01", note = "Salary", paymentMode = "a:1", isIncome = true),
            TransactionEntity(id = 2L, amount = 6478.0, category = "Food", date = "2026-12-08", note = "Groceries", paymentMode = "a:1", isIncome = false),
            TransactionEntity(id = 3L, amount = 200.0, category = "Food", date = "2026-12-12", note = "Lunch", paymentMode = "a:3", isIncome = false),
            TransactionEntity(id = 4L, amount = 122.0, category = "Transport", date = "2026-12-12", note = "Auto", paymentMode = "a:3", isIncome = false),
            TransactionEntity(id = 5L, amount = 400.0, category = "Food", date = "2026-12-11", note = "Dinner", paymentMode = "a:1", isIncome = false),
            // Prior month transaction must not leak into current month totals
            TransactionEntity(id = 6L, amount = 9000.0, category = "Shopping", date = "2026-11-28", note = "Prev Month", paymentMode = "a:1", isIncome = false)
        )
        val recurring = listOf(
            RecurringEntity(id = 10L, name = "Internet", amount = 999.0, category = "Bills", dayOfMonth = 20)
        )
        val cards = listOf(
            CreditCardEntity(id = 1L, name = "HDFC Millennia", outstanding = 1500.0, creditLimit = 50000.0, dueDay = 25)
        )

        val snap = computeWidgetFinancialSnapshot(
            accounts = accounts,
            transactions = transactions,
            cards = cards,
            loans = emptyList(),
            recurring = recurring,
            prefs = prefs,
            todayYmd = "2026-12-12",
            yesterdayYmd = "2026-12-11",
            yearMonth = 2026 to 11,
            nowMillis = 1_765_550_000_000L
        )

        assertEquals(12483.0, snap.availableBalance, 0.001)
        assertEquals(10483.0, snap.bankBalance, 0.001)
        assertEquals(2000.0, snap.cashBalance, 0.001)
        assertEquals(2, snap.bankCount)
        assertEquals(1, snap.cashCount)
        assertEquals(snap.availableBalance, snap.bankBalance + snap.cashBalance, 0.001)

        assertEquals(322.0, snap.todaySpent, 0.001)
        assertEquals(2, snap.todayCount)
        assertEquals(400.0, snap.yesterdaySpent, 0.001)
        assertEquals(-19, snap.todayDeltaPct)

        assertEquals(11300.0, snap.monthIncome, 0.001)
        assertEquals(7200.0, snap.monthExpense, 0.001)
        assertEquals(12800.0, snap.budgetRemaining ?: -1.0, 0.001)
        assertEquals(36, snap.budgetUsedPct)
        assertEquals(2499.0, snap.upcomingDues, 0.001)
        assertEquals(1500.0, snap.cardOutstanding, 0.001)
        assertFalse(snap.isStale)
    }

    @Test
    fun `hide balances masks hero and tile currency values completely`() {
        assertEquals("₹••••", formatWidgetHeroMoney(12483.5, "₹", hideBalances = true))
        assertEquals("₹••••", formatWidgetTileMoney(10483.0, "₹", hideBalances = true))
        assertEquals("₹12,483.50", formatWidgetHeroMoney(12483.5, "₹", hideBalances = false))
        assertEquals("₹34,70,188.00", formatWidgetHeroMoney(3_470_188.0, "₹", hideBalances = false))
        assertEquals("₹1.25Cr", formatWidgetHeroMoney(12_500_000.0, "₹", hideBalances = false))
        assertEquals("₹10.48K", formatWidgetTileMoney(10483.0, "₹", hideBalances = false, compactThreshold = 10_000.0))
        assertEquals("₹27.8L", formatWidgetTileMoney(2_780_000.0, "₹", hideBalances = false, compactThreshold = 10_000.0))
        assertEquals("₹322", formatWidgetTileMoney(322.0, "₹", hideBalances = false, compactThreshold = 10_000.0))
    }

    @Test
    fun `priority insight selector follows strict budget then emi then bill then savings goal order`() {
        val baseAccounts = listOf(AccountEntity(1L, "Bank", 50000.0))
        val loan = LoanEntity(id = 1L, name = "Car Loan", originalAmount = 300000.0, outstanding = 120000.0, emi = 8500.0, dueDay = 15, interestRate = 9.0)
        val bill = RecurringEntity(id = 2L, name = "Rent", amount = 15000.0, category = "Bills", dayOfMonth = 5)
        val goal = SavingsGoalEntity(id = 3L, name = "Emergency Fund", targetAmount = 100000.0, savedAmount = 45000.0)

        // 1. Budget takes top priority
        val s1 = computeWidgetFinancialSnapshot(
            accounts = baseAccounts, transactions = emptyList(), cards = emptyList(),
            loans = listOf(loan), recurring = listOf(bill), goals = listOf(goal),
            prefs = AppPreferences(monthlyBudget = 25000.0), todayYmd = "2026-12-10", yearMonth = 2026 to 11
        )
        assertEquals(WidgetInsightKind.BUDGET, s1.priorityInsight?.kind)
        assertEquals(WidgetRoute.BUDGET, s1.priorityInsight?.route)

        // 2. Without budget, Next EMI takes priority
        val s2 = computeWidgetFinancialSnapshot(
            accounts = baseAccounts, transactions = emptyList(), cards = emptyList(),
            loans = listOf(loan), recurring = listOf(bill), goals = listOf(goal),
            prefs = AppPreferences(monthlyBudget = 0.0), todayYmd = "2026-12-10", yearMonth = 2026 to 11
        )
        assertEquals(WidgetInsightKind.NEXT_EMI, s2.priorityInsight?.kind)
        assertTrue(s2.priorityInsight!!.title.contains("Car Loan"))

        // 3. Without budget or EMI, Upcoming Bill takes priority
        val s3 = computeWidgetFinancialSnapshot(
            accounts = baseAccounts, transactions = emptyList(), cards = emptyList(),
            loans = emptyList(), recurring = listOf(bill), goals = listOf(goal),
            prefs = AppPreferences(monthlyBudget = 0.0), todayYmd = "2026-12-10", yearMonth = 2026 to 11
        )
        assertEquals(WidgetInsightKind.NEXT_BILL, s3.priorityInsight?.kind)
        assertTrue(s3.priorityInsight!!.title.contains("Rent"))

        // 4. Without budget, EMI, or Bill, Savings Goal takes priority
        val s4 = computeWidgetFinancialSnapshot(
            accounts = baseAccounts, transactions = emptyList(), cards = emptyList(),
            loans = emptyList(), recurring = emptyList(), goals = listOf(goal),
            prefs = AppPreferences(monthlyBudget = 0.0), todayYmd = "2026-12-10", yearMonth = 2026 to 11
        )
        assertEquals(WidgetInsightKind.SAVINGS_GOAL, s4.priorityInsight?.kind)
        assertEquals(45, s4.priorityInsight?.progressPct)

        // 5. None active -> null (section hidden cleanly)
        val s5 = computeWidgetFinancialSnapshot(
            accounts = baseAccounts, transactions = emptyList(), cards = emptyList(),
            loans = emptyList(), recurring = emptyList(), goals = emptyList(),
            prefs = AppPreferences(monthlyBudget = 0.0), todayYmd = "2026-12-10", yearMonth = 2026 to 11
        )
        assertNull(s5.priorityInsight)
    }

    @Test
    fun `multiple widget instances generate distinct non-colliding PendingIntent request codes`() {
        val allCodes = mutableSetOf<Int>()
        for (widgetId in listOf(1, 2, 15, 42)) {
            for (actionCode in 1..13) {
                val code = TodaySpendWidgetProvider.uniqueRequestCode(widgetId, actionCode)
                assertTrue("Duplicate requestCode $code for widgetId=$widgetId action=$actionCode", allCodes.add(code))
            }
        }
        assertEquals(4 * 13, allCodes.size)
    }

    @Test
    fun `updated timestamp formatting distinguishes fresh stale and uninitialized states`() {
        assertEquals("Updated 10:15 AM", formatWidgetUpdatedLabel(1_765_550_000_000L, isStale = false, formattedTime = "10:15 AM"))
        assertEquals("Stale · 10:15 AM", formatWidgetUpdatedLabel(1_765_550_000_000L, isStale = true, formattedTime = "10:15 AM"))
        assertEquals("Tap to refresh", formatWidgetUpdatedLabel(0L, isStale = true, formattedTime = ""))
        assertNotEquals(
            formatWidgetUpdatedLabel(1_765_550_000_000L, isStale = false, formattedTime = "10:15 AM"),
            formatWidgetUpdatedLabel(1_765_550_000_000L, isStale = true, formattedTime = "10:15 AM")
        )
    }
}
