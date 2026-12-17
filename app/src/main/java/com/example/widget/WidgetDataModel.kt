package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.RecurringItemSource
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

enum class WidgetSizeClass {
    COMPACT,
    MEDIUM,
    LARGE
}

enum class WidgetInsightKind {
    BUDGET,
    NEXT_EMI,
    NEXT_BILL,
    SAVINGS_GOAL
}

object WidgetRoute {
    const val HOME = "HOME"
    const val ACCOUNTS_BANK = "ACCOUNTS_BANK"
    const val ACCOUNTS_CASH = "ACCOUNTS_CASH"
    const val REPORTS_INCOME = "REPORTS_INCOME"
    const val REPORTS_EXPENSE = "REPORTS_EXPENSE"
    const val COMMITMENTS = "COMMITMENTS"
    const val TODAY_TRANSACTIONS = "TODAY_TRANSACTIONS"
    const val ADD_EXPENSE = "ADD_EXPENSE"
    const val ADD_INCOME = "ADD_INCOME"
    const val ADD_CARD = "ADD_CARD"
    const val BUDGET = "BUDGET"
    const val SCAN_RECEIPT = "SCAN_RECEIPT"
}

data class UpcomingDueWidgetRow(
    val name: String,
    val subtitle: String,
    val amount: Double,
    val dayOfMonth: Int,
    val isUrgent: Boolean
)

