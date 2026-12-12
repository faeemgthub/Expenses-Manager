package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class WidgetFinancialSnapshot(
    val availableBalance: Double,
    val bankBalance: Double,
    val cashBalance: Double,
    val bankCount: Int,
    val cashCount: Int,
    val todaySpent: Double,
    val todayCount: Int,
    val monthIncome: Double,
    val monthExpense: Double,
    val monthlyBudget: Double,
    val budgetRemaining: Double?,
    val upcomingDues: Double,
    val cardOutstanding: Double
)

/**
 * Pure calculation helper for the Home Screen Widget so widget numbers are guaranteed
 * to match the in-app Home and Accounts dashboards and remain unit-testable.
 */
fun computeWidgetFinancialSnapshot(
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    cards: List<CreditCardEntity>,
    loans: List<LoanEntity>,
    recurring: List<RecurringEntity>,
    prefs: AppPreferences,
    todayYmd: String = MoneyUtils.todayYmd(),
    yearMonth: Pair<Int, Int> = MoneyUtils.currentYearMonth()
): WidgetFinancialSnapshot {
    val (cy, cm) = yearMonth
    val monthPrefix = MoneyUtils.yearMonthKey(cy, cm)
    val split = MoneyUtils.splitBankAndCash(accounts)

    val todayExpenses = transactions.filter { !it.isIncome && it.date.trim().take(10) == todayYmd }
    val todaySpent = MoneyUtils.round2(todayExpenses.sumOf { it.amount })
    val todayCount = todayExpenses.size

    val monthTxs = transactions.filter { it.date.trim().startsWith(monthPrefix) }
    val monthIncome = MoneyUtils.round2(monthTxs.filter { it.isIncome }.sumOf { it.amount })
    val monthExpense = MoneyUtils.round2(monthTxs.filter { !it.isIncome }.sumOf { it.amount })

    val budgetRemaining = if (prefs.monthlyBudget > 0.0) {
        MoneyUtils.subMoney(prefs.monthlyBudget, monthExpense)
    } else null

    val cardOutstanding = MoneyUtils.round2(cards.sumOf { it.outstanding.coerceAtLeast(0.0) })
    val recSummary = ExpenseUiState(
        viewYear = cy,
        viewMonth = cm,
        transactions = transactions,
        accounts = accounts,
        loans = loans,
        cards = cards,
        recurring = recurring,
        prefs = prefs
    ).recurringMonthSummary()

    return WidgetFinancialSnapshot(
        availableBalance = split.total,
        bankBalance = split.bankTotal,
        cashBalance = split.cashTotal,
        bankCount = split.bankCount,
        cashCount = split.cashCount,
        todaySpent = todaySpent,
        todayCount = todayCount,
        monthIncome = monthIncome,
        monthExpense = monthExpense,
        monthlyBudget = prefs.monthlyBudget,
        budgetRemaining = budgetRemaining,
        upcomingDues = MoneyUtils.round2(recSummary.upcomingAmount),
        cardOutstanding = cardOutstanding
    )
}

/**
 * Live-synced Home screen widget showing Available Balance, Bank & Cash breakdown,
 * Today's Spending, Monthly Income & Expenses, Budget Remaining / Upcoming Dues,
 * and 1-tap quick-add buttons for Expense, Income, and Card spend.
 */
class TodaySpendWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                renderWidgets(appCtx, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, TodaySpendWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                onUpdate(context, mgr, ids)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.example.widget.ACTION_REFRESH_WIDGET"
        const val EXTRA_QUICK_ADD_MODE = "com.example.EXTRA_QUICK_ADD_MODE"

        private val COLOR_PRIMARY_TEXT = Color.parseColor("#F5F0EA")
        private val COLOR_INCOME = Color.parseColor("#36C98B")
        private val COLOR_EXPENSE = Color.parseColor("#F07878")
        private val COLOR_WARNING = Color.parseColor("#E9B44C")

        fun updateAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, TodaySpendWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                renderWidgets(appCtx, mgr, ids)
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = AppWidgetManager.getInstance(context)
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, TodaySpendWidgetProvider::class.java)
            return try {
                mgr.requestPinAppWidget(provider, null, null)
            } catch (_: Exception) {
                false
            }
        }

        private suspend fun renderWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val db = ExpenseDatabase.getInstance(context)
            val dao = db.expenseDao()
            val prefs = PreferencesRepository(context).getSnapshot()
            val snapshot = computeWidgetFinancialSnapshot(
                accounts = dao.getAllAccounts(),
                transactions = dao.getAllTransactions(),
                cards = dao.getAllCards(),
                loans = dao.getAllLoans(),
                recurring = dao.getAllRecurring(),
                prefs = prefs
            )

            val cur = prefs.currency
            val hide = prefs.hideBalances
            val balLabel = MoneyUtils.displayMoney(snapshot.availableBalance, cur, hide)
            val todayLabel = MoneyUtils.displayMoney(snapshot.todaySpent, cur, hide, compact = abs(snapshot.todaySpent) >= 100_000.0)
            val bankLabel = MoneyUtils.displayMoney(snapshot.bankBalance, cur, hide, compact = abs(snapshot.bankBalance) >= 1_000_000.0)
            val cashLabel = MoneyUtils.displayMoney(snapshot.cashBalance, cur, hide, compact = abs(snapshot.cashBalance) >= 1_000_000.0)
            val monthInLabel = "+" + MoneyUtils.displayMoney(snapshot.monthIncome, cur, hide, compact = abs(snapshot.monthIncome) >= 100_000.0)
            val monthOutLabel = "-" + MoneyUtils.displayMoney(snapshot.monthExpense, cur, hide, compact = abs(snapshot.monthExpense) >= 100_000.0)

            val thirdKpiLabel: String
            val thirdKpiValue: String
            val thirdKpiColor: Int
            if (snapshot.budgetRemaining != null) {
                if (snapshot.budgetRemaining >= 0.0) {
                    thirdKpiLabel = "Budget Left"
                    thirdKpiValue = MoneyUtils.displayMoney(snapshot.budgetRemaining, cur, hide, compact = abs(snapshot.budgetRemaining) >= 100_000.0)
                    thirdKpiColor = COLOR_INCOME
                } else {
                    thirdKpiLabel = "Over Budget"
                    thirdKpiValue = MoneyUtils.displayMoney(abs(snapshot.budgetRemaining), cur, hide, compact = abs(snapshot.budgetRemaining) >= 100_000.0)
                    thirdKpiColor = COLOR_EXPENSE
                }
            } else {
                thirdKpiLabel = "Dues Left"
                thirdKpiValue = MoneyUtils.displayMoney(snapshot.upcomingDues, cur, hide, compact = abs(snapshot.upcomingDues) >= 100_000.0)
                thirdKpiColor = if (snapshot.upcomingDues > 0.0) COLOR_WARNING else COLOR_INCOME
            }

            val parts = mutableListOf<String>()
            if (snapshot.upcomingDues > 0.0) {
                parts.add("Dues ${MoneyUtils.displayMoney(snapshot.upcomingDues, cur, hide, compact = true)}")
            }
            if (snapshot.cardOutstanding > 0.0) {
                parts.add("Cards ${MoneyUtils.displayMoney(snapshot.cardOutstanding, cur, hide, compact = true)}")
            }
            parts.add("${snapshot.todayCount} ${if (snapshot.todayCount == 1) "entry" else "entries"} today")
            val footerSummary = parts.joinToString(" · ")

            val syncTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_today_spend)
                views.setTextViewText(R.id.widget_refresh_btn, "↻ $syncTime")
                views.setTextViewText(R.id.widget_balance_amount, balLabel)
                views.setTextColor(
                    R.id.widget_balance_amount,
                    if (snapshot.availableBalance < 0.0) COLOR_EXPENSE else COLOR_PRIMARY_TEXT
                )
                views.setTextViewText(R.id.widget_today_amount, todayLabel)

                views.setTextViewText(
                    R.id.widget_bank_label,
                    if (snapshot.bankCount > 1) "Bank (${snapshot.bankCount})" else "Bank"
                )
                views.setTextViewText(R.id.widget_bank_amount, bankLabel)
                views.setTextColor(
                    R.id.widget_bank_amount,
                    if (snapshot.bankBalance < 0.0) COLOR_EXPENSE else COLOR_PRIMARY_TEXT
                )

                views.setTextViewText(
                    R.id.widget_cash_label,
                    if (snapshot.cashCount > 1) "Cash (${snapshot.cashCount})" else "Cash"
                )
                views.setTextViewText(R.id.widget_cash_amount, cashLabel)
                views.setTextColor(
                    R.id.widget_cash_amount,
                    if (snapshot.cashBalance < 0.0) COLOR_EXPENSE else COLOR_INCOME
                )

                views.setTextViewText(R.id.widget_month_income, monthInLabel)
                views.setTextViewText(R.id.widget_month_expense, monthOutLabel)
                views.setTextViewText(R.id.widget_third_kpi_label, thirdKpiLabel)
                views.setTextViewText(R.id.widget_third_kpi_value, thirdKpiValue)
                views.setTextColor(R.id.widget_third_kpi_value, thirdKpiColor)
                views.setTextViewText(R.id.widget_subtitle, footerSummary)

                views.setOnClickPendingIntent(R.id.widget_root, launchAppIntent(context, null, 100 + widgetId))
                views.setOnClickPendingIntent(R.id.widget_add_expense, launchAppIntent(context, "EXPENSE", 200 + widgetId))
                views.setOnClickPendingIntent(R.id.widget_add_income, launchAppIntent(context, "INCOME", 300 + widgetId))
                views.setOnClickPendingIntent(R.id.widget_add_card, launchAppIntent(context, "CARD", 400 + widgetId))

                val refreshIntent = Intent(context, TodaySpendWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH_WIDGET
                }
                val refreshPi = PendingIntent.getBroadcast(
                    context,
                    500 + widgetId,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun launchAppIntent(context: Context, mode: String?, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                if (mode != null) putExtra(EXTRA_QUICK_ADD_MODE, mode)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
