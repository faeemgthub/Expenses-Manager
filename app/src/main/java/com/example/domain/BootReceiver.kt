package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.PreferencesRepository
import com.example.widget.TodaySpendWidgetProvider
import com.example.widget.WidgetRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reschedules recurring bill reminders and refreshes Home Screen Widgets
 * after device reboot or app update.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val appContext = context.applicationContext
            TodaySpendWidgetProvider.updateAllWidgets(appContext)
            WidgetRefreshScheduler.scheduleMidnightRollover(appContext)
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val prefs = PreferencesRepository(appContext).getSnapshot()
                    if (prefs.recurringRemindersEnabled) {
                        RecurringReminderManager.scheduleNextDailyCheck(appContext, prefs.recurringReminderHour)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
