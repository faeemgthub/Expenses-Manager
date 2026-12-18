package com.example.domain

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ExpenseDatabase
import com.example.data.InsuranceEntity
import com.example.data.PreferencesRepository
import com.example.data.RecurringEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

enum class AlarmSchedulingMode { EXACT, INEXACT }

data class ReminderChannelStatus(
    val id: String,
    val label: String,
    val enabled: Boolean
)

data class ReminderHealthReport(
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val channels: List<ReminderChannelStatus>,
    val nextAlarmAtMs: Long,
    val lastCheckAtMs: Long,
    val activeItemReminderCount: Int,
    val exactAlarmPreferred: Boolean = false,
    val exactAlarmGranted: Boolean = false,
    val exactAlarmActive: Boolean = false
)

/**
 * Schedules reliable background checks for EMIs, credit card dues, insurance premiums,
 * recurring bills, budget alerts (80%/100%), and optional daily summaries using
 * inexact alarms by default, or user-opted-in exact alarms when permitted, with explicit non-exported PendingIntents.
 */
object RecurringReminderManager {
    const val CHANNEL_DUE_SOON = "due_soon"
    const val CHANNEL_BUDGET_ALERTS = "budget_alerts"
    const val CHANNEL_DAILY_SUMMARY = "daily_summary"
    const val CHANNEL_ID = CHANNEL_DUE_SOON

    const val EXTRA_CONFIRM_RECURRING_ID = "com.example.EXTRA_CONFIRM_RECURRING_ID"
    const val EXTRA_PAY_LOAN_ID = "com.example.EXTRA_PAY_LOAN_ID"
    const val EXTRA_PAY_CARD_ID = "com.example.EXTRA_PAY_CARD_ID"
    const val EXTRA_PAY_INSURANCE_ID = "com.example.EXTRA_PAY_INSURANCE_ID"

    const val EXTRA_RECURRING_ID = "com.example.EXTRA_RECURRING_ID"
    const val EXTRA_RECURRING_YM = "com.example.EXTRA_RECURRING_YM"
    const val EXTRA_ITEM_TYPE = "com.example.EXTRA_ITEM_TYPE"
    const val EXTRA_ITEM_ID = "com.example.EXTRA_ITEM_ID"
    const val EXTRA_ITEM_KEY = "com.example.EXTRA_ITEM_KEY"
    const val EXTRA_NOTIF_ID = "com.example.EXTRA_NOTIF_ID"

    const val ACTION_CHECK_REMINDERS = "com.example.action.CHECK_RECURRING_REMINDERS"
    const val ACTION_MARK_DONE = "com.example.action.RECURRING_MARK_DONE"
    const val ACTION_SNOOZE_ONE_DAY = "com.example.action.REMINDER_SNOOZE_1D"
    const val ACTION_NOT_YET = "com.example.action.RECURRING_NOT_YET"
    const val ACTION_SKIP_MONTH = "com.example.action.RECURRING_SKIP_MONTH"

    private const val ALARM_REQUEST_CODE = 8401

    fun notificationIdFor(recId: Long): Int = 8500 + ((recId and 0x7FFFFFFFL) % 1000L).toInt()
    fun notificationIdForLoan(loanId: Long): Int = 9500 + ((loanId and 0x7FFFFFFFL) % 500L).toInt()
    fun notificationIdForCard(cardId: Long): Int = 10000 + ((cardId and 0x7FFFFFFFL) % 500L).toInt()
    fun notificationIdForInsurance(insId: Long): Int = 10500 + ((insId and 0x7FFFFFFFL) % 500L).toInt()
    fun notificationIdForBudget(category: String, thresholdPct: Int): Int =
        11000 + ((category.hashCode() * 31 + thresholdPct) and 0x3FF)

    const val NOTIFICATION_ID_DAILY_SUMMARY = 12100

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val dueSoonChannel = NotificationChannel(
                CHANNEL_DUE_SOON,
                "Due soon",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminders for upcoming loan EMIs, credit card dues, insurance premiums, and recurring bills."
            }
            val budgetChannel = NotificationChannel(
                CHANNEL_BUDGET_ALERTS,
                "Budget alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when category spending reaches 80% or 100% of your monthly budget."
            }
            val summaryChannel = NotificationChannel(
                CHANNEL_DAILY_SUMMARY,
                "Daily summary",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Optional daily recap of today's expenses, income, and upcoming dues."
            }
            nm.createNotificationChannels(listOf(dueSoonChannel, budgetChannel, summaryChannel))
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

