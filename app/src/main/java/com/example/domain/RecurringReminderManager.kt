package com.example.domain

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ExpenseDatabase
import com.example.data.PreferencesRepository
import com.example.data.RecurringEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.min

/**
 * Schedules daily background checks for recurring transactions on their due dates
 * using Play-policy-compliant inexact alarms (no SCHEDULE_EXACT_ALARM needed) and
 * posts interactive notifications asking the user to confirm Done / Not Yet / Skip.
 */
object RecurringReminderManager {
    const val CHANNEL_ID = "recurring_reminders"
    const val EXTRA_CONFIRM_RECURRING_ID = "com.example.EXTRA_CONFIRM_RECURRING_ID"
    const val EXTRA_PAY_LOAN_ID = "com.example.EXTRA_PAY_LOAN_ID"
    const val EXTRA_PAY_CARD_ID = "com.example.EXTRA_PAY_CARD_ID"
    const val EXTRA_RECURRING_ID = "com.example.EXTRA_RECURRING_ID"
    const val EXTRA_RECURRING_YM = "com.example.EXTRA_RECURRING_YM"

    const val ACTION_CHECK_REMINDERS = "com.example.action.CHECK_RECURRING_REMINDERS"
    const val ACTION_MARK_DONE = "com.example.action.RECURRING_MARK_DONE"
    const val ACTION_NOT_YET = "com.example.action.RECURRING_NOT_YET"
    const val ACTION_SKIP_MONTH = "com.example.action.RECURRING_SKIP_MONTH"

    private const val ALARM_REQUEST_CODE = 8401

    fun notificationIdFor(recId: Long): Int = 8500 + ((recId and 0x7FFFFFFFL) % 1000L).toInt()
    fun notificationIdForLoan(loanId: Long): Int = 9500 + ((loanId and 0x7FFFFFFFL) % 500L).toInt()
    fun notificationIdForCard(cardId: Long): Int = 10000 + ((cardId and 0x7FFFFFFFL) % 500L).toInt()

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Recurring Bill Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminds you on each recurring bill, loan EMI, and credit card due date so you can confirm whether it was paid."
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun scheduleNextDailyCheck(context: Context, hourOfDay: Int = 9) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = alarmPendingIntent(context)
        val clampedHour = hourOfDay.coerceIn(6, 22)

