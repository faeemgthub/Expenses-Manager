package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Triggered daily by AlarmManager in the background to check recurring bills due today
 * and send confirmation notifications even when the app is closed.
 */
class RecurringReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != RecurringReminderManager.ACTION_CHECK_REMINDERS) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RecurringReminderManager.checkAndNotifyDueRecurring(appContext)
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