    fun canScheduleExactAlarms(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            am.canScheduleExactAlarms()
        } else true
    }

    fun resolveAlarmSchedulingMode(exactAlarmPreferred: Boolean, canScheduleExact: Boolean): AlarmSchedulingMode =
        if (exactAlarmPreferred && canScheduleExact) AlarmSchedulingMode.EXACT else AlarmSchedulingMode.INEXACT

    fun openExactAlarmSettings(context: Context): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openNotificationChannelSettings(context: Context): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getReminderHealthReport(
        context: Context,
        prefs: com.example.data.AppPreferences
    ): ReminderHealthReport {
        ensureNotificationChannel(context)
        val granted = hasNotificationPermission(context)
        val batteryOk = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
        val exactGranted = canScheduleExactAlarms(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val channels = listOf(
            CHANNEL_DUE_SOON to "Due soon",
            CHANNEL_BUDGET_ALERTS to "Budget alerts",
            CHANNEL_DAILY_SUMMARY to "Daily summary"
        ).map { (id, label) ->
            val enabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
                val ch = nm.getNotificationChannel(id)
                ch != null && ch.importance != NotificationManager.IMPORTANCE_NONE
            } else {
                granted
            }
            ReminderChannelStatus(id = id, label = label, enabled = granted && enabled)
        }
        val activeConfigsCount = prefs.itemReminderConfigs.values.count { it.enabled }
        return ReminderHealthReport(
            notificationsGranted = granted,
            batteryUnrestricted = batteryOk,
            channels = channels,
            nextAlarmAtMs = prefs.nextReminderAlarmAtMs,
            lastCheckAtMs = prefs.lastReminderCheckAtMs,
            activeItemReminderCount = activeConfigsCount,
            exactAlarmPreferred = prefs.exactAlarmPreferred,
            exactAlarmGranted = exactGranted,
            exactAlarmActive = resolveAlarmSchedulingMode(prefs.exactAlarmPreferred, exactGranted) == AlarmSchedulingMode.EXACT
        )
    }

    fun scheduleNextDailyCheck(context: Context, hourOfDay: Int = 9, exactAlarmPreferred: Boolean = false) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = alarmPendingIntent(appContext)
        val clampedHour = hourOfDay.coerceIn(6, 22)
        val nextAtMs = ReminderPlannerEngine.nextAlarmTriggerMillis(
            nowMillis = System.currentTimeMillis(),
            targetHours24 = setOf(clampedHour)
        )
        scheduleWakeupAlarm(
            am = am,
            triggerAtMs = nextAtMs,
            pi = pi,
            exactAlarmPreferred = exactAlarmPreferred,
            canScheduleExact = canScheduleExactAlarms(appContext)
        )
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { PreferencesRepository(appContext).recordReminderScheduleHealth(nextAlarmAtMs = nextAtMs) }
        }
    }

    suspend fun rescheduleAllReminders(context: Context): Long = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefsRepo = PreferencesRepository(appContext)
        val prefs = prefsRepo.getSnapshot()
        if (!prefs.recurringRemindersEnabled && !prefs.budgetAlertsEnabled && !prefs.dailySummaryEnabled) {
            cancelScheduledCheck(appContext)
            return@withContext 0L
        }
        val dao = ExpenseDatabase.getInstance(appContext).expenseDao()
        val hours = ReminderPlannerEngine.collectScheduledHours(
            defaultHour = prefs.recurringReminderHour,
            configs = prefs.itemReminderConfigs,
            loans = dao.getAllLoans(),
            cards = dao.getAllCards(),
            insurances = dao.getAllInsurances(),
            recurring = dao.getAllRecurring(),
            dailySummaryEnabled = prefs.dailySummaryEnabled,
            dailySummaryHour = prefs.dailySummaryHour
        )
        val nextAtMs = ReminderPlannerEngine.nextAlarmTriggerMillis(System.currentTimeMillis(), hours)
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (am != null) {
            scheduleWakeupAlarm(
                am = am,
                triggerAtMs = nextAtMs,
                pi = alarmPendingIntent(appContext),
                exactAlarmPreferred = prefs.exactAlarmPreferred,
                canScheduleExact = canScheduleExactAlarms(appContext)
            )
        }
        prefsRepo.recordReminderScheduleHealth(nextAlarmAtMs = nextAtMs)
        nextAtMs
    }

    fun scheduleWakeupAlarm(
        am: AlarmManager,
        triggerAtMs: Long,
        pi: PendingIntent,
        exactAlarmPreferred: Boolean,
        canScheduleExact: Boolean
    ): AlarmSchedulingMode {
        val mode = resolveAlarmSchedulingMode(exactAlarmPreferred, canScheduleExact)
        if (mode == AlarmSchedulingMode.EXACT) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                }
                return AlarmSchedulingMode.EXACT
            } catch (_: SecurityException) {
                // Fall back to inexact alarm if exact alarm permission was revoked
            }
        }
        setInexactWakeupAlarm(am, triggerAtMs, pi)
        return AlarmSchedulingMode.INEXACT
    }

    private fun setInexactWakeupAlarm(am: AlarmManager, triggerAtMs: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (_: SecurityException) {
            // System restricted wakeup alarms
        }
    }

    fun cancelScheduledCheck(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmPendingIntent(context))
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { PreferencesRepository(appContext).recordReminderScheduleHealth(nextAlarmAtMs = 0L) }
        }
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

    fun cancelNotificationById(context: Context, notifId: Int) {
        try {
            NotificationManagerCompat.from(context).cancel(notifId)
        } catch (_: Exception) {
            // Ignore
        }
    }

    fun cancelNotificationFor(context: Context, recId: Long) {
        cancelNotificationById(context, notificationIdFor(recId))
    }

    /**
     * Checks recurring bills, loan EMIs, credit card dues, insurance premiums, budget thresholds (80%/100%),
     * and optional daily summary, posting notifications with Mark paid / Snooze 1 day / Open actions.
     */
    suspend fun checkAndNotifyDueRecurring(
        context: Context,
        forceIncludeAlreadyNotifiedToday: Boolean = false,
        sendSampleIfNoneDue: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefsRepo = PreferencesRepository(appContext)
        val prefs = prefsRepo.getSnapshot()
        prefsRepo.recordReminderScheduleHealth(checkedAtMs = System.currentTimeMillis())

        if (!hasNotificationPermission(appContext)) return@withContext 0
        ensureNotificationChannel(appContext)

        val dao = ExpenseDatabase.getInstance(appContext).expenseDao()
        val allRecurring = dao.getAllRecurring()
        val activeLoans = dao.getAllLoans().filter { it.outstanding > 0.01 && it.emi > 0.0 }
        val activeCards = dao.getAllCards().filter { it.outstanding > 0.01 }
        val insurances = dao.getAllInsurances().filter { it.nextDueDate.isNotBlank() && it.premiumAmount > 0.0 }
        val categories = dao.getAllCategories()
        val allTxs = dao.getAllTransactions()

        val now = Calendar.getInstance()
        val curYear = now.get(Calendar.YEAR)
        val curMonth = now.get(Calendar.MONTH)
        val curYm = curYear * 12 + curMonth
        val curHour = now.get(Calendar.HOUR_OF_DAY)
        val todayYmd = MoneyUtils.todayYmd()
        val ymPrefix = MoneyUtils.yearMonthKey(curYear, curMonth)
        val monthName = MoneyUtils.monthNameOnly(curYear, curMonth)

        val monthTxs = allTxs.filter { it.date.startsWith(ymPrefix) && !it.isIncome }
        val postedRecurringNames = monthTxs
            .filter { tx -> tx.tags.split(",").any { it.trim().equals("recurring", ignoreCase = true) } }
            .map { it.note.lowercase(Locale.US) }
            .toSet()
        val postedEmiTxs = monthTxs
            .filter { tx ->
                tx.txKind == TransactionKind.LOAN_EMI_REPAYMENT.name ||
                    tx.tags.split(",").any { it.trim().equals("emi", ignoreCase = true) }
            }
        val postedCardBillTxs = monthTxs
            .filter { tx ->
                tx.txKind == TransactionKind.CREDIT_CARD_PAYMENT.name ||
                    tx.tags.split(",").any { it.trim().equals("card-payment", ignoreCase = true) }
            }

        var count = 0

        if (prefs.recurringRemindersEnabled || sendSampleIfNoneDue) {
            // 1. Recurring bills
            for (rec in allRecurring) {
                val key = ReminderPlannerEngine.itemKey(ReminderItemType.RECURRING, rec.id)
                val cfg = prefs.itemReminderConfigs[key]
                    ?: ItemReminderConfig(itemKey = key, enabled = true, daysBefore = 0, hour = prefs.recurringReminderHour)
                if (!cfg.enabled) continue
                if (!ReminderPlannerEngine.isHourReached(curHour, cfg.hour, forceIncludeAlreadyNotifiedToday)) continue
                val eval = ReminderPlannerEngine.evaluateMonthlyDueWindow(
                    todayYmd = todayYmd,
                    dueDay = rec.dayOfMonth,
                    daysBefore = cfg.daysBefore,
                    snoozedUntilYmd = cfg.snoozedUntilYmd
                )
                val alreadyConfirmed = (rec.lastPostedYearMonth ?: -1) >= curYm || rec.name.lowercase(Locale.US) in postedRecurringNames
                val isSkipped = "${rec.id}:$curYm" in prefs.skippedRecurringKeys
                val alreadyNotifiedToday = "${rec.id}:$todayYmd" in prefs.notifiedRecurringKeys

                if (eval.shouldNotifyNow && !alreadyConfirmed && !isSkipped && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)) {
                    postItemDueNotification(
                        context = appContext,
                        notifId = notificationIdFor(rec.id),
                        itemType = ReminderItemType.RECURRING,
                        itemId = rec.id,
                        curYm = curYm,
                        title = "${duePrefix(eval.daysUntilDue)}: ${rec.name} (${MoneyUtils.formatMoney(rec.amount, prefs.currency)})",
                        body = "${rec.category} · ${dueBodyLine(eval, monthName)}",
                        openExtraKey = EXTRA_CONFIRM_RECURRING_ID
                    )
                    prefsRepo.markRecurringNotified(rec.id, todayYmd)
                    count++
                }
            }

            // 2. Loan EMIs
            for (loan in activeLoans) {
                val key = ReminderPlannerEngine.itemKey(ReminderItemType.LOAN, loan.id)
                val cfg = prefs.itemReminderConfigs[key]
                    ?: ItemReminderConfig(itemKey = key, enabled = true, daysBefore = 0, hour = prefs.recurringReminderHour)
                if (!cfg.enabled) continue
                if (!ReminderPlannerEngine.isHourReached(curHour, cfg.hour, forceIncludeAlreadyNotifiedToday)) continue
                val eval = ReminderPlannerEngine.evaluateMonthlyDueWindow(
                    todayYmd = todayYmd,
                    dueDay = loan.dueDay,
                    daysBefore = cfg.daysBefore,
                    snoozedUntilYmd = cfg.snoozedUntilYmd
                )
                val emiPaid = postedEmiTxs.any { tx ->
                    FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags) == loan.id ||
                        tx.note.contains(loan.name, ignoreCase = true)
                }
                val syntheticId = 1_000_000L + loan.id
                val alreadyNotifiedToday = "$syntheticId:$todayYmd" in prefs.notifiedRecurringKeys

                if (eval.shouldNotifyNow && !emiPaid && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)) {
                    val emiAmt = min(loan.emi, loan.outstanding)
                    postItemDueNotification(
                        context = appContext,
                        notifId = notificationIdForLoan(loan.id),
                        itemType = ReminderItemType.LOAN,
                        itemId = loan.id,
                        curYm = curYm,
                        title = "${duePrefix(eval.daysUntilDue)}: ${loan.name} EMI (${MoneyUtils.formatMoney(emiAmt, prefs.currency)})",
                        body = "${dueBodyLine(eval, monthName)} Tap Mark paid to update your loan balance.",
                        openExtraKey = EXTRA_PAY_LOAN_ID
                    )
                    prefsRepo.markRecurringNotified(syntheticId, todayYmd)
                    count++
                }
            }

            // 3. Credit card dues
            for (card in activeCards) {
                val key = ReminderPlannerEngine.itemKey(ReminderItemType.CARD, card.id)
                val cfg = prefs.itemReminderConfigs[key]
                    ?: ItemReminderConfig(itemKey = key, enabled = true, daysBefore = 0, hour = prefs.recurringReminderHour)
                if (!cfg.enabled) continue
                if (!ReminderPlannerEngine.isHourReached(curHour, cfg.hour, forceIncludeAlreadyNotifiedToday)) continue
                val eval = ReminderPlannerEngine.evaluateMonthlyDueWindow(
                    todayYmd = todayYmd,
                    dueDay = card.dueDay,
                    daysBefore = cfg.daysBefore,
                    snoozedUntilYmd = cfg.snoozedUntilYmd
                )
                val paidThisMonth = postedCardBillTxs.any { tx ->
                    MoneyUtils.extractCardIdFromTags(tx.tags) == card.id ||
                        tx.note.contains(card.name, ignoreCase = true)
                }
                val syntheticId = 2_000_000L + card.id
                val alreadyNotifiedToday = "$syntheticId:$todayYmd" in prefs.notifiedRecurringKeys

                if (eval.shouldNotifyNow && !paidThisMonth && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)) {
                    postItemDueNotification(
                        context = appContext,
                        notifId = notificationIdForCard(card.id),
                        itemType = ReminderItemType.CARD,
                        itemId = card.id,
                        curYm = curYm,
                        title = "${duePrefix(eval.daysUntilDue)}: ${card.name} Bill (${MoneyUtils.formatMoney(card.outstanding, prefs.currency)})",
                        body = "${dueBodyLine(eval, monthName)} Tap Open to pay from your bank account.",
                        openExtraKey = EXTRA_PAY_CARD_ID
                    )
                    prefsRepo.markRecurringNotified(syntheticId, todayYmd)
                    count++
                }
            }

            // 4. Insurance premiums
            for (ins in insurances) {
                val key = ReminderPlannerEngine.itemKey(ReminderItemType.INSURANCE, ins.id)
                val cfg = prefs.itemReminderConfigs[key]
                    ?: ItemReminderConfig(itemKey = key, enabled = true, daysBefore = 3, hour = prefs.recurringReminderHour)
                if (!cfg.enabled) continue
                if (!ReminderPlannerEngine.isHourReached(curHour, cfg.hour, forceIncludeAlreadyNotifiedToday)) continue
                val dueYmd = ins.nextDueDate.trim().take(10)
                if (ReminderPlannerEngine.parseYmdTriple(dueYmd) == null) continue
                val eval = ReminderPlannerEngine.evaluateSingleDueDate(
                    todayYmd = todayYmd,
                    dueYmd = dueYmd,
                    daysBefore = cfg.daysBefore,
                    snoozedUntilYmd = cfg.snoozedUntilYmd
                )
                val syntheticId = 3_000_000L + ins.id
                val alreadyNotifiedToday = "$syntheticId:$todayYmd" in prefs.notifiedRecurringKeys
                if (eval.shouldNotifyNow && (forceIncludeAlreadyNotifiedToday || !alreadyNotifiedToday)) {
                    postItemDueNotification(
                        context = appContext,
                        notifId = notificationIdForInsurance(ins.id),
                        itemType = ReminderItemType.INSURANCE,
                        itemId = ins.id,
                        curYm = curYm,
                        title = "${duePrefix(eval.daysUntilDue)}: ${ins.name} (${MoneyUtils.formatMoney(ins.premiumAmount, prefs.currency)})",
                        body = "${ins.type} policy (${ins.frequency}) due ${MoneyUtils.formatDisplayDate(dueYmd)}.",
                        openExtraKey = EXTRA_PAY_INSURANCE_ID
                    )
                    prefsRepo.markRecurringNotified(syntheticId, todayYmd)
                    count++
                }
            }
        }

        // 5. Budget alerts at 80% and 100%
        if (prefs.budgetAlertsEnabled) {
            val budgetAlerts = ReminderPlannerEngine.evaluateBudgetAlerts(
                categories = categories,
                transactions = allTxs,
                year = curYear,
                monthZeroBased = curMonth,
                alreadyNotifiedKeys = if (forceIncludeAlreadyNotifiedToday) emptySet() else prefs.notifiedBudgetKeys
            )
            for (alert in budgetAlerts) {
                postBudgetAlertNotification(appContext, alert, prefs.currency)
                prefsRepo.markBudgetAlertNotified(alert.alertKey)
                count++
            }
        }

        // 6. Optional Daily Summary
        if (prefs.dailySummaryEnabled &&
            ReminderPlannerEngine.isHourReached(curHour, prefs.dailySummaryHour, forceIncludeAlreadyNotifiedToday) &&
            (forceIncludeAlreadyNotifiedToday || prefs.lastDailySummaryYmd != todayYmd)
        ) {
            val todaySpend = allTxs
                .filter { it.date.startsWith(todayYmd) && FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.CONSUMPTION_EXPENSE }
                .sumOf { it.amount }
            val todayIncome = allTxs
                .filter { it.date.startsWith(todayYmd) && FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.INCOME }
                .sumOf { it.amount }
            postDailySummaryNotification(
                context = appContext,
                todaySpend = todaySpend,
                todayIncome = todayIncome,
                currency = prefs.currency
            )
            prefsRepo.markDailySummarySent(todayYmd)
            count++
        }

        // 7. Sample preview fallback when explicitly triggered via Test button
        if (count == 0 && sendSampleIfNoneDue) {
            count += postSamplePreviewNotification(
                context = appContext,
                allRecurring = allRecurring,
                activeLoans = activeLoans,
                activeCards = activeCards,
                insurances = insurances,
                curYm = curYm,
                monthName = monthName,
                currency = prefs.currency
            )
        }

        rescheduleAllReminders(appContext)
        count
    }

    private fun duePrefix(daysUntilDue: Int): String = when {
        daysUntilDue < 0 -> "Overdue"
        daysUntilDue == 0 -> "Due today"
        daysUntilDue == 1 -> "Due tomorrow"
        else -> "Due in $daysUntilDue days"
    }

    private fun dueBodyLine(eval: DueEvaluation, monthName: String): String = when {
        eval.daysUntilDue < 0 -> "Was due ${MoneyUtils.formatDisplayDate(eval.dueYmd)} for $monthName."
        eval.daysUntilDue == 0 -> "Due today (${MoneyUtils.formatDisplayDate(eval.dueYmd)}) for $monthName."
        else -> "Due on ${MoneyUtils.formatDisplayDate(eval.dueYmd)} ($monthName)."
    }

    private fun postSamplePreviewNotification(
        context: Context,
        allRecurring: List<RecurringEntity>,
        activeLoans: List<com.example.data.LoanEntity>,
        activeCards: List<com.example.data.CreditCardEntity>,
        insurances: List<InsuranceEntity>,
        curYm: Int,
        monthName: String,
        currency: String
    ): Int {
        when {
            allRecurring.isNotEmpty() -> {
                val rec = allRecurring.minBy { it.dayOfMonth }
                postItemDueNotification(
                    context = context,
                    notifId = notificationIdFor(rec.id),
                    itemType = ReminderItemType.RECURRING,
                    itemId = rec.id,
                    curYm = curYm,
                    title = "Reminder preview: ${rec.name} (${MoneyUtils.formatMoney(rec.amount, currency)})",
                    body = "Recurring bill reminder for $monthName. Actions: Mark paid, Snooze 1 day, or Open.",
                    openExtraKey = EXTRA_CONFIRM_RECURRING_ID
                )
                return 1
            }
            activeLoans.isNotEmpty() -> {
                val loan = activeLoans.minBy { it.dueDay }
                val emiAmt = min(loan.emi, loan.outstanding)
                postItemDueNotification(
                    context = context,
                    notifId = notificationIdForLoan(loan.id),
                    itemType = ReminderItemType.LOAN,
                    itemId = loan.id,
                    curYm = curYm,
                    title = "Reminder preview: ${loan.name} EMI (${MoneyUtils.formatMoney(emiAmt, currency)})",
                    body = "Loan EMI reminder for $monthName. Actions: Mark paid, Snooze 1 day, or Open.",
                    openExtraKey = EXTRA_PAY_LOAN_ID
                )
                return 1
            }
            activeCards.isNotEmpty() -> {
                val card = activeCards.minBy { it.dueDay }
                postItemDueNotification(
                    context = context,
                    notifId = notificationIdForCard(card.id),
                    itemType = ReminderItemType.CARD,
                    itemId = card.id,
                    curYm = curYm,
                    title = "Reminder preview: ${card.name} (${MoneyUtils.formatMoney(card.outstanding, currency)})",
                    body = "Credit card due reminder for $monthName. Actions: Mark paid, Snooze 1 day, or Open.",
                    openExtraKey = EXTRA_PAY_CARD_ID
                )
                return 1
            }
            insurances.isNotEmpty() -> {
                val ins = insurances.minBy { it.nextDueDate }
                postItemDueNotification(
                    context = context,
                    notifId = notificationIdForInsurance(ins.id),
                    itemType = ReminderItemType.INSURANCE,
                    itemId = ins.id,
                    curYm = curYm,
                    title = "Reminder preview: ${ins.name} (${MoneyUtils.formatMoney(ins.premiumAmount, currency)})",
                    body = "Insurance premium reminder due ${MoneyUtils.formatDisplayDate(ins.nextDueDate)}.",
                    openExtraKey = EXTRA_PAY_INSURANCE_ID
                )
                return 1
            }
            else -> return 0
        }
    }

    private fun postItemDueNotification(
        context: Context,
        notifId: Int,
        itemType: ReminderItemType,
        itemId: Long,
        curYm: Int,
        title: String,
        body: String,
        openExtraKey: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(openExtraKey, itemId)
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val itemKey = ReminderPlannerEngine.itemKey(itemType, itemId)
        val markPaidPi = actionPendingIntent(
            context = context,
            action = ACTION_MARK_DONE,
            itemType = itemType,
            itemId = itemId,
            itemKey = itemKey,
            notifId = notifId,
            ym = curYm,
            requestCode = notifId * 10 + 1
        )
        val snoozePi = actionPendingIntent(
            context = context,
            action = ACTION_SNOOZE_ONE_DAY,
            itemType = itemType,
            itemId = itemId,
            itemKey = itemKey,
            notifId = notifId,
            ym = curYm,
            requestCode = notifId * 10 + 2
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DUE_SOON)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, "Mark paid", markPaidPi)
            .addAction(0, "Snooze 1 day", snoozePi)
            .addAction(0, "Open", openPi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }

    private fun postBudgetAlertNotification(
        context: Context,
        alert: BudgetThresholdAlert,
        currency: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureNotificationChannel(context)

        val notifId = notificationIdForBudget(alert.categoryName, alert.thresholdPct)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(com.example.widget.TodaySpendWidgetProvider.EXTRA_WIDGET_ROUTE, com.example.widget.WidgetRoute.BUDGET)
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (alert.thresholdPct >= 100) {
            "Budget exceeded: ${alert.categoryName} (${String.format(Locale.US, "%.0f", alert.percentUsed)}%)"
        } else {
            "Budget alert: ${alert.categoryName} at ${String.format(Locale.US, "%.0f", alert.percentUsed)}%"
        }
        val body = "Spent ${MoneyUtils.formatMoney(alert.spentAmount, currency)} of ${MoneyUtils.formatMoney(alert.budgetLimit, currency)} monthly budget."

        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Ignore
        }
    }

    private fun postDailySummaryNotification(
        context: Context,
        todaySpend: Double,
        todayIncome: Double,
        currency: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureNotificationChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_DAILY_SUMMARY,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = buildString {
            append("Today's spend: ${MoneyUtils.formatMoney(todaySpend, currency)}")
            if (todayIncome > 0.0) {
                append(" · Income: ${MoneyUtils.formatMoney(todayIncome, currency)}")
            }
            append(". Tap to inspect today's activity.")
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY_SUMMARY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Daily Money Summary")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_DAILY_SUMMARY, notification)
        } catch (_: SecurityException) {
            // Ignore
        }
    }

    fun postLoggedConfirmation(context: Context, itemTitle: String, amountStr: String) {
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
        val notification = NotificationCompat.Builder(context, CHANNEL_DUE_SOON)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Payment recorded: $itemTitle")
            .setContentText("$amountStr logged and balances updated.")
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
        itemType: ReminderItemType,
        itemId: Long,
        itemKey: String,
        notifId: Int,
        ym: Int,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, RecurringActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ITEM_TYPE, itemType.prefix)
            putExtra(EXTRA_ITEM_ID, itemId)
            putExtra(EXTRA_ITEM_KEY, itemKey)
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_RECURRING_ID, itemId)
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