        val nextCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, clampedHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 60_000L) {
                add(Calendar.DAY_OF_MONTH, 1)
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextCal.timeInMillis, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, nextCal.timeInMillis, pi)
            }
        } catch (_: SecurityException) {
            // Safe fallback if system restricts wakeup alarms
        }
    }

    fun cancelScheduledCheck(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmPendingIntent(context))
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, RecurringReminderReceiver::class.java).apply {
            action = ACTION_CHECK_REMINDERS
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun cancelNotificationFor(context: Context, recId: Long) {
        try {
            NotificationManagerCompat.from(context).cancel(notificationIdFor(recId))
        } catch (_: Exception) {
            // Ignore
        }
    }

    /**
     * Checks all recurring entries, active loan EMIs, and credit card bills for the current month
     * and posts confirmation notifications for any whose due date is today or earlier this month.
     */
    suspend fun checkAndNotifyDueRecurring(
        context: Context,
        forceIncludeAlreadyNotifiedToday: Boolean = false,
        sendSampleIfNoneDue: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefsRepo = PreferencesRepository(appContext)
        val prefs = prefsRepo.getSnapshot()
        if (!prefs.recurringRemindersEnabled && !sendSampleIfNoneDue) return@withContext 0
        if (!hasNotificationPermission(appContext)) return@withContext 0

        ensureNotificationChannel(appContext)

        val dao = ExpenseDatabase.getInstance(appContext).expenseDao()
        val allRecurring = dao.getAllRecurring()
        val activeLoans = dao.getAllLoans().filter { it.outstanding > 0.0 && it.emi > 0.0 }
        val activeCards = dao.getAllCards().filter { it.outstanding > 0.0 }
        if (allRecurring.isEmpty() && activeLoans.isEmpty() && activeCards.isEmpty()) return@withContext 0

        val now = Calendar.getInstance()
        val curYear = now.get(Calendar.YEAR)
        val curMonth = now.get(Calendar.MONTH)
        val curYm = curYear * 12 + curMonth
        val todayDay = now.get(Calendar.DAY_OF_MONTH)
        val maxDayInMonth = now.getActualMaximum(Calendar.DAY_OF_MONTH)
        val todayYmd = MoneyUtils.todayYmd()
        val ymPrefix = MoneyUtils.yearMonthKey(curYear, curMonth)
        val monthName = MoneyUtils.monthNameOnly(curYear, curMonth)

        val monthTxs = dao.getAllTransactions().filter { it.date.startsWith(ymPrefix) && !it.isIncome }
        val postedRecurringNames = monthTxs
            .filter { tx -> tx.tags.split(",").any { it.trim().equals("recurring", ignoreCase = true) } }
            .map { it.note.lowercase() }
            .toSet()
        val postedEmiTxs = monthTxs
            .filter { tx -> tx.tags.split(",").any { it.trim().equals("emi", ignoreCase = true) } }

        val dueItems = allRecurring.filter { r ->
            val clampedDueDay = min(r.dayOfMonth.coerceAtLeast(1), maxDayInMonth)
            val isDueOrOverdue = clampedDueDay <= todayDay
            val alreadyConfirmed = (r.lastPostedYearMonth ?: -1) >= curYm || r.name.lowercase() in postedRecurringNames
            val isSkipped = "${r.id}:$curYm" in prefs.skippedRecurringKeys
            val alreadyNotifiedToday = "${r.id}:$todayYmd" in prefs.notifiedRecurringKeys
            isDueOrOverdue && !alreadyConfirmed && !isSkipped && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)
        }

        val dueLoans = activeLoans.filter { loan ->
            val clampedDueDay = min(loan.dueDay.coerceAtLeast(1), maxDayInMonth)
            val isDueOrOverdue = clampedDueDay <= todayDay
            val emiPaid = postedEmiTxs.any { it.note.contains(loan.name, ignoreCase = true) }
            val syntheticId = 1_000_000L + loan.id
            val alreadyNotifiedToday = "$syntheticId:$todayYmd" in prefs.notifiedRecurringKeys
            isDueOrOverdue && !emiPaid && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)
        }

        val dueCards = activeCards.filter { card ->
            val clampedDueDay = min(card.dueDay.coerceAtLeast(1), maxDayInMonth)
            val isDueOrOverdue = clampedDueDay <= todayDay
            val syntheticId = 2_000_000L + card.id
            val alreadyNotifiedToday = "$syntheticId:$todayYmd" in prefs.notifiedRecurringKeys
            isDueOrOverdue && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)
        }

        var count = 0
        for (rec in dueItems) {
            postConfirmationNotification(
                context = appContext,
                rec = rec,
                curYm = curYm,
                monthName = monthName,
                currency = prefs.currency,
                isPreview = false
            )
            prefsRepo.markRecurringNotified(rec.id, todayYmd)
            count++
        }

        for (loan in dueLoans) {
            val emiAmt = min(loan.emi, loan.outstanding)
            postCommitmentDueNotification(
                context = appContext,
                notifId = notificationIdForLoan(loan.id),
                title = "Loan EMI due: ${loan.name} (${MoneyUtils.formatMoney(emiAmt, prefs.currency)})",
                body = "Your ${loan.name} EMI is due for $monthName. Tap to record payment and update outstanding.",
                extraKey = EXTRA_PAY_LOAN_ID,
                extraId = loan.id
            )
            prefsRepo.markRecurringNotified(1_000_000L + loan.id, todayYmd)
            count++
        }

        for (card in dueCards) {
            postCommitmentDueNotification(
                context = appContext,
                notifId = notificationIdForCard(card.id),
                title = "Card bill due: ${card.name} (${MoneyUtils.formatMoney(card.outstanding, prefs.currency)})",
                body = "Credit card outstanding is due for $monthName. Tap to pay bill and update balance.",
                extraKey = EXTRA_PAY_CARD_ID,
                extraId = card.id
            )
            prefsRepo.markRecurringNotified(2_000_000L + card.id, todayYmd)
            count++
        }

        if (count == 0 && sendSampleIfNoneDue) {
            when {
                allRecurring.isNotEmpty() -> {
                    postConfirmationNotification(
                        context = appContext,
                        rec = allRecurring.minBy { it.dayOfMonth },
                        curYm = curYm,
                        monthName = monthName,
                        currency = prefs.currency,
                        isPreview = true
                    )
                    count++
                }
                activeLoans.isNotEmpty() -> {
                    val loan = activeLoans.minBy { it.dueDay }
                    val emiAmt = min(loan.emi, loan.outstanding)
                    postCommitmentDueNotification(
                        context = appContext,
                        notifId = notificationIdForLoan(loan.id),
                        title = "Reminder preview: ${loan.name} EMI (${MoneyUtils.formatMoney(emiAmt, prefs.currency)})",
                        body = "Loan EMI reminder preview for $monthName. Tap to record EMI payment.",
                        extraKey = EXTRA_PAY_LOAN_ID,
                        extraId = loan.id
                    )
                    count++
                }
                activeCards.isNotEmpty() -> {
                    val card = activeCards.minBy { it.dueDay }
                    postCommitmentDueNotification(
                        context = appContext,
                        notifId = notificationIdForCard(card.id),
                        title = "Reminder preview: ${card.name} Bill (${MoneyUtils.formatMoney(card.outstanding, prefs.currency)})",
                        body = "Credit card due reminder preview for $monthName. Tap to pay bill.",
                        extraKey = EXTRA_PAY_CARD_ID,
                        extraId = card.id
                    )
                    count++
                }
            }
        }
        count
    }

    private fun postCommitmentDueNotification(
        context: Context,
        notifId: Int,
        title: String,
        body: String,
        extraKey: String,
        extraId: Long
    ) {
        if (!hasNotificationPermission(context)) return
        ensureNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(extraKey, extraId)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .addAction(0, "Pay Now", contentPi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }

    fun postConfirmationNotification(
        context: Context,
        rec: RecurringEntity,
        curYm: Int,
        monthName: String,
        currency: String,
        isPreview: Boolean = false
    ) {
        if (!hasNotificationPermission(context)) return
        ensureNotificationChannel(context)

        val notifId = notificationIdFor(rec.id)
        val amountStr = MoneyUtils.formatMoney(rec.amount, currency)
        val title = if (isPreview) {
            "Reminder preview: ${rec.name} ($amountStr)"
        } else {
            "Recurring due: ${rec.name} ($amountStr)"
        }
        val body = "Did you pay ${rec.name} (${rec.category}) for $monthName? Confirm to log it or tap Not Yet."

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CONFIRM_RECURRING_ID, rec.id)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val donePi = actionPendingIntent(context, ACTION_MARK_DONE, rec.id, curYm, notifId * 10 + 1)
        val notYetPi = actionPendingIntent(context, ACTION_NOT_YET, rec.id, curYm, notifId * 10 + 2)
        val skipPi = actionPendingIntent(context, ACTION_SKIP_MONTH, rec.id, curYm, notifId * 10 + 3)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .addAction(0, "Mark Done", donePi)
            .addAction(0, "Not Yet", notYetPi)
            .addAction(0, "Skip Month", skipPi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }

    fun postLoggedConfirmation(context: Context, recName: String, amountStr: String) {
        if (!hasNotificationPermission(context)) return
        ensureNotificationChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            8999,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Recurring logged: $recName")
            .setContentText("$amountStr added to your expenses for this month.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(8999, notification)
        } catch (_: SecurityException) {
            // Ignore
        }
    }

    private fun actionPendingIntent(
        context: Context,
        action: String,
        recId: Long,
        ym: Int,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, RecurringActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_RECURRING_ID, recId)
            putExtra(EXTRA_RECURRING_YM, ym)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
