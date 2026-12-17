package com.example

import com.example.data.CategoryEntity
import com.example.data.TransactionEntity
import com.example.domain.BudgetPeriod
import com.example.domain.BudgetPlannerEngine
import com.example.domain.MoneyUtils
import com.example.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class HelpfulBudgetsTest {

    @Test
    fun monthlyRolloverCarriesUnusedPositiveHeadroomAndNeverCarriesOverspendDebt() {
        val cats = listOf(
            CategoryEntity(name = "Food", emoji = "🍔", colorHex = "#F97316", budgetLimit = 10000.0, rolloverEnabled = true, budgetPeriod = "MONTHLY"),
            CategoryEntity(name = "Fun", emoji = "🎬", colorHex = "#8B5CF6", budgetLimit = 3000.0, rolloverEnabled = true, budgetPeriod = "MONTHLY")
        )
        val txs = listOf(
            // Prior month (March 2026): Food spent 7200 -> 2800 unused carries into April! Fun overspent 4000 -> 0 carryover.
            TransactionEntity(id = 1L, amount = 7200.0, category = "Food", isIncome = false, note = "March groceries", tags = "", date = "2026-03-14", paymentMode = "a:1"),
            TransactionEntity(id = 2L, amount = 4000.0, category = "Fun", isIncome = false, note = "Concert", tags = "", date = "2026-03-20", paymentMode = "a:1"),
            // April 2026 spending up to April 15 (15 of 30 days)
            TransactionEntity(id = 3L, amount = 4500.0, category = "Food", isIncome = false, note = "BigBasket", tags = "", date = "2026-04-05", paymentMode = "a:1"),
            TransactionEntity(id = 4L, amount = 1500.0, category = "Food", isIncome = false, note = "Dinner", tags = "", date = "2026-04-12", paymentMode = "a:1"),
            // Investment SIP inside Food should NOT count toward Food consumption budget!
            TransactionEntity(id = 5L, amount = 5000.0, category = "Food", isIncome = false, note = "Mutual Fund SIP", tags = "sip", date = "2026-04-10", paymentMode = "a:1", txKind = TransactionKind.INVESTMENT_CONTRIBUTION.name),
            TransactionEntity(id = 6L, amount = 900.0, category = "Fun", isIncome = false, note = "Movie", tags = "", date = "2026-04-08", paymentMode = "a:1")
        )

        val insights = BudgetPlannerEngine.evaluateCategoryBudgets(
            categories = cats,
            transactions = txs,
            year = 2026,
            monthZeroBased = Calendar.APRIL,
            todayYmd = "2026-04-15"
        )
        val food = insights.first { it.category.name == "Food" }
        val funCat = insights.first { it.category.name == "Fun" }

        assertEquals(BudgetPeriod.MONTHLY, food.period)
        assertEquals(10000.0, food.baseBudget, 0.001)
        assertEquals(2800.0, food.rolloverCarryOver, 0.001)
        assertEquals(12800.0, food.effectiveBudget, 0.001)
        assertEquals(6000.0, food.spent, 0.001)
        assertEquals(6800.0, food.remaining, 0.001)
        // Day 15 of 30 -> 6000 / 15 * 30 = 12000.0
        assertTrue(food.isProjectionEstimate)
        assertEquals(12000.0, food.projectedPeriodEnd, 0.001)
        assertEquals(listOf("BigBasket", "Dinner"), food.topDrivers.map { it.note })

        assertEquals(0.0, funCat.rolloverCarryOver, 0.001)
        assertEquals(3000.0, funCat.effectiveBudget, 0.001)
        assertEquals(2100.0, funCat.remaining, 0.001)
    }

    @Test
    fun weeklyBudgetEvaluatesMondayThroughSundayWindowWithWeeklyRollover() {
        // 2026-04-15 is Wednesday; ISO week is Mon 2026-04-13..Sun 2026-04-19; prior week is Mon 2026-04-06..Sun 2026-04-12
        val cats = listOf(
            CategoryEntity(name = "Transport", emoji = "🚌", colorHex = "#3B82F6", budgetLimit = 2000.0, rolloverEnabled = true, budgetPeriod = "WEEKLY")
        )
        val txs = listOf(
            TransactionEntity(id = 1L, amount = 1200.0, category = "Transport", isIncome = false, note = "Fuel", tags = "", date = "2026-04-08", paymentMode = "a:1"),
            TransactionEntity(id = 2L, amount = 600.0, category = "Transport", isIncome = false, note = "Cab", tags = "", date = "2026-04-14", paymentMode = "a:1"),
            TransactionEntity(id = 3L, amount = 900.0, category = "Transport", isIncome = false, note = "Metro", tags = "", date = "2026-04-15", paymentMode = "a:1")
        )

        val insights = BudgetPlannerEngine.evaluateCategoryBudgets(
            categories = cats,
            transactions = txs,
            year = 2026,
            monthZeroBased = Calendar.APRIL,
            todayYmd = "2026-04-15"
        )
        val transport = insights.single()
        assertEquals(BudgetPeriod.WEEKLY, transport.period)
        assertEquals(800.0, transport.rolloverCarryOver, 0.001)
        assertEquals(2800.0, transport.effectiveBudget, 0.001)
        assertEquals(1500.0, transport.spent, 0.001)
        assertEquals(1300.0, transport.remaining, 0.001)
        // Elapsed = 3 days (Mon, Tue, Wed) of 7 -> 1500 * 7 / 3 = 3500.00
        assertTrue(transport.isProjectionEstimate)
        assertEquals(3500.0, transport.projectedPeriodEnd, 0.001)
        assertEquals("Metro", transport.topDrivers.first().note)
    }

    @Test
    fun starter503020SuggestionUsesRealIncomeAndNeverFabricatesIncome() {
        val noIncome = BudgetPlannerEngine.suggestStarter503020Budget(0.0, MoneyUtils.DEFAULT_CATEGORIES)
        assertFalse(noIncome.hasIncome)
        assertTrue(noIncome.categorySuggestions.isEmpty())

        val plan = BudgetPlannerEngine.suggestStarter503020Budget(100_000.0, MoneyUtils.DEFAULT_CATEGORIES)
        assertTrue(plan.hasIncome)
        assertEquals(50_000.0, plan.needsTarget, 0.001)
        assertEquals(30_000.0, plan.wantsTarget, 0.001)
        assertEquals(20_000.0, plan.savingsDebtTarget, 0.001)

        val totalSuggested = plan.categorySuggestions.sumOf { it.suggestedLimit }
        assertEquals(100_000.0, totalSuggested, 0.01)
    }
}
