package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.widget.TodaySpendWidgetProvider

/**
 * Restores NotificationListener binding and refreshes Home Screen Widgets after device reboot
 * or app update so background auto-detection stays reliable.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            TransactionNotificationListener.requestRebindSafe(context)
            TodaySpendWidgetProvider.updateAllWidgets(context)
        }
    }
}
