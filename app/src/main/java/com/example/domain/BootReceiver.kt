package com.example.domain

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.widget.TodaySpendWidgetProvider
import com.example.widget.WidgetRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reschedules recurring/commitment reminders and refreshes Home Screen Widgets
 * after device reboot, app update, time-zone change, clock change, or exact-alarm permission toggle.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val handled = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_DATE_CHANGED ||
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        if (!handled) return

        val appContext = context.applicationContext
        TodaySpendWidgetProvider.updateAllWidgets(appContext)
        WidgetRefreshScheduler.scheduleMidnightRollover(appContext)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RecurringReminderManager.rescheduleAllReminders(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