data class UpcomingDuesWidgetData(
    val rows: List<UpcomingDueWidgetRow>,
    val totalUpcomingAmount: Double,
    val totalUnpaidCount: Int,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class WidgetPriorityInsight(
    val kind: WidgetInsightKind,
    val title: String,
    val valueText: String,
    val progressPct: Int?,
    val isWarning: Boolean,
    val route: String
)

data class WidgetFinancialSnapshot(
    val availableBalance: Double,
    val bankBalance: Double,
    val cashBalance: Double,
    val bankCount: Int,
    val cashCount: Int,
    val todaySpent: Double,
    val todayCount: Int,
    val yesterdaySpent: Double = 0.0,
    val todayDeltaPct: Int? = null,
    val monthIncome: Double,
    val monthExpense: Double,
    val monthlyBudget: Double,
    val budgetRemaining: Double?,
    val budgetUsedPct: Int? = null,
    val upcomingDues: Double,
    val cardOutstanding: Double,
    val priorityInsight: WidgetPriorityInsight? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val isStale: Boolean = false
)

/**
 * Classifies widget bounds (in dp) into one of the three responsive widget layouts:
 * COMPACT (~2x2), MEDIUM (~4x2), or LARGE (~4x3 / 4x4+).
 */
fun classifyWidgetSize(widthDp: Int, heightDp: Int): WidgetSizeClass {
    return when {
        widthDp < 230 || heightDp < 155 -> WidgetSizeClass.COMPACT
        heightDp < 240 -> WidgetSizeClass.MEDIUM
        else -> WidgetSizeClass.LARGE
    }
}

/**
 * Formats an honest last-updated timestamp label without fabricating a live clock.
 */
fun formatWidgetUpdatedLabel(
    updatedAtMillis: Long,
    isStale: Boolean,
    formattedTime: String
): String {
    if (updatedAtMillis <= 0L || formattedTime.isBlank()) return "Tap to refresh"
    return if (isStale) "Stale · $formattedTime" else "Updated $formattedTime"
}

/**
 * Formats hero balance with exact decimals for normal figures and compact notation for huge totals
 * so values never truncate across narrow or dense screens.
 */
fun formatWidgetHeroMoney(amount: Double, currency: String, hideBalances: Boolean): String {
    if (hideBalances) return "$currency••••"
    if (abs(amount) >= 10_000_000.0) {
        return MoneyUtils.formatCompactMoney(amount, currency)
    }
    val (prefix, whole, frac) = MoneyUtils.formatBigParts(amount, currency)
    return "$prefix$whole$frac"
}

/**
 * Formats tile currency values compactly when large to avoid truncation inside 2-col/3-col cards.
 */
fun formatWidgetTileMoney(
    amount: Double,
    currency: String,
    hideBalances: Boolean,
    compactThreshold: Double = 10_000.0
): String {
    if (hideBalances) return "$currency••••"
    return MoneyUtils.displayMoney(
        amount = amount,
        currency = currency,
        hideBalances = false,
        compact = abs(amount) >= compactThreshold
    )
}

/**
 * Pure calculation helper for the Money Overview Widget.
 * Shares the exact same source-of-truth helpers as SpendScreen, DebtsScreen, and InsightsScreen:
 * - Bank + Cash split via MoneyUtils.splitBankAndCash
 * - Transfers are stored separately and never counted as income or expenses
 * - Upcoming dues computed via ExpenseUiState.recurringMonthSummary()
 * - Single-priority optional insight: Budget -> Next EMI -> Next Bill/Card -> Savings Goal
 */
fun computeWidgetFinancialSnapshot(
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    cards: List<CreditCardEntity>,
    loans: List<LoanEntity>,
    recurring: List<RecurringEntity>,
    prefs: AppPreferences,
    goals: List<SavingsGoalEntity> = emptyList(),
    todayYmd: String = MoneyUtils.todayYmd(),
    yesterdayYmd: String = MoneyUtils.yesterdayYmd(),
    yearMonth: Pair<Int, Int> = MoneyUtils.currentYearMonth(),
    nowMillis: Long = System.currentTimeMillis()
): WidgetFinancialSnapshot {
    val (cy, cm) = yearMonth
    val monthPrefix = MoneyUtils.yearMonthKey(cy, cm)
    val split = MoneyUtils.splitBankAndCash(accounts)
    val uniqueTxs = transactions.distinctBy { it.id }

    val todayExpenses = uniqueTxs.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) && it.date.trim().take(10) == todayYmd }
    val todaySpent = todayExpenses.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
    val todayCount = todayExpenses.size

    val yesterdaySpent = uniqueTxs
        .filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) && it.date.trim().take(10) == yesterdayYmd }
        .fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
    val todayDeltaPct = if (yesterdaySpent > 0.01 && todaySpent > 0.0) {
        MoneyUtils.pctChange(todaySpent, yesterdaySpent)?.roundToInt()
    } else null

    val monthSummary = FinancialAnalyticsEngine.summarizePeriod(
        transactions = uniqueTxs,
        transfers = emptyList(),
        accounts = accounts,
        startYmd = "$monthPrefix-01",
        endYmd = "$monthPrefix-31",
        loans = loans
    )
    val monthIncome = monthSummary.totalIncome
    val monthExpense = monthSummary.totalRealExpenses

    val budgetRemaining = if (prefs.monthlyBudget > 0.0) {
        MoneyUtils.subMoney(prefs.monthlyBudget, monthExpense)
    } else null
    val budgetUsedPct = if (prefs.monthlyBudget > 0.0) {
        ((monthExpense / prefs.monthlyBudget) * 100.0).roundToInt().coerceAtLeast(0)
    } else null

    val cardOutstanding = MoneyUtils.round2(cards.sumOf { it.outstanding.coerceAtLeast(0.0) })
    val recSummary = ExpenseUiState(
        viewYear = cy,
        viewMonth = cm,
        transactions = uniqueTxs,
        accounts = accounts,
        loans = loans,
        cards = cards,
        recurring = recurring,
        goals = goals,
        prefs = prefs
    ).recurringMonthSummary()

    val upcomingDues = MoneyUtils.round2(recSummary.upcomingAmount)
    val unpaidItems = recSummary.items
        .filter { !it.isPostedForMonth && !it.isSkippedForMonth }
        .sortedBy { it.dayOfMonth }

    val cur = prefs.currency
    val hide = prefs.hideBalances
    val priorityInsight = selectPriorityInsight(
        monthlyBudget = prefs.monthlyBudget,
        budgetRemaining = budgetRemaining,
        budgetUsedPct = budgetUsedPct,
        unpaidItems = unpaidItems,
        goals = goals,
        currency = cur,
        hideBalances = hide
    )

    return WidgetFinancialSnapshot(
        availableBalance = split.total,
        bankBalance = split.bankTotal,
        cashBalance = split.cashTotal,
        bankCount = split.bankCount,
        cashCount = split.cashCount,
        todaySpent = todaySpent,
        todayCount = todayCount,
        yesterdaySpent = yesterdaySpent,
        todayDeltaPct = todayDeltaPct,
        monthIncome = monthIncome,
        monthExpense = monthExpense,
        monthlyBudget = prefs.monthlyBudget,
        budgetRemaining = budgetRemaining,
        budgetUsedPct = budgetUsedPct,
        upcomingDues = upcomingDues,
        cardOutstanding = cardOutstanding,
        priorityInsight = priorityInsight,
        updatedAtMillis = nowMillis,
        isStale = false
    )
}

/**
 * Computes up to 4 prioritized upcoming commitments (EMIs, card dues, insurance renewals,
 * recurring bills) using the exact same `ExpenseUiState.recurringMonthSummary()` source of truth.
 */
