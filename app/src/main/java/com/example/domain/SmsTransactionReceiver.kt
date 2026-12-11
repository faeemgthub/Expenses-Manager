package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives incoming SMS broadcasts in the background and automatically logs detected
 * bank/UPI/credit card transactions without needing to open the app.
 */
class SmsTransactionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Group multi-part SMS segments by sender
        val grouped = linkedMapOf<String, StringBuilder>()
        for (sms in messages) {
            val sender = sms.displayOriginatingAddress?.trim().orEmpty()
            val body = sms.displayMessageBody.orEmpty()
            if (body.isNotBlank()) {
                grouped.getOrPut(sender) { StringBuilder() }.append(body)
            }
        }
        if (grouped.isEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                for ((sender, sb) in grouped) {
                    TransactionAutoProcessor.processIncomingMessage(
                        context = appContext,
                        rawText = sb.toString(),
                        sourceTag = "sms",
                        sourceLabel = sender.take(18).ifBlank { "Bank SMS" }
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
