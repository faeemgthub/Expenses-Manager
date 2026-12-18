package com.example

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferences
import com.example.data.CategoryEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.AlarmSchedulingMode
import com.example.domain.ItemReminderConfig
import com.example.domain.RecurringReminderManager
import com.example.domain.RecurringReminderReceiver
import com.example.domain.ReminderItemType
import com.example.domain.ReminderPlannerEngine
import com.example.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReliableRemindersTest {

    @Test
    fun dueDateClampsMonthEndAndRespectsLeapYears() {
        // Leap year Feb 2024 has 29 days
        assertEquals("2024-02-29", ReminderPlannerEngine.dueDateForMonth(2024, 2, 29))
        assertEquals("2024-02-29", ReminderPlannerEngine.dueDateForMonth(2024, 2, 31))
        // Non-leap year Feb 2025 has 28 days
        assertEquals("2025-02-28", ReminderPlannerEngine.dueDateForMonth(2025, 2, 29))
        assertEquals("2025-02-28", ReminderPlannerEngine.dueDateForMonth(2025, 2, 31))
        // April has 30 days
        assertEquals("2026-04-30", ReminderPlannerEngine.dueDateForMonth(2026, 4, 31))
    }

    @Test
    fun monthlyDueWindowCrossesMonthAndYearBoundariesCleanly() {
        // Due day = 2nd of March, 3 days before = Feb 28 in leap year 2024
        val leapEval = ReminderPlannerEngine.evaluateMonthlyDueWindow(
            todayYmd = "2024-02-28",
            dueDay = 2,
            daysBefore = 3
        )
        assertEquals("2024-03-02", leapEval.dueYmd)
        assertEquals(3, leapEval.daysUntilDue)
        assertTrue(leapEval.isInWindow)
        assertTrue(leapEval.shouldNotifyNow)

        // Due day = 2nd of March, 3 days before = Feb 27 in non-leap year 2025
        val nonLeapEval = ReminderPlannerEngine.evaluateMonthlyDueWindow(
            todayYmd = "2025-02-27",
            dueDay = 2,
            daysBefore = 3
        )
        assertEquals("2025-03-02", nonLeapEval.dueYmd)
        assertEquals(3, nonLeapEval.daysUntilDue)
        assertTrue(nonLeapEval.isInWindow)
        assertTrue(nonLeapEval.shouldNotifyNow)

        // Due day = 2nd of Jan 2027, 5 days before = 2026-12-28
        val yearBoundaryEval = ReminderPlannerEngine.evaluateMonthlyDueWindow(
            todayYmd = "2026-12-28",
            dueDay = 2,
            daysBefore = 5
        )
        assertEquals("2027-01-02", yearBoundaryEval.dueYmd)
        assertEquals(5, yearBoundaryEval.daysUntilDue)
        assertTrue(yearBoundaryEval.shouldNotifyNow)
    }

    @Test
    fun snoozeOneDaySuppressesTodayAndWakesNextDay() {
        val today = "2026-04-10"
        val tomorrow = ReminderPlannerEngine.addDaysToYmd(today, 1)
        assertEquals("2026-04-11", tomorrow)

        val suppressed = ReminderPlannerEngine.evaluateMonthlyDueWindow(
            todayYmd = today,
            dueDay = 10,
            daysBefore = 2,
            snoozedUntilYmd = tomorrow
        )
        assertTrue(suppressed.isInWindow)
        assertTrue(suppressed.isSnoozedToday)
        assertFalse(suppressed.shouldNotifyNow)

        val woken = ReminderPlannerEngine.evaluateMonthlyDueWindow(
            todayYmd = tomorrow,
            dueDay = 10,
            daysBefore = 2,
            snoozedUntilYmd = tomorrow
        )
        assertTrue(woken.isInWindow)
        assertFalse(woken.isSnoozedToday)
        assertTrue(woken.shouldNotifyNow)
    }

    @Test
    fun budgetAlertsTriggerAt80And100PercentExcludingNonConsumptionTxs() {
        val cats = listOf(
            CategoryEntity(name = "Food", emoji = "🍔", colorHex = "#E99A70", budgetLimit = 10000.0),
            CategoryEntity(name = "Bills", emoji = "🧾", colorHex = "#64B5F6", budgetLimit = 5000.0),
            CategoryEntity(name = "Misc", emoji = "✨", colorHex = "#999999", budgetLimit = 0.0)
        )
        val txs = listOf(
            TransactionEntity(
                id = 1L, amount = 8500.0, category = "Food", isIncome = false,
                note = "Groceries", tags = "", date = "2026-04-05", paymentMode = "a:1"
            ),
            // EMI / investment / card payment in Bills should NOT trigger Food/Bills consumption budget alert
            TransactionEntity(
                id = 2L, amount = 4900.0, category = "Bills", isIncome = false,
                note = "SBI Card bill", tags = "card-payment,card:1", date = "2026-04-06", paymentMode = "a:1",
                txKind = TransactionKind.CREDIT_CARD_PAYMENT.name
            ),
            TransactionEntity(
                id = 3L, amount = 2000.0, category = "Food", isIncome = false,
                note = "Dinner", tags = "", date = "2026-04-07", paymentMode = "a:1"
            )
        )

        val alerts = ReminderPlannerEngine.evaluateBudgetAlerts(
            categories = cats,
            transactions = txs,
            year = 2026,
            monthZeroBased = Calendar.APRIL
        )
        // Food = 8500 + 2000 = 10500 (105%) -> 100% alert; Bills = 0 consumption
        assertEquals(1, alerts.size)
        assertEquals("Food", alerts.first().categoryName)
        assertEquals(100, alerts.first().thresholdPct)
        assertEquals("2026-04|Food|100", alerts.first().alertKey)

        // Already notified -> deduplicated
        val deduped = ReminderPlannerEngine.evaluateBudgetAlerts(
            categories = cats,
            transactions = txs,
            year = 2026,
            monthZeroBased = Calendar.APRIL,
            alreadyNotifiedKeys = setOf("2026-04|Food|100")
        )
        assertTrue(deduped.isEmpty())
    }

    @Test
    fun itemReminderConfigJsonRoundTripAndAlarmHourSelection() {
        val configs = mapOf(
            "LOAN:3" to ItemReminderConfig(
                itemKey = "LOAN:3",
                enabled = true,
                daysBefore = 3,
                hour = 18,
                snoozedUntilYmd = "2026-04-12"
            ),
            "INSURANCE:7" to ItemReminderConfig(
                itemKey = "INSURANCE:7",
                enabled = false,
                daysBefore = 7,
                hour = 8,
                snoozedUntilYmd = ""
            )
        )
        val encoded = ReminderPlannerEngine.encodeConfigsJson(configs)
        val decoded = ReminderPlannerEngine.decodeConfigsJson(encoded)
        assertEquals(configs.size, decoded.size)
        assertEquals(configs["LOAN:3"], decoded["LOAN:3"])
        assertEquals(configs["INSURANCE:7"], decoded["INSURANCE:7"])

        val hours = ReminderPlannerEngine.collectScheduledHours(
            defaultHour = 9,
            configs = decoded,
            loans = listOf(LoanEntity(id = 3, name = "Home", originalAmount = 100000.0, outstanding = 80000.0, interestRate = 8.5, emi = 5000.0, dueDay = 5)),
            cards = listOf(CreditCardEntity(id = 1, name = "SBI", creditLimit = 50000.0, outstanding = 2000.0, dueDay = 15)),
            insurances = listOf(InsuranceEntity(id = 7, name = "Term", type = "Term Life", premiumAmount = 12000.0, frequency = "Yearly", nextDueDate = "2026-05-01")),
            recurring = listOf(RecurringEntity(id = 2, name = "Internet", amount = 999.0, category = "Bills", dayOfMonth = 10)),
            dailySummaryEnabled = true,
            dailySummaryHour = 20
        )
        // LOAN:3 is enabled at 18h, INSURANCE:7 is muted so 8h is NOT included, daily summary adds 20h
        assertTrue(9 in hours)
        assertTrue(18 in hours)
        assertTrue(20 in hours)
        assertFalse(8 in hours)

        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.APRIL, 10, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nextMs = ReminderPlannerEngine.nextAlarmTriggerMillis(cal.timeInMillis, hours)
        val nextCal = Calendar.getInstance().apply { timeInMillis = nextMs }
        assertEquals(Calendar.APRIL, nextCal.get(Calendar.MONTH))
        assertEquals(10, nextCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(18, nextCal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun notificationChannelsCreatedForDueSoonBudgetAlertsAndDailySummary() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        RecurringReminderManager.ensureNotificationChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val dueSoon = nm.getNotificationChannel(RecurringReminderManager.CHANNEL_DUE_SOON)
            val budget = nm.getNotificationChannel(RecurringReminderManager.CHANNEL_BUDGET_ALERTS)
            val summary = nm.getNotificationChannel(RecurringReminderManager.CHANNEL_DAILY_SUMMARY)
            assertNotNull(dueSoon)
            assertNotNull(budget)
            assertNotNull(summary)
            assertEquals("Due soon", dueSoon.name.toString())
            assertEquals("Budget alerts", budget.name.toString())
            assertEquals("Daily summary", summary.name.toString())
        }
    }

    @Test
    fun exactAlarmSchedulingRequiresOptInAndPermissionWithSafeInexactFallback() {
        assertEquals(
            AlarmSchedulingMode.INEXACT,
            RecurringReminderManager.resolveAlarmSchedulingMode(exactAlarmPreferred = false, canScheduleExact = false)
        )
        assertEquals(
            AlarmSchedulingMode.INEXACT,
            RecurringReminderManager.resolveAlarmSchedulingMode(exactAlarmPreferred = false, canScheduleExact = true)
        )
        assertEquals(
            AlarmSchedulingMode.INEXACT,
            RecurringReminderManager.resolveAlarmSchedulingMode(exactAlarmPreferred = true, canScheduleExact = false)
        )
        assertEquals(
            AlarmSchedulingMode.EXACT,
            RecurringReminderManager.resolveAlarmSchedulingMode(exactAlarmPreferred = true, canScheduleExact = true)
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context,
            9001,
            Intent(context, RecurringReminderReceiver::class.java).apply { action = RecurringReminderManager.ACTION_CHECK_REMINDERS },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = System.currentTimeMillis() + 3_600_000L
        assertEquals(
            AlarmSchedulingMode.INEXACT,
            RecurringReminderManager.scheduleWakeupAlarm(am, triggerAt, pi, exactAlarmPreferred = false, canScheduleExact = true)
        )
        assertEquals(
            AlarmSchedulingMode.INEXACT,
            RecurringReminderManager.scheduleWakeupAlarm(am, triggerAt, pi, exactAlarmPreferred = true, canScheduleExact = false)
        )
    }

    @Test
    fun snoozeOneDayAcrossMonthEndAndLeapYearFeb29WorksCleanly() {
        assertEquals("2026-02-01", ReminderPlannerEngine.addDaysToYmd("2026-01-31", 1))
        assertEquals("2024-02-29", ReminderPlannerEngine.addDaysToYmd("2024-02-28", 1))
        assertEquals("2024-03-01", ReminderPlannerEngine.addDaysToYmd("2024-02-29", 1))
        assertEquals("2025-03-01", ReminderPlannerEngine.addDaysToYmd("2025-02-28", 1))
        assertEquals("2027-01-01", ReminderPlannerEngine.addDaysToYmd("2026-12-31", 1))
    }

    @Test
    fun nextAlarmTriggerFollowsTimeZoneHourChanges() {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            val nowMs = 1_775_800_000_000L // fixed epoch instant
            val kolkataTrigger = ReminderPlannerEngine.nextAlarmTriggerMillis(nowMs, setOf(9))
            val kolkataCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply { timeInMillis = kolkataTrigger }
            assertEquals(9, kolkataCal.get(Calendar.HOUR_OF_DAY))

            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val utcTrigger = ReminderPlannerEngine.nextAlarmTriggerMillis(nowMs, setOf(9))
            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcTrigger }
            assertEquals(9, utcCal.get(Calendar.HOUR_OF_DAY))
            assertTrue(kolkataTrigger != utcTrigger)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun reminderHealthReportSurfacesChannelsAndExactAlarmOptInStatus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reportDefault = RecurringReminderManager.getReminderHealthReport(context, AppPreferences())
        assertEquals(3, reportDefault.channels.size)
        assertFalse(reportDefault.exactAlarmPreferred)
        assertFalse(reportDefault.exactAlarmActive)

        val reportOptIn = RecurringReminderManager.getReminderHealthReport(context, AppPreferences(exactAlarmPreferred = true))
        assertTrue(reportOptIn.exactAlarmPreferred)
    }
}