fun computeUpcomingDuesWidgetData(
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    cards: List<CreditCardEntity>,
    loans: List<LoanEntity>,
    recurring: List<RecurringEntity>,
    insurances: List<com.example.data.InsuranceEntity>,
    prefs: AppPreferences,
    yearMonth: Pair<Int, Int> = MoneyUtils.currentYearMonth(),
    todayDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH),
    nowMillis: Long = System.currentTimeMillis()
): UpcomingDuesWidgetData {
    val (cy, cm) = yearMonth
    val recSummary = ExpenseUiState(
        viewYear = cy,
        viewMonth = cm,
        transactions = transactions.distinctBy { it.id },
        accounts = accounts,
        loans = loans,
        cards = cards,
        recurring = recurring,
        insurances = insurances,
        prefs = prefs
    ).recurringMonthSummary()

    val unpaid = recSummary.items
        .filter { !it.isPostedForMonth && !it.isSkippedForMonth && it.amount > 0.0 }
        .sortedWith(
            compareBy<com.example.ui.RecurringItemStatus> {
                val overdue = it.dayOfMonth < todayDay
                if (overdue) 0 else 1
            }.thenBy { it.dayOfMonth }
        )

    val rows = unpaid.take(4).map { item ->
        val kindTag = when (item.source) {
            RecurringItemSource.LOAN_EMI -> "EMI"
            RecurringItemSource.CREDIT_CARD -> "Card"
            RecurringItemSource.INSURANCE -> "Policy"
            RecurringItemSource.MANUAL -> "Bill"
        }
        val isSoon = item.dayOfMonth > todayDay && (item.isDueSoon || item.dayOfMonth - todayDay <= 3)
        val statusTag = when {
            item.dayOfMonth < todayDay -> "Overdue · Day ${item.dayOfMonth}"
            item.dayOfMonth == todayDay -> "Due Today"
            isSoon -> "Soon · Day ${item.dayOfMonth}"
            else -> "Day ${item.dayOfMonth}"
        }
        UpcomingDueWidgetRow(
            name = item.name,
            subtitle = "$kindTag · $statusTag",
            amount = MoneyUtils.round2(item.amount),
            dayOfMonth = item.dayOfMonth,
            isUrgent = item.dayOfMonth <= todayDay || isSoon
        )
    }

    val totalUpcoming = MoneyUtils.round2(unpaid.sumOf { it.amount })
    return UpcomingDuesWidgetData(
        rows = rows,
        totalUpcomingAmount = totalUpcoming,
        totalUnpaidCount = unpaid.size,
        updatedAtMillis = nowMillis
    )
}

private fun selectPriorityInsight(
    monthlyBudget: Double,
    budgetRemaining: Double?,
    budgetUsedPct: Int?,
    unpaidItems: List<com.example.ui.RecurringItemStatus>,
    goals: List<SavingsGoalEntity>,
    currency: String,
    hideBalances: Boolean
): WidgetPriorityInsight? {
    // Priority 1: Monthly Budget Progress
    if (monthlyBudget > 0.0 && budgetRemaining != null && budgetUsedPct != null) {
        val overBudget = budgetRemaining < 0.0
        val valueText = if (overBudget) {
            "Over ${formatWidgetTileMoney(abs(budgetRemaining), currency, hideBalances)}"
        } else {
            "${formatWidgetTileMoney(budgetRemaining, currency, hideBalances)} left"
        }
        return WidgetPriorityInsight(
            kind = WidgetInsightKind.BUDGET,
            title = "Monthly Budget · ${budgetUsedPct}%",
            valueText = valueText,
            progressPct = budgetUsedPct.coerceIn(0, 100),
            isWarning = overBudget || budgetUsedPct >= 85,
            route = WidgetRoute.BUDGET
        )
    }

    // Priority 2: Next Upcoming EMI
    val nextEmi = unpaidItems.firstOrNull { it.source == RecurringItemSource.LOAN_EMI }
    if (nextEmi != null) {
        return WidgetPriorityInsight(
            kind = WidgetInsightKind.NEXT_EMI,
            title = "Next EMI · ${nextEmi.name} · Day ${nextEmi.dayOfMonth}",
            valueText = formatWidgetTileMoney(nextEmi.amount, currency, hideBalances),
            progressPct = null,
            isWarning = nextEmi.isDueSoon || nextEmi.isPendingConfirmation,
            route = WidgetRoute.COMMITMENTS
        )
    }

    // Priority 3: Upcoming Bill / Credit Card Due
    val nextBill = unpaidItems.firstOrNull {
        it.source == RecurringItemSource.MANUAL || it.source == RecurringItemSource.CREDIT_CARD
    }
    if (nextBill != null) {
        return WidgetPriorityInsight(
            kind = WidgetInsightKind.NEXT_BILL,
            title = "Upcoming · ${nextBill.name} · Day ${nextBill.dayOfMonth}",
            valueText = formatWidgetTileMoney(nextBill.amount, currency, hideBalances),
            progressPct = null,
            isWarning = nextBill.isDueSoon || nextBill.isPendingConfirmation,
            route = WidgetRoute.COMMITMENTS
        )
    }

    // Priority 4: Active Savings Goal Progress
    val activeGoal = goals.firstOrNull { it.targetAmount > 0.0 && it.savedAmount < it.targetAmount }
        ?: goals.firstOrNull { it.targetAmount > 0.0 }
    if (activeGoal != null) {
        val pct = ((activeGoal.savedAmount / activeGoal.targetAmount) * 100.0).roundToInt().coerceIn(0, 100)
        return WidgetPriorityInsight(
            kind = WidgetInsightKind.SAVINGS_GOAL,
            title = "Goal · ${activeGoal.name} · $pct%",
            valueText = formatWidgetTileMoney(activeGoal.savedAmount, currency, hideBalances),
            progressPct = pct,
            isWarning = false,
            route = WidgetRoute.REPORTS_EXPENSE
        )
    }

    return null
}

