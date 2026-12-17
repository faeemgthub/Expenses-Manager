package com.example.domain

import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.max

enum class BudgetPeriod(val code: String, val label: String) {
    MONTHLY("MONTHLY", "Monthly"),
    WEEKLY("WEEKLY", "Weekly");

    companion object {
        fun fromCode(raw: String?): BudgetPeriod =
            if (raw.equals("WEEKLY", ignoreCase = true)) WEEKLY else MONTHLY
    }
}

data class BudgetPeriodWindow(
    val startYmd: String,
    val endYmd: String,
    val prevStartYmd: String,
    val prevEndYmd: String,
    val totalDays: Int,
    val elapsedDays: Int,
    val isCurrentPeriod: Boolean,
    val label: String
)

data class CategoryBudgetInsight(
    val category: CategoryEntity,
    val period: BudgetPeriod,
    val periodLabel: String,
    val baseBudget: Double,
    val rolloverCarryOver: Double,
    val effectiveBudget: Double,
    val spent: Double,
    val remaining: Double,
    val projectedPeriodEnd: Double,
    val isProjectionEstimate: Boolean,
    val percentUsed: Double,
    val topDrivers: List<TransactionEntity>
)

data class OverallBudgetPace(
    val budgetLimit: Double,
    val spent: Double,
    val remaining: Double,
    val projectedMonthEnd: Double,
    val isProjectionEstimate: Boolean,
    val percentUsed: Double
)

data class StarterBudgetCategorySuggestion(
    val categoryName: String,
    val bucketLabel: String, // Needs (50%), Wants (30%), Savings (20%)
    val suggestedLimit: Double
)

data class StarterBudget503020Suggestion(
    val monthlyIncome: Double,
    val hasIncome: Boolean,
    val needsTarget: Double,
    val wantsTarget: Double,
    val savingsDebtTarget: Double,
    val categorySuggestions: List<StarterBudgetCategorySuggestion>
)

/**
 * Pure BigDecimal engine for category budgets (Weekly/Monthly), positive unused rollover headroom,
 * run-rate period-end projections (always labeled as estimates), top driving entries, and
 * 50/30/20 starter budget suggestions computed strictly from real logged income.
 */
object BudgetPlannerEngine {

    fun monthWindow(year: Int, monthZeroBased: Int, todayYmd: String = MoneyUtils.todayYmd()): BudgetPeriodWindow {
        val totalDays = ReminderPlannerEngine.daysInMonth(year, monthZeroBased + 1)
        val startYmd = MoneyUtils.formatYmd(year, monthZeroBased, 1)
        val endYmd = MoneyUtils.formatYmd(year, monthZeroBased, totalDays)
        val (py, pm) = MoneyUtils.prevYearMonth(year, monthZeroBased)
        val prevDays = ReminderPlannerEngine.daysInMonth(py, pm + 1)
        val prevStartYmd = MoneyUtils.formatYmd(py, pm, 1)
        val prevEndYmd = MoneyUtils.formatYmd(py, pm, prevDays)

        val cleanToday = todayYmd.trim().take(10)
        val isCurrent = cleanToday in startYmd..endYmd
        val elapsed = when {
            isCurrent -> (cleanToday.substring(8, 10).toIntOrNull() ?: 1).coerceIn(1, totalDays)
            cleanToday > endYmd -> totalDays
            else -> 0
        }
        return BudgetPeriodWindow(
            startYmd = startYmd,
            endYmd = endYmd,
            prevStartYmd = prevStartYmd,
            prevEndYmd = prevEndYmd,
            totalDays = totalDays,
            elapsedDays = elapsed,
            isCurrentPeriod = isCurrent,
            label = MoneyUtils.monthShortLabel(year, monthZeroBased)
        )
    }

