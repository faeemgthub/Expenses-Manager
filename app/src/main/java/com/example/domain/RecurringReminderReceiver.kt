package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Triggered by AlarmManager in the background to check due commitments,
 * budget alerts (80%/100%), and optional daily summary, then schedules the next check.
 */
class RecurringReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != RecurringReminderManager.ACTION_CHECK_REMINDERS) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RecurringReminderManager.checkAndNotifyDueRecurring(appContext)
                RecurringReminderManager.rescheduleAllReminders(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