/**
 * Local-only last-known snapshot cache so transient DB read failures show sensible last-known
 * figures with an explicit "Stale" indicator rather than fabricated numbers or empty zeros.
 */
object WidgetSnapshotCache {
    private const val PREF_NAME = "money_overview_widget_cache"

    fun save(context: Context, snapshot: WidgetFinancialSnapshot) {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean("has_cache", true)
            .putString("avail", snapshot.availableBalance.toString())
            .putString("bank", snapshot.bankBalance.toString())
            .putString("cash", snapshot.cashBalance.toString())
            .putInt("bank_cnt", snapshot.bankCount)
            .putInt("cash_cnt", snapshot.cashCount)
            .putString("today", snapshot.todaySpent.toString())
            .putInt("today_cnt", snapshot.todayCount)
            .putString("m_in", snapshot.monthIncome.toString())
            .putString("m_out", snapshot.monthExpense.toString())
            .putString("budget", snapshot.monthlyBudget.toString())
            .putString("dues", snapshot.upcomingDues.toString())
            .putString("cards", snapshot.cardOutstanding.toString())
            .putLong("updated_at", snapshot.updatedAtMillis)
            .apply()
    }

    fun loadStaleFallback(context: Context): WidgetFinancialSnapshot? {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (!sp.getBoolean("has_cache", false)) return null
        val budget = sp.getString("budget", "0.0")?.toDoubleOrNull() ?: 0.0
        val monthOut = sp.getString("m_out", "0.0")?.toDoubleOrNull() ?: 0.0
        return WidgetFinancialSnapshot(
            availableBalance = sp.getString("avail", "0.0")?.toDoubleOrNull() ?: 0.0,
            bankBalance = sp.getString("bank", "0.0")?.toDoubleOrNull() ?: 0.0,
            cashBalance = sp.getString("cash", "0.0")?.toDoubleOrNull() ?: 0.0,
            bankCount = sp.getInt("bank_cnt", 0),
            cashCount = sp.getInt("cash_cnt", 0),
            todaySpent = sp.getString("today", "0.0")?.toDoubleOrNull() ?: 0.0,
            todayCount = sp.getInt("today_cnt", 0),
            monthIncome = sp.getString("m_in", "0.0")?.toDoubleOrNull() ?: 0.0,
            monthExpense = monthOut,
            monthlyBudget = budget,
            budgetRemaining = if (budget > 0.0) MoneyUtils.subMoney(budget, monthOut) else null,
            budgetUsedPct = if (budget > 0.0) ((monthOut / budget) * 100.0).roundToInt() else null,
            upcomingDues = sp.getString("dues", "0.0")?.toDoubleOrNull() ?: 0.0,
            cardOutstanding = sp.getString("cards", "0.0")?.toDoubleOrNull() ?: 0.0,
            priorityInsight = null,
            updatedAtMillis = sp.getLong("updated_at", 0L),
            isStale = true
        )
    }
}

/**
 * Schedules a single Play-policy-compliant, battery-friendly inexact alarm at local midnight (+2m)
 * so Today's Spending and monthly figures automatically roll over on a new day without excessive jobs.
 */
object WidgetRefreshScheduler {
    private const val MIDNIGHT_REQUEST_CODE = 8741

    fun scheduleMidnightRollover(context: Context) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val nextMidnight = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 2)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val pi = midnightPendingIntent(appCtx)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC, nextMidnight.timeInMillis, pi)
            } else {
                am.set(AlarmManager.RTC, nextMidnight.timeInMillis, pi)
            }
        } catch (_: SecurityException) {
            // Respect OS alarm restrictions gracefully
        }
    }

    fun cancelMidnightRollover(context: Context) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(midnightPendingIntent(appCtx))
    }

    private fun midnightPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).apply {
            setPackage(context.packageName)
            action = TodaySpendWidgetProvider.ACTION_MIDNIGHT_REFRESH
        }
        return PendingIntent.getBroadcast(
            context,
            MIDNIGHT_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
