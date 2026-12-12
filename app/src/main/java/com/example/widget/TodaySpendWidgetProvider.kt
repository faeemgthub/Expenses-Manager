package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppPreferences
import com.example.data.ExpenseDatabase
import com.example.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.abs

/**
 * Interactive, responsive Money Overview Home Screen Widget.
 * Supports Compact (~2x2), Medium (~4x2), and Large (~4x3 / 4x4+) layouts,
 * real-time sync with Room + DataStore, light & dark themes, balance hide/show privacy toggle,
 * manual refresh with real timestamp, and deep-linked click actions.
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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                renderWidgets(appCtx, appWidgetManager, intArrayOf(appWidgetId))
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshScheduler.scheduleMidnightRollover(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefreshScheduler.cancelMidnightRollover(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        when (intent.action) {
            ACTION_REFRESH_WIDGET -> {
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, TodaySpendWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    onUpdate(appCtx, mgr, ids)
                }
            }
            ACTION_MIDNIGHT_REFRESH -> {
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, TodaySpendWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    WidgetRefreshScheduler.scheduleMidnightRollover(appCtx)
                    onUpdate(appCtx, mgr, ids)
                }
            }
            ACTION_TOGGLE_HIDE_BALANCES -> {
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val prefsRepo = PreferencesRepository(appCtx)
                        val cur = prefsRepo.getSnapshot()
                        prefsRepo.setHideBalances(!cur.hideBalances)
                        val mgr = AppWidgetManager.getInstance(appCtx)
                        val ids = mgr.getAppWidgetIds(ComponentName(appCtx, TodaySpendWidgetProvider::class.java))
                        if (ids.isNotEmpty()) {
                            renderWidgets(appCtx, mgr, ids)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.example.widget.ACTION_REFRESH_WIDGET"
        const val ACTION_TOGGLE_HIDE_BALANCES = "com.example.widget.ACTION_TOGGLE_HIDE_BALANCES"
        const val ACTION_MIDNIGHT_REFRESH = "com.example.widget.ACTION_MIDNIGHT_REFRESH"

        const val EXTRA_QUICK_ADD_MODE = "com.example.EXTRA_QUICK_ADD_MODE"
        const val EXTRA_WIDGET_ROUTE = "com.example.EXTRA_WIDGET_ROUTE"

        private const val ACTION_CODE_HOME = 1
        private const val ACTION_CODE_BANK = 2
        private const val ACTION_CODE_CASH = 3
        private const val ACTION_CODE_INCOME_REPORT = 4
        private const val ACTION_CODE_EXPENSE_REPORT = 5
        private const val ACTION_CODE_COMMITMENTS = 6
        private const val ACTION_CODE_TODAY = 7
        private const val ACTION_CODE_ADD_EXPENSE = 8
        private const val ACTION_CODE_ADD_INCOME = 9
        private const val ACTION_CODE_ADD_CARD = 10
        private const val ACTION_CODE_INSIGHT = 11
        private const val ACTION_CODE_REFRESH = 12
        private const val ACTION_CODE_HIDE = 13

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

        internal suspend fun renderWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val prefs = try {
                PreferencesRepository(context).getSnapshot()
            } catch (_: Exception) {
                AppPreferences()
            }

            val snapshot = try {
                val dao = ExpenseDatabase.getInstance(context).expenseDao()
                val fresh = computeWidgetFinancialSnapshot(
                    accounts = dao.getAllAccounts(),
                    transactions = dao.getAllTransactions(),
                    cards = dao.getAllCards(),
                    loans = dao.getAllLoans(),
                    recurring = dao.getAllRecurring(),
                    goals = dao.getAllGoals(),
                    prefs = prefs
                )
                WidgetSnapshotCache.save(context, fresh)
                fresh
            } catch (_: Exception) {
                WidgetSnapshotCache.loadStaleFallback(context) ?: WidgetFinancialSnapshot(
                    availableBalance = 0.0,
                    bankBalance = 0.0,
                    cashBalance = 0.0,
                    bankCount = 0,
                    cashCount = 0,
                    todaySpent = 0.0,
                    todayCount = 0,
                    monthIncome = 0.0,
                    monthExpense = 0.0,
                    monthlyBudget = prefs.monthlyBudget,
                    budgetRemaining = null,
                    upcomingDues = 0.0,
                    cardOutstanding = 0.0,
                    updatedAtMillis = 0L,
                    isStale = true
                )
            }

            for (widgetId in appWidgetIds) {
                val views = buildResponsiveRemoteViews(context, appWidgetManager, widgetId, snapshot, prefs)
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        internal fun buildResponsiveRemoteViews(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
            snapshot: WidgetFinancialSnapshot,
            prefs: AppPreferences
        ): RemoteViews {
            val compact = buildCompactViews(context, widgetId, snapshot, prefs)
            val medium = buildMediumViews(context, widgetId, snapshot, prefs)
            val large = buildLargeViews(context, widgetId, snapshot, prefs)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val sizeMap = mapOf(
                    SizeF(110f, 110f) to compact,
                    SizeF(230f, 155f) to medium,
                    SizeF(230f, 240f) to large
                )
                return RemoteViews(sizeMap)
            }

            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 250)
            return when (classifyWidgetSize(minWidth, minHeight)) {
                WidgetSizeClass.COMPACT -> compact
                WidgetSizeClass.MEDIUM -> medium
                WidgetSizeClass.LARGE -> large
            }
        }

        internal fun buildCompactViews(
            context: Context,
            widgetId: Int,
            snapshot: WidgetFinancialSnapshot,
            prefs: AppPreferences
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_money_compact)
            val cur = prefs.currency
            val hide = prefs.hideBalances
            val textPrimary = ContextCompat.getColor(context, R.color.widget_text_primary)
            val expenseColor = ContextCompat.getColor(context, R.color.widget_expense)

            views.setTextViewText(R.id.widget_balance_amount, formatWidgetTileMoney(snapshot.availableBalance, cur, hide, compactThreshold = 1_000_000.0))
            views.setTextColor(R.id.widget_balance_amount, if (snapshot.availableBalance < 0.0) expenseColor else textPrimary)
            views.setTextViewText(R.id.widget_updated_label, updatedLabelFor(context, snapshot))
            views.setTextViewText(R.id.widget_today_amount, formatWidgetTileMoney(snapshot.todaySpent, cur, hide, compactThreshold = 100_000.0))
            views.setImageViewResource(R.id.widget_hide_btn, if (hide) R.drawable.ic_widget_eye_off else R.drawable.ic_widget_eye)

            views.setOnClickPendingIntent(R.id.widget_root, launchRouteIntent(context, WidgetRoute.HOME, widgetId, ACTION_CODE_HOME))
            views.setOnClickPendingIntent(R.id.widget_balance_section, launchRouteIntent(context, WidgetRoute.HOME, widgetId, ACTION_CODE_HOME))
            views.setOnClickPendingIntent(R.id.widget_today_section, launchRouteIntent(context, WidgetRoute.TODAY_TRANSACTIONS, widgetId, ACTION_CODE_TODAY))
            views.setOnClickPendingIntent(R.id.widget_add_expense, launchRouteIntent(context, WidgetRoute.ADD_EXPENSE, widgetId, ACTION_CODE_ADD_EXPENSE, quickAddMode = "EXPENSE"))
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, broadcastActionIntent(context, ACTION_REFRESH_WIDGET, widgetId, ACTION_CODE_REFRESH))
            views.setOnClickPendingIntent(R.id.widget_hide_btn, broadcastActionIntent(context, ACTION_TOGGLE_HIDE_BALANCES, widgetId, ACTION_CODE_HIDE))
            return views
        }

        internal fun buildMediumViews(
            context: Context,
            widgetId: Int,
            snapshot: WidgetFinancialSnapshot,
            prefs: AppPreferences
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_money_medium)
            val cur = prefs.currency
            val hide = prefs.hideBalances
            val textPrimary = ContextCompat.getColor(context, R.color.widget_text_primary)
            val incomeColor = ContextCompat.getColor(context, R.color.widget_income)
            val expenseColor = ContextCompat.getColor(context, R.color.widget_expense)

            views.setTextViewText(R.id.widget_updated_label, updatedLabelFor(context, snapshot))
            views.setImageViewResource(R.id.widget_hide_btn, if (hide) R.drawable.ic_widget_eye_off else R.drawable.ic_widget_eye)

            views.setTextViewText(R.id.widget_balance_amount, formatWidgetHeroMoney(snapshot.availableBalance, cur, hide))
            views.setTextColor(R.id.widget_balance_amount, if (snapshot.availableBalance < 0.0) expenseColor else textPrimary)
            views.setTextViewText(R.id.widget_today_amount, formatWidgetTileMoney(snapshot.todaySpent, cur, hide, compactThreshold = 100_000.0))

            views.setTextViewText(R.id.widget_bank_label, if (snapshot.bankCount > 1) "Bank (${snapshot.bankCount})" else "Bank")
            views.setTextViewText(R.id.widget_bank_amount, formatWidgetTileMoney(snapshot.bankBalance, cur, hide, compactThreshold = 1_000_000.0))
            views.setTextColor(R.id.widget_bank_amount, if (snapshot.bankBalance < 0.0) expenseColor else textPrimary)

            views.setTextViewText(R.id.widget_cash_label, if (snapshot.cashCount > 1) "Cash (${snapshot.cashCount})" else "Cash")
            views.setTextViewText(R.id.widget_cash_amount, formatWidgetTileMoney(snapshot.cashBalance, cur, hide, compactThreshold = 1_000_000.0))
            views.setTextColor(R.id.widget_cash_amount, if (snapshot.cashBalance < 0.0) expenseColor else incomeColor)

            views.setTextViewText(R.id.widget_month_income, formatWidgetTileMoney(snapshot.monthIncome, cur, hide))
            views.setTextViewText(R.id.widget_month_expense, formatWidgetTileMoney(snapshot.monthExpense, cur, hide))

            views.setOnClickPendingIntent(R.id.widget_root, launchRouteIntent(context, WidgetRoute.HOME, widgetId, ACTION_CODE_HOME))
            views.setOnClickPendingIntent(R.id.widget_balance_amount, launchRouteIntent(context, WidgetRoute.HOME, widgetId, ACTION_CODE_HOME))
            views.setOnClickPendingIntent(R.id.widget_bank_card, launchRouteIntent(context, WidgetRoute.ACCOUNTS_BANK, widgetId, ACTION_CODE_BANK))
            views.setOnClickPendingIntent(R.id.widget_cash_card, launchRouteIntent(context, WidgetRoute.ACCOUNTS_CASH, widgetId, ACTION_CODE_CASH))
            views.setOnClickPendingIntent(R.id.widget_income_card, launchRouteIntent(context, WidgetRoute.REPORTS_INCOME, widgetId, ACTION_CODE_INCOME_REPORT))
            views.setOnClickPendingIntent(R.id.widget_expense_card, launchRouteIntent(context, WidgetRoute.REPORTS_EXPENSE, widgetId, ACTION_CODE_EXPENSE_REPORT))
            views.setOnClickPendingIntent(R.id.widget_today_section, launchRouteIntent(context, WidgetRoute.TODAY_TRANSACTIONS, widgetId, ACTION_CODE_TODAY))
            views.setOnClickPendingIntent(R.id.widget_add_expense, launchRouteIntent(context, WidgetRoute.ADD_EXPENSE, widgetId, ACTION_CODE_ADD_EXPENSE, quickAddMode = "EXPENSE"))
            views.setOnClickPendingIntent(R.id.widget_add_income, launchRouteIntent(context, WidgetRoute.ADD_INCOME, widgetId, ACTION_CODE_ADD_INCOME, quickAddMode = "INCOME"))
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, broadcastActionIntent(context, ACTION_REFRESH_WIDGET, widgetId, ACTION_CODE_REFRESH))
            views.setOnClickPendingIntent(R.id.widget_hide_btn, broadcastActionIntent(context, ACTION_TOGGLE_HIDE_BALANCES, widgetId, ACTION_CODE_HIDE))
            return views
        }

        internal fun buildLargeViews(
            context: Context,
            widgetId: Int,
            snapshot: WidgetFinancialSnapshot,
            prefs: AppPreferences
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_today_spend)
            val cur = prefs.currency
            val hide = prefs.hideBalances
            val textPrimary = ContextCompat.getColor(context, R.color.widget_text_primary)
            val incomeColor = ContextCompat.getColor(context, R.color.widget_income)
            val expenseColor = ContextCompat.getColor(context, R.color.widget_expense)
            val warningColor = ContextCompat.getColor(context, R.color.widget_warning)
            val accentColor = ContextCompat.getColor(context, R.color.widget_accent)

            // A. Header & Hero Balance
            views.setTextViewText(R.id.widget_updated_label, updatedLabelFor(context, snapshot))
            views.setImageViewResource(R.id.widget_hide_btn, if (hide) R.drawable.ic_widget_eye_off else R.drawable.ic_widget_eye)
            views.setTextViewText(R.id.widget_balance_amount, formatWidgetHeroMoney(snapshot.availableBalance, cur, hide))
            views.setTextColor(R.id.widget_balance_amount, if (snapshot.availableBalance < 0.0) expenseColor else textPrimary)

            // B. Bank & Cash Accounts
            views.setTextViewText(R.id.widget_bank_label, if (snapshot.bankCount > 1) "Bank (${snapshot.bankCount})" else "Bank")
            views.setTextViewText(R.id.widget_bank_amount, formatWidgetTileMoney(snapshot.bankBalance, cur, hide, compactThreshold = 1_000_000.0))
            views.setTextColor(R.id.widget_bank_amount, if (snapshot.bankBalance < 0.0) expenseColor else textPrimary)

            views.setTextViewText(R.id.widget_cash_label, if (snapshot.cashCount > 1) "Cash (${snapshot.cashCount})" else "Cash")
            views.setTextViewText(R.id.widget_cash_amount, formatWidgetTileMoney(snapshot.cashBalance, cur, hide, compactThreshold = 1_000_000.0))
            views.setTextColor(R.id.widget_cash_amount, if (snapshot.cashBalance < 0.0) expenseColor else incomeColor)

            // C. Monthly Income, Expenses, Upcoming Dues
            views.setTextViewText(R.id.widget_month_income, formatWidgetTileMoney(snapshot.monthIncome, cur, hide))
            views.setTextViewText(R.id.widget_month_expense, formatWidgetTileMoney(snapshot.monthExpense, cur, hide))
            views.setTextViewText(R.id.widget_upcoming_dues, formatWidgetTileMoney(snapshot.upcomingDues, cur, hide))
            views.setTextColor(R.id.widget_upcoming_dues, if (snapshot.upcomingDues > 0.0) warningColor else incomeColor)

            // D. Today's Spending Section
            views.setTextViewText(R.id.widget_today_amount, formatWidgetTileMoney(snapshot.todaySpent, cur, hide, compactThreshold = 100_000.0))
            val txLabel = "${snapshot.todayCount} ${if (snapshot.todayCount == 1) "transaction" else "transactions"}"
            views.setTextViewText(R.id.widget_today_count_pill, txLabel)

            val deltaPct = snapshot.todayDeltaPct
            if (!hide && deltaPct != null) {
                val arrow = if (deltaPct > 0) "↑" else if (deltaPct < 0) "↓" else "•"
                views.setTextViewText(R.id.widget_today_delta, "$arrow ${abs(deltaPct)}% vs yest.")
                views.setTextColor(R.id.widget_today_delta, if (deltaPct > 0) expenseColor else incomeColor)
                views.setViewVisibility(R.id.widget_today_delta, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_today_delta, View.GONE)
            }

            // Optional Single-Priority Insight Section
            val insight = snapshot.priorityInsight
            if (insight != null) {
                views.setViewVisibility(R.id.widget_insight_section, View.VISIBLE)
                views.setTextViewText(R.id.widget_insight_title, insight.title)
                views.setTextViewText(R.id.widget_insight_value, insight.valueText)
                views.setTextColor(
                    R.id.widget_insight_value,
                    when {
                        insight.isWarning -> if (insight.kind == WidgetInsightKind.BUDGET && (snapshot.budgetRemaining ?: 0.0) < 0.0) expenseColor else warningColor
                        insight.kind == WidgetInsightKind.SAVINGS_GOAL -> incomeColor
                        else -> accentColor
                    }
                )
                if (insight.progressPct != null) {
                    views.setViewVisibility(R.id.widget_insight_progress, View.VISIBLE)
                    views.setProgressBar(R.id.widget_insight_progress, 100, insight.progressPct, false)
                } else {
                    views.setViewVisibility(R.id.widget_insight_progress, View.GONE)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_insight_section,
                    launchRouteIntent(context, insight.route, widgetId, ACTION_CODE_INSIGHT)
                )
            } else {
                views.setViewVisibility(R.id.widget_insight_section, View.GONE)
            }

            // Click Interactions (unique PendingIntents per widgetId & action)
            views.setOnClickPendingIntent(R.id.widget_root, launchRouteIntent(context, WidgetRoute.HOME, widgetId, ACTION_CODE_HOME))
            views.setOnClickPendingIntent(R.id.widget_balance_section, launchRouteIntent(context, WidgetRoute.HOME, widgetId, ACTION_CODE_HOME))
            views.setOnClickPendingIntent(R.id.widget_bank_card, launchRouteIntent(context, WidgetRoute.ACCOUNTS_BANK, widgetId, ACTION_CODE_BANK))
            views.setOnClickPendingIntent(R.id.widget_cash_card, launchRouteIntent(context, WidgetRoute.ACCOUNTS_CASH, widgetId, ACTION_CODE_CASH))
            views.setOnClickPendingIntent(R.id.widget_income_card, launchRouteIntent(context, WidgetRoute.REPORTS_INCOME, widgetId, ACTION_CODE_INCOME_REPORT))
            views.setOnClickPendingIntent(R.id.widget_expense_card, launchRouteIntent(context, WidgetRoute.REPORTS_EXPENSE, widgetId, ACTION_CODE_EXPENSE_REPORT))
            views.setOnClickPendingIntent(R.id.widget_dues_card, launchRouteIntent(context, WidgetRoute.COMMITMENTS, widgetId, ACTION_CODE_COMMITMENTS))
            views.setOnClickPendingIntent(R.id.widget_today_section, launchRouteIntent(context, WidgetRoute.TODAY_TRANSACTIONS, widgetId, ACTION_CODE_TODAY))

            // E. Quick Actions
            views.setOnClickPendingIntent(R.id.widget_add_expense, launchRouteIntent(context, WidgetRoute.ADD_EXPENSE, widgetId, ACTION_CODE_ADD_EXPENSE, quickAddMode = "EXPENSE"))
            views.setOnClickPendingIntent(R.id.widget_add_income, launchRouteIntent(context, WidgetRoute.ADD_INCOME, widgetId, ACTION_CODE_ADD_INCOME, quickAddMode = "INCOME"))
            views.setOnClickPendingIntent(R.id.widget_add_card, launchRouteIntent(context, WidgetRoute.ADD_CARD, widgetId, ACTION_CODE_ADD_CARD))

            // Controls: Manual Refresh & Balance Privacy Toggle
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, broadcastActionIntent(context, ACTION_REFRESH_WIDGET, widgetId, ACTION_CODE_REFRESH))
            views.setOnClickPendingIntent(R.id.widget_hide_btn, broadcastActionIntent(context, ACTION_TOGGLE_HIDE_BALANCES, widgetId, ACTION_CODE_HIDE))
            return views
        }

        private fun updatedLabelFor(context: Context, snapshot: WidgetFinancialSnapshot): String {
            val formattedTime = if (snapshot.updatedAtMillis > 0L) {
                DateFormat.getTimeFormat(context).format(Date(snapshot.updatedAtMillis))
            } else ""
            return formatWidgetUpdatedLabel(
                updatedAtMillis = snapshot.updatedAtMillis,
                isStale = snapshot.isStale,
                formattedTime = formattedTime
            )
        }

        internal fun uniqueRequestCode(widgetId: Int, actionCode: Int): Int {
            return (widgetId and 0xFFFF) * 100 + actionCode
        }

        private fun launchRouteIntent(
            context: Context,
            route: String,
            widgetId: Int,
            actionCode: Int,
            quickAddMode: String? = null
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.example.widget.OPEN_$route"
                data = Uri.parse("expensemanager://widget/$widgetId/$route")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_WIDGET_ROUTE, route)
                if (quickAddMode != null) putExtra(EXTRA_QUICK_ADD_MODE, quickAddMode)
            }
            return PendingIntent.getActivity(
                context,
                uniqueRequestCode(widgetId, actionCode),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun broadcastActionIntent(
            context: Context,
            actionName: String,
            widgetId: Int,
            actionCode: Int
        ): PendingIntent {
            val intent = Intent(context, TodaySpendWidgetProvider::class.java).apply {
                action = actionName
                data = Uri.parse("expensemanager://widget-action/$widgetId/$actionName")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            return PendingIntent.getBroadcast(
                context,
                uniqueRequestCode(widgetId, actionCode),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