    fun weekWindow(anchorYmd: String, todayYmd: String = MoneyUtils.todayYmd()): BudgetPeriodWindow {
        val (y, m, d) = ReminderPlannerEngine.parseYmdTriple(anchorYmd) ?: Triple(2026, 1, 1)
        val cal = GregorianCalendar(y, m - 1, d).apply {
            firstDayOfWeek = Calendar.MONDAY
        }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val offsetFromMonday = when (dow) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            Calendar.SUNDAY -> 6
            else -> 0
        }
        cal.add(Calendar.DAY_OF_MONTH, -offsetFromMonday)
        val startYmd = ReminderPlannerEngine.formatYmdOneBased(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        val endYmd = ReminderPlannerEngine.addDaysToYmd(startYmd, 6)
        val prevStartYmd = ReminderPlannerEngine.addDaysToYmd(startYmd, -7)
        val prevEndYmd = ReminderPlannerEngine.addDaysToYmd(startYmd, -1)

        val cleanToday = todayYmd.trim().take(10)
        val isCurrent = cleanToday in startYmd..endYmd
        val elapsed = when {
            isCurrent -> (ReminderPlannerEngine.diffDays(startYmd, cleanToday) + 1).coerceIn(1, 7)
            cleanToday > endYmd -> 7
            else -> 0
        }
        return BudgetPeriodWindow(
            startYmd = startYmd,
            endYmd = endYmd,
            prevStartYmd = prevStartYmd,
            prevEndYmd = prevEndYmd,
            totalDays = 7,
            elapsedDays = elapsed,
            isCurrentPeriod = isCurrent,
            label = "${MoneyUtils.formatDisplayDate(startYmd).take(5)} – ${MoneyUtils.formatDisplayDate(endYmd).take(5)}"
        )
    }

    fun evaluateOverallMonthPace(
        monthlyBudget: Double,
        monthConsumptionSpent: Double,
        year: Int,
        monthZeroBased: Int,
        todayYmd: String = MoneyUtils.todayYmd()
    ): OverallBudgetPace {
        val window = monthWindow(year, monthZeroBased, todayYmd)
        val budgetBd = BigDecimal.valueOf(monthlyBudget.coerceAtLeast(0.0)).setScale(2, RoundingMode.HALF_UP)
        val spentBd = BigDecimal.valueOf(monthConsumptionSpent.coerceAtLeast(0.0)).setScale(2, RoundingMode.HALF_UP)
        val remainingBd = budgetBd.subtract(spentBd).setScale(2, RoundingMode.HALF_UP)

        val (projectedBd, isEst) = projectPeriodEnd(spentBd, window)
        val pct = if (budgetBd > BigDecimal.ZERO) {
            spentBd.multiply(BigDecimal("100"), MathContext.DECIMAL128)
                .divide(budgetBd, 2, RoundingMode.HALF_UP)
                .toDouble()
        } else 0.0

        return OverallBudgetPace(
            budgetLimit = budgetBd.toDouble(),
            spent = spentBd.toDouble(),
            remaining = remainingBd.toDouble(),
            projectedMonthEnd = projectedBd.toDouble(),
            isProjectionEstimate = isEst,
            percentUsed = pct
        )
    }

