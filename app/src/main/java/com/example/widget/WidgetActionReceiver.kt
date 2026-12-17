package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Non-exported receiver (android:exported="false") that handles private widget actions
 * dispatched exclusively via explicit, immutable PendingIntents created by this app:
 * - Manual widget refresh
 * - Midnight rollover refresh
 * - Balance privacy (hide/show) toggle
 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = mgr.getAppWidgetIds(ComponentName(appCtx, TodaySpendWidgetProvider::class.java))
        val duesIds = mgr.getAppWidgetIds(ComponentName(appCtx, UpcomingDuesWidgetProvider::class.java))

        when (action) {
            TodaySpendWidgetProvider.ACTION_REFRESH_WIDGET -> {
                if (ids.isEmpty() && duesIds.isEmpty()) return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        if (ids.isNotEmpty()) TodaySpendWidgetProvider.renderWidgets(appCtx, mgr, ids)
                        if (duesIds.isNotEmpty()) UpcomingDuesWidgetProvider.renderWidgets(appCtx, mgr, duesIds)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            TodaySpendWidgetProvider.ACTION_MIDNIGHT_REFRESH -> {
                if (ids.isEmpty() && duesIds.isEmpty()) return
                WidgetRefreshScheduler.scheduleMidnightRollover(appCtx)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        if (ids.isNotEmpty()) TodaySpendWidgetProvider.renderWidgets(appCtx, mgr, ids)
                        if (duesIds.isNotEmpty()) UpcomingDuesWidgetProvider.renderWidgets(appCtx, mgr, duesIds)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            TodaySpendWidgetProvider.ACTION_TOGGLE_HIDE_BALANCES -> {
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val prefsRepo = PreferencesRepository(appCtx)
                        val cur = prefsRepo.getSnapshot()
                        prefsRepo.setHideBalances(!cur.hideBalances)
                        if (ids.isNotEmpty()) {
                            TodaySpendWidgetProvider.renderWidgets(appCtx, mgr, ids)
                        }
                        if (duesIds.isNotEmpty()) {
                            UpcomingDuesWidgetProvider.renderWidgets(appCtx, mgr, duesIds)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
