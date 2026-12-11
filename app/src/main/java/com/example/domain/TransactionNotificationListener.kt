package com.example.domain

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens for bank, UPI, wallet, and credit card notifications in the background and
 * automatically logs transactions even when Expense Manager is closed.
 */
class TransactionNotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        if (posted.packageName == packageName) return
        if (posted.isOngoing) return

        val extras = posted.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()

        val body = buildString {
            if (title.isNotBlank()) append(title).append(' ')
            if (bigText.isNotBlank()) append(bigText)
            else if (text.isNotBlank()) append(text)
            if (subText.isNotBlank()) append(' ').append(subText)
        }.trim()

        if (body.length < 10) return

        val label = friendlyAppLabel(posted.packageName, title)
        val appContext = applicationContext
        serviceScope.launch {
            TransactionAutoProcessor.processIncomingMessage(
                context = appContext,
                rawText = body,
                sourceTag = "notif",
                sourceLabel = label
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun friendlyAppLabel(pkg: String, title: String): String {
        val lower = pkg.lowercase()
        return when {
            lower.contains("nbu.paisa") || lower.contains("googlepay") -> "Google Pay"
            lower.contains("phonepe") -> "PhonePe"
            lower.contains("paytm") -> "Paytm"
            lower.contains("cred") -> "CRED"
            lower.contains("amazon") -> "Amazon Pay"
            lower.contains("whatsapp") -> "WhatsApp Pay"
            lower.contains("hdfc") -> "HDFC Bank"
            lower.contains("sbi") -> "SBI"
            lower.contains("icici") -> "ICICI Bank"
            lower.contains("axis") -> "Axis Bank"
            lower.contains("kotak") -> "Kotak Bank"
            title.isNotBlank() -> title.take(22)
            else -> "Payment Alert"
        }
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            return try {
                val flat = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ) ?: return false
                val target = ComponentName(context, TransactionNotificationListener::class.java).flattenToString()
                flat.split(":").any { it.equals(target, ignoreCase = true) || it.contains(context.packageName) }
            } catch (_: Exception) {
                false
            }
        }

        fun openSettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun requestRebindSafe(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isEnabled(context)) {
                try {
                    requestRebind(ComponentName(context, TransactionNotificationListener::class.java))
                } catch (_: Exception) {
                    // System will bind automatically
                }
            }
        }
    }
}