    fun evaluateCategoryBudgets(
        categories: List<CategoryEntity>,
        transactions: List<TransactionEntity>,
        year: Int,
        monthZeroBased: Int,
        todayYmd: String = MoneyUtils.todayYmd()
    ): List<CategoryBudgetInsight> {
        val mWindow = monthWindow(year, monthZeroBased, todayYmd)
        val cleanToday = todayYmd.trim().take(10)
        val weekAnchor = if (mWindow.isCurrentPeriod) cleanToday else mWindow.endYmd
        val wWindow = weekWindow(weekAnchor, cleanToday)

        val consumptionTxs = transactions.filter {
            FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.CONSUMPTION_EXPENSE
        }
        val earliestTxDate = transactions.minOfOrNull { it.date.trim().take(10) }.orEmpty()

        return categories.filter { it.budgetLimit > 0.0 }.map { cat ->
            val period = BudgetPeriod.fromCode(cat.budgetPeriod)
            val window = if (period == BudgetPeriod.WEEKLY) wWindow else mWindow

            val currentTxs = consumptionTxs.filter {
                it.category == cat.name && it.date.trim().take(10) in window.startYmd..window.endYmd
            }
            val spentBd = currentTxs.fold(BigDecimal.ZERO) { acc, tx ->
                acc.add(BigDecimal.valueOf(tx.amount.coerceAtLeast(0.0)))
            }.setScale(2, RoundingMode.HALF_UP)

            val baseBd = BigDecimal.valueOf(cat.budgetLimit.coerceAtLeast(0.0)).setScale(2, RoundingMode.HALF_UP)

            // Rollover: carry unspent positive headroom from previous period only if tracking history existed by prevEndYmd
            val hadPriorHistory = earliestTxDate.isNotBlank() && earliestTxDate <= window.prevEndYmd
            val rolloverBd = if (cat.rolloverEnabled && hadPriorHistory && baseBd > BigDecimal.ZERO) {
                val prevSpentBd = consumptionTxs
                    .filter { it.category == cat.name && it.date.trim().take(10) in window.prevStartYmd..window.prevEndYmd }
                    .fold(BigDecimal.ZERO) { acc, tx -> acc.add(BigDecimal.valueOf(tx.amount.coerceAtLeast(0.0))) }
                    .setScale(2, RoundingMode.HALF_UP)
                val diff = baseBd.subtract(prevSpentBd)
                if (diff > BigDecimal.ZERO) diff.setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO
            } else {
                BigDecimal.ZERO
            }

            val effectiveBd = baseBd.add(rolloverBd).setScale(2, RoundingMode.HALF_UP)
            val remainingBd = effectiveBd.subtract(spentBd).setScale(2, RoundingMode.HALF_UP)
            val (projectedBd, isEst) = projectPeriodEnd(spentBd, window)

            val pct = if (effectiveBd > BigDecimal.ZERO) {
                spentBd.multiply(BigDecimal("100"), MathContext.DECIMAL128)
                    .divide(effectiveBd, 2, RoundingMode.HALF_UP)
                    .toDouble()
            } else 0.0

            val topDrivers = currentTxs
                .sortedWith(
                    compareByDescending<TransactionEntity> { it.amount }
                        .thenByDescending { it.date.trim().take(10) }
                        .thenByDescending { it.id }
                )
                .take(3)

            CategoryBudgetInsight(
                category = cat,
                period = period,
                periodLabel = window.label,
                baseBudget = baseBd.toDouble(),
                rolloverCarryOver = rolloverBd.toDouble(),
                effectiveBudget = effectiveBd.toDouble(),
                spent = spentBd.toDouble(),
                remaining = remainingBd.toDouble(),
                projectedPeriodEnd = projectedBd.toDouble(),
                isProjectionEstimate = isEst,
                percentUsed = pct,
                topDrivers = topDrivers
            )
        }.sortedWith(
            compareByDescending<CategoryBudgetInsight> { it.percentUsed }
                .thenByDescending { it.spent }
        )
    }

    private fun projectPeriodEnd(spentBd: BigDecimal, window: BudgetPeriodWindow): Pair<BigDecimal, Boolean> {
        if (!window.isCurrentPeriod || window.elapsedDays <= 0 || window.elapsedDays >= window.totalDays || spentBd <= BigDecimal.ZERO) {
            return spentBd.setScale(2, RoundingMode.HALF_UP) to false
        }
        val projected = spentBd
            .multiply(BigDecimal(window.totalDays), MathContext.DECIMAL128)
            .divide(BigDecimal(window.elapsedDays), 2, RoundingMode.HALF_UP)
        return projected to true
    }

