package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.ExpenseDatabase
import com.example.data.PreferencesRepository
import com.example.domain.MoneyUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Home screen widget showing today's spending, today's entry count, monthly spend context,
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
            val prefs = PreferencesRepository(context).getSnapshot()
            val allTx = db.expenseDao().getAllTransactions()
            val allAccounts = db.expenseDao().getAllAccounts()
            val today = MoneyUtils.todayYmd()
            val (cy, cm) = MoneyUtils.currentYearMonth()
            val monthPrefix = MoneyUtils.yearMonthKey(cy, cm)

            val todayExpenses = allTx.filter { !it.isIncome && it.date == today }
            val todaySpent = todayExpenses.sumOf { it.amount }
            val todayCount = todayExpenses.size
            val monthSpent = allTx.filter { !it.isIncome && it.date.startsWith(monthPrefix) }.sumOf { it.amount }
            val availBalance = allAccounts.sumOf { it.balance }

            val todayLabel = MoneyUtils.displayMoney(todaySpent, prefs.currency, prefs.hideBalances)
            val monthLabel = MoneyUtils.displayMoney(monthSpent, prefs.currency, prefs.hideBalances, compact = true)
            val balLabel = MoneyUtils.displayMoney(availBalance, prefs.currency, prefs.hideBalances, compact = true)
            val subtitle = "Bal $balLabel · Month $monthLabel ($todayCount today)"

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_today_spend)
                views.setTextViewText(R.id.widget_today_amount, todayLabel)
                views.setTextViewText(R.id.widget_subtitle, subtitle)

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
