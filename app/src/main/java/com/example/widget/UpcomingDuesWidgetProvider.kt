package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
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

/**
 * 2nd Home Screen Widget: Dedicated Upcoming Dues tracker displaying the next EMIs,
 * credit card bills, insurance renewals, and recurring bills for the current month.
 */
class UpcomingDuesWidgetProvider : AppWidgetProvider() {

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

    companion object {
        private const val REQUEST_BASE = 20_000
        private const val CODE_COMMITMENTS = 1
        private const val CODE_ADD_EXPENSE = 2
        private const val CODE_REFRESH = 3
        private const val CODE_HIDE = 4

        fun updateAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, UpcomingDuesWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                renderWidgets(appCtx, mgr, ids)
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = AppWidgetManager.getInstance(context)
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, UpcomingDuesWidgetProvider::class.java)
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

            val data = try {
                val dao = ExpenseDatabase.getInstance(context).expenseDao()
                computeUpcomingDuesWidgetData(
                    accounts = dao.getAllAccounts(),
                    transactions = dao.getAllTransactions(),
                    cards = dao.getAllCards(),
                    loans = dao.getAllLoans(),
                    recurring = dao.getAllRecurring(),
                    insurances = dao.getAllInsurances(),
                    prefs = prefs
                )
            } catch (_: Exception) {
                UpcomingDuesWidgetData(
                    rows = emptyList(),
                    totalUpcomingAmount = 0.0,
                    totalUnpaidCount = 0
                )
            }

            for (widgetId in appWidgetIds) {
                val views = buildViews(context, widgetId, data, prefs)
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        internal fun buildViews(
            context: Context,
            widgetId: Int,
            data: UpcomingDuesWidgetData,
            prefs: AppPreferences
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_upcoming_dues)
            val cur = prefs.currency
            val hide = prefs.hideBalances
            val incomeColor = ContextCompat.getColor(context, R.color.widget_income)
            val warningColor = ContextCompat.getColor(context, R.color.widget_warning)
            val expenseColor = ContextCompat.getColor(context, R.color.widget_expense)
            val secondaryColor = ContextCompat.getColor(context, R.color.widget_text_secondary)

            views.setTextViewText(
                R.id.dues_widget_total,
                formatWidgetTileMoney(data.totalUpcomingAmount, cur, hide, compactThreshold = 100_000.0)
            )
            views.setTextColor(
                R.id.dues_widget_total,
                if (data.totalUpcomingAmount > 0.0) warningColor else incomeColor
            )
            views.setTextViewText(
                R.id.dues_widget_count_pill,
                "${data.totalUnpaidCount} pending"
            )
            val updatedTime = DateFormat.getTimeFormat(context).format(Date(data.updatedAtMillis))
            views.setTextViewText(R.id.dues_updated_label, updatedTime)
            views.setImageViewResource(
                R.id.dues_hide_btn,
                if (hide) R.drawable.ic_widget_eye_off else R.drawable.ic_widget_eye
            )

            val rowSlots = listOf(
                Triple(R.id.dues_row_1, R.id.dues_row_1_title, R.id.dues_row_1_sub) to R.id.dues_row_1_amount,
                Triple(R.id.dues_row_2, R.id.dues_row_2_title, R.id.dues_row_2_sub) to R.id.dues_row_2_amount,
                Triple(R.id.dues_row_3, R.id.dues_row_3_title, R.id.dues_row_3_sub) to R.id.dues_row_3_amount,
                Triple(R.id.dues_row_4, R.id.dues_row_4_title, R.id.dues_row_4_sub) to R.id.dues_row_4_amount
            )

            if (data.rows.isEmpty()) {
                views.setViewVisibility(R.id.dues_empty_state, View.VISIBLE)
                views.setViewVisibility(R.id.dues_rows_container, View.GONE)
            } else {
                views.setViewVisibility(R.id.dues_empty_state, View.GONE)
                views.setViewVisibility(R.id.dues_rows_container, View.VISIBLE)
                rowSlots.forEachIndexed { index, (idsTriple, amtId) ->
                    val (rowId, titleId, subId) = idsTriple
                    val row = data.rows.getOrNull(index)
                    if (row == null) {
                        views.setViewVisibility(rowId, View.GONE)
                    } else {
                        views.setViewVisibility(rowId, View.VISIBLE)
                        views.setTextViewText(titleId, row.name)
                        views.setTextViewText(subId, row.subtitle)
                        views.setTextColor(subId, if (row.isUrgent) expenseColor else secondaryColor)
                        views.setTextViewText(
                            amtId,
                            formatWidgetTileMoney(row.amount, cur, hide, compactThreshold = 100_000.0)
                        )
                        views.setTextColor(amtId, if (row.isUrgent) expenseColor else warningColor)
                        views.setOnClickPendingIntent(
                            rowId,
                            launchRouteIntent(context, WidgetRoute.COMMITMENTS, widgetId, CODE_COMMITMENTS)
                        )
                    }
                }
            }

            views.setOnClickPendingIntent(
                R.id.dues_widget_root,
                launchRouteIntent(context, WidgetRoute.COMMITMENTS, widgetId, CODE_COMMITMENTS)
            )
            views.setOnClickPendingIntent(
                R.id.dues_widget_header,
                launchRouteIntent(context, WidgetRoute.COMMITMENTS, widgetId, CODE_COMMITMENTS)
            )
            views.setOnClickPendingIntent(
                R.id.dues_view_all_btn,
                launchRouteIntent(context, WidgetRoute.COMMITMENTS, widgetId, CODE_COMMITMENTS)
            )
            views.setOnClickPendingIntent(
                R.id.dues_quick_add_btn,
                launchRouteIntent(context, WidgetRoute.ADD_EXPENSE, widgetId, CODE_ADD_EXPENSE, quickAddMode = "EXPENSE")
            )
            views.setOnClickPendingIntent(
                R.id.dues_refresh_btn,
                broadcastActionIntent(context, TodaySpendWidgetProvider.ACTION_REFRESH_WIDGET, widgetId, CODE_REFRESH)
            )
            views.setOnClickPendingIntent(
                R.id.dues_hide_btn,
                broadcastActionIntent(context, TodaySpendWidgetProvider.ACTION_TOGGLE_HIDE_BALANCES, widgetId, CODE_HIDE)
            )
            return views
        }

        private fun requestCode(widgetId: Int, code: Int): Int {
            return REQUEST_BASE + (widgetId and 0xFFFF) * 10 + code
        }

        private fun launchRouteIntent(
            context: Context,
            route: String,
            widgetId: Int,
            code: Int,
            quickAddMode: String? = null
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.example.widget.DUES_$route"
                data = Uri.parse("expensemanager://dues-widget/$widgetId/$route")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(TodaySpendWidgetProvider.EXTRA_WIDGET_ROUTE, route)
                if (quickAddMode != null) putExtra(TodaySpendWidgetProvider.EXTRA_QUICK_ADD_MODE, quickAddMode)
            }
            return PendingIntent.getActivity(
                context,
                requestCode(widgetId, code),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun broadcastActionIntent(
            context: Context,
            actionName: String,
            widgetId: Int,
            code: Int
        ): PendingIntent {
            val intent = Intent(context, WidgetActionReceiver::class.java).apply {
                setPackage(context.packageName)
                action = actionName
                data = Uri.parse("expensemanager://dues-widget-action/$widgetId/$actionName")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode(widgetId, code),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