    /**
     * Suggests a 50/30/20 starter budget strictly from real logged income for the period.
     * Returns `hasIncome = false` if no income is logged (never fabricates income).
     */
    fun suggestStarter503020Budget(
        monthlyIncome: Double,
        categories: List<CategoryEntity>
    ): StarterBudget503020Suggestion {
        val incBd = BigDecimal.valueOf(monthlyIncome.coerceAtLeast(0.0)).setScale(2, RoundingMode.HALF_UP)
        if (incBd <= BigDecimal.ZERO) {
            return StarterBudget503020Suggestion(
                monthlyIncome = 0.0,
                hasIncome = false,
                needsTarget = 0.0,
                wantsTarget = 0.0,
                savingsDebtTarget = 0.0,
                categorySuggestions = emptyList()
            )
        }

        val needsBd = incBd.multiply(BigDecimal("0.50")).setScale(2, RoundingMode.HALF_UP)
        val wantsBd = incBd.multiply(BigDecimal("0.30")).setScale(2, RoundingMode.HALF_UP)
        val savingsBd = incBd.subtract(needsBd).subtract(wantsBd).setScale(2, RoundingMode.HALF_UP)

        val needWeights = mapOf(
            "Bills" to 45,
            "Food" to 30,
            "Transport" to 15,
            "Health" to 10
        )
        val wantWeights = mapOf(
            "Shopping" to 45,
            "Fun" to 30,
            "Other" to 25
        )

        val suggestions = mutableListOf<StarterBudgetCategorySuggestion>()

        fun allocateBucket(
            targetTotal: BigDecimal,
            bucketLabel: String,
            weights: Map<String, Int>,
            fallbackFirst: Boolean
        ) {
            val matched = categories.filter { c -> weights.keys.any { it.equals(c.name, ignoreCase = true) } }
            val chosen = if (matched.isNotEmpty()) {
                matched.map { c -> c to (weights.entries.first { it.key.equals(c.name, ignoreCase = true) }.value) }
            } else if (fallbackFirst && categories.isNotEmpty()) {
                listOf(categories.first() to 100)
            } else emptyList()

            val totalWeight = chosen.sumOf { it.second }.coerceAtLeast(1)
            var allocatedSum = BigDecimal.ZERO
            chosen.forEachIndexed { idx, (cat, w) ->
                val share = if (idx == chosen.lastIndex) {
                    targetTotal.subtract(allocatedSum).setScale(2, RoundingMode.HALF_UP)
                } else {
                    targetTotal.multiply(BigDecimal(w), MathContext.DECIMAL128)
                        .divide(BigDecimal(totalWeight), 0, RoundingMode.HALF_UP)
                        .setScale(2, RoundingMode.HALF_UP)
                }
                allocatedSum = allocatedSum.add(share)
                if (share > BigDecimal.ZERO) {
                    suggestions.add(
                        StarterBudgetCategorySuggestion(
                            categoryName = cat.name,
                            bucketLabel = bucketLabel,
                            suggestedLimit = share.toDouble()
                        )
                    )
                }
            }
        }

        allocateBucket(needsBd, "Needs (50%)", needWeights, fallbackFirst = true)
        allocateBucket(wantsBd, "Wants (30%)", wantWeights, fallbackFirst = false)

        val savingsCat = categories.firstOrNull {
            it.name.equals(MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS, ignoreCase = true) ||
                it.name.contains("saving", ignoreCase = true)
        }
        if (savingsCat != null && savingsBd > BigDecimal.ZERO) {
            suggestions.add(
                StarterBudgetCategorySuggestion(
                    categoryName = savingsCat.name,
                    bucketLabel = "Savings & Debt (20%)",
                    suggestedLimit = savingsBd.toDouble()
                )
            )
        }

        return StarterBudget503020Suggestion(
            monthlyIncome = incBd.toDouble(),
            hasIncome = true,
            needsTarget = needsBd.toDouble(),
            wantsTarget = wantsBd.toDouble(),
            savingsDebtTarget = savingsBd.toDouble(),
            categorySuggestions = suggestions
        )
    }

    /** Computes real monthly income strictly via [FinancialAnalyticsEngine.summarizePeriod]. */
    fun computePeriodIncome(
        transactions: List<TransactionEntity>,
        transfers: List<TransferEntity>,
        accounts: List<AccountEntity>,
        loans: List<LoanEntity>,
        year: Int,
        monthZeroBased: Int
    ): Double {
        val mWindow = monthWindow(year, monthZeroBased)
        val periodTxs = transactions.filter { it.date.trim().take(10) in mWindow.startYmd..mWindow.endYmd }
        return FinancialAnalyticsEngine.summarizePeriod(
            transactions = periodTxs,
            transfers = transfers,
            accounts = accounts,
            loans = loans,
            startYmd = mWindow.startYmd,
            endYmd = mWindow.endYmd
        ).totalIncome
    }
}
