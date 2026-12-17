package com.example.domain

import com.example.data.CategoryEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.min

enum class ReminderItemType(val prefix: String, val label: String) {
    LOAN("LOAN", "Loan EMI"),
    CARD("CARD", "Credit Card"),
    INSURANCE("INSURANCE", "Insurance"),
    RECURRING("RECURRING", "Recurring Bill")
}

data class ItemReminderConfig(
    val itemKey: String,
    val enabled: Boolean = true,
    val daysBefore: Int = 0,
    val hour: Int = 9,
    val snoozedUntilYmd: String = ""
)

data class DueEvaluation(
    val dueYmd: String,
    val triggerYmd: String,
    val daysUntilDue: Int,
    val isInWindow: Boolean,
    val isOverdue: Boolean,
    val isDueToday: Boolean,
    val isSnoozedToday: Boolean,
    val shouldNotifyNow: Boolean
)

data class BudgetThresholdAlert(
    val categoryName: String,
    val budgetLimit: Double,
    val spentAmount: Double,
    val percentUsed: Double,
    val thresholdPct: Int, // 80 or 100
    val alertKey: String   // "<yyyy-MM>|<cat>|<80|100>"
)

/**
 * Pure deterministic engine for due-date calculation, leap-year/month-end day clamping,
 * days-before trigger windows, snooze handling, next-alarm selection, and 80%/100% budget alerts.
 */
object ReminderPlannerEngine {

    fun itemKey(type: ReminderItemType, id: Long): String = "${type.prefix}:$id"

    fun parseItemKey(itemKey: String): Pair<ReminderItemType, Long>? {
        val parts = itemKey.split(":")
        if (parts.size != 2) return null
        val type = ReminderItemType.entries.firstOrNull { it.prefix == parts[0] } ?: return null
        val id = parts[1].toLongOrNull() ?: return null
        return type to id
    }

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun daysInMonth(year: Int, monthOneBased: Int): Int = when (monthOneBased) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 30
    }

    fun parseYmdTriple(ymd: String): Triple<Int, Int, Int>? {
        val clean = ymd.trim().take(10)
        if (clean.length != 10 || clean[4] != '-' || clean[7] != '-') return null
        val y = clean.substring(0, 4).toIntOrNull() ?: return null
        val m = clean.substring(5, 7).toIntOrNull() ?: return null
        val d = clean.substring(8, 10).toIntOrNull() ?: return null
        if (y !in 1900..2200 || m !in 1..12) return null
        val maxD = daysInMonth(y, m)
        if (d !in 1..maxD) return null
        return Triple(y, m, d)
    }

    fun formatYmdOneBased(year: Int, monthOneBased: Int, day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, monthOneBased, day)

    /**
     * Computes exact due date `yyyy-MM-dd` in the specified calendar month, clamping days 29..31
     * cleanly to 28/29 in February or 30 in 30-day months.
     */
    fun dueDateForMonth(year: Int, monthOneBased: Int, dueDay: Int): String {
        val maxD = daysInMonth(year, monthOneBased)
        val clamped = min(dueDay.coerceAtLeast(1), maxD)
        return formatYmdOneBased(year, monthOneBased, clamped)
    }

    /** Exact Gregorian day arithmetic without timezone drift. */
    fun addDaysToYmd(ymd: String, deltaDays: Int): String {
        val (y, m, d) = parseYmdTriple(ymd) ?: return ymd
        val cal = GregorianCalendar(y, m - 1, d).apply {
            isLenient = true
            add(Calendar.DAY_OF_MONTH, deltaDays)
        }
        return formatYmdOneBased(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    /** Exact whole-day difference: `toYmd - fromYmd` (positive when `toYmd` is in the future). */
    fun diffDays(fromYmd: String, toYmd: String): Int {
        val (fy, fm, fd) = parseYmdTriple(fromYmd) ?: return 0
        val (ty, tm, td) = parseYmdTriple(toYmd) ?: return 0
        val fromEpoch = epochDay(fy, fm, fd)
        val toEpoch = epochDay(ty, tm, td)
        return (toEpoch - fromEpoch).toInt()
    }

    private fun epochDay(year: Int, monthOneBased: Int, day: Int): Long {
        // Howard Hinnant civil-from-days formula (exact integer epoch day, zero DST issues)
        val y = year.toLong() - if (monthOneBased <= 2) 1L else 0L
        val era = (if (y >= 0) y else y - 399L) / 400L
        val yoe = y - era * 400L
        val doy = (153L * (monthOneBased + if (monthOneBased > 2) -3 else 9) + 2L) / 5L + day - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146097L + doe - 719468L
    }

    /**
     * Evaluates whether an upcoming monthly commitment (dayOfMonth `dueDay`) should fire on [todayYmd].
     * Checks both the current month's due date AND next month's due date (critical when `daysBefore > 0`
     * triggers e.g. Feb 27 for a March 2nd due date!).
     */
    fun evaluateMonthlyDueWindow(
        todayYmd: String,
        dueDay: Int,
        daysBefore: Int,
        snoozedUntilYmd: String = ""
    ): DueEvaluation {
        val (y, m, _) = parseYmdTriple(todayYmd) ?: return DueEvaluation(todayYmd, todayYmd, 0, false, false, false, false, false)
        val currentMonthDue = dueDateForMonth(y, m, dueDay)
        val nextMonthYear = if (m == 12) y + 1 else y
        val nextMonth = if (m == 12) 1 else m + 1
        val nextMonthDue = dueDateForMonth(nextMonthYear, nextMonth, dueDay)

        val currentEval = evaluateSingleDueDate(todayYmd, currentMonthDue, daysBefore, snoozedUntilYmd)
        val nextEval = evaluateSingleDueDate(todayYmd, nextMonthDue, daysBefore, snoozedUntilYmd)
        if (nextEval.isInWindow) return nextEval
        if (currentEval.isInWindow) return currentEval

        return currentEval
    }

    fun evaluateSingleDueDate(
        todayYmd: String,
        dueYmd: String,
        daysBefore: Int,
        snoozedUntilYmd: String = ""
    ): DueEvaluation {
        val safeDaysBefore = daysBefore.coerceIn(0, 30)
        val triggerYmd = addDaysToYmd(dueYmd, -safeDaysBefore)
        val daysUntil = diffDays(todayYmd, dueYmd)
        val inWindow = todayYmd >= triggerYmd
        val snoozed = snoozedUntilYmd.isNotBlank() && todayYmd < snoozedUntilYmd
        return DueEvaluation(
            dueYmd = dueYmd,
            triggerYmd = triggerYmd,
            daysUntilDue = daysUntil,
            isInWindow = inWindow,
            isOverdue = daysUntil < 0,
            isDueToday = daysUntil == 0,
            isSnoozedToday = snoozed,
            shouldNotifyNow = inWindow && !snoozed
        )
    }

    fun isHourReached(currentHour24: Int, targetHour24: Int, forceIgnoreHour: Boolean): Boolean =
        forceIgnoreHour || currentHour24 >= targetHour24.coerceIn(6, 22)

    /**
     * Evaluates category budget thresholds at 80% and 100% for the specified month using exact BigDecimal math
     * and the central consumption expense classifier.
     */
    fun evaluateBudgetAlerts(
        categories: List<CategoryEntity>,
        transactions: List<TransactionEntity>,
        year: Int,
        monthZeroBased: Int,
        alreadyNotifiedKeys: Set<String> = emptySet(),
        todayYmd: String = MoneyUtils.todayYmd()
    ): List<BudgetThresholdAlert> {
        val ymPrefix = MoneyUtils.yearMonthKey(year, monthZeroBased)
        val insights = BudgetPlannerEngine.evaluateCategoryBudgets(
            categories = categories,
            transactions = transactions,
            year = year,
            monthZeroBased = monthZeroBased,
            todayYmd = todayYmd
        )
        val alerts = mutableListOf<BudgetThresholdAlert>()
        for (ins in insights) {
            if (ins.effectiveBudget <= 0.0 || ins.spent <= 0.0) continue
            val catName = ins.category.name
            val pct = ins.percentUsed
            val periodKey = if (ins.period == BudgetPeriod.WEEKLY) "${ymPrefix}:${ins.periodLabel}" else ymPrefix

            if (pct >= 100.0) {
                val key100 = "$periodKey|$catName|100"
                val legacyKey100 = "$ymPrefix|$catName|100"
                if (key100 !in alreadyNotifiedKeys && legacyKey100 !in alreadyNotifiedKeys) {
                    alerts.add(
                        BudgetThresholdAlert(
                            categoryName = catName,
                            budgetLimit = ins.effectiveBudget,
                            spentAmount = ins.spent,
                            percentUsed = pct,
                            thresholdPct = 100,
                            alertKey = key100
                        )
                    )
                }
            } else if (pct >= 80.0) {
                val key80 = "$periodKey|$catName|80"
                val key100 = "$periodKey|$catName|100"
                val legacyKey80 = "$ymPrefix|$catName|80"
                val legacyKey100 = "$ymPrefix|$catName|100"
                if (key80 !in alreadyNotifiedKeys &&
                    key100 !in alreadyNotifiedKeys &&
                    legacyKey80 !in alreadyNotifiedKeys &&
                    legacyKey100 !in alreadyNotifiedKeys
                ) {
                    alerts.add(
                        BudgetThresholdAlert(
                            categoryName = catName,
                            budgetLimit = ins.effectiveBudget,
                            spentAmount = ins.spent,
                            percentUsed = pct,
                            thresholdPct = 80,
                            alertKey = key80
                        )
                    )
                }
            }
        }
        return alerts.sortedWith(
            compareByDescending<BudgetThresholdAlert> { it.thresholdPct }
                .thenByDescending { it.percentUsed }
        )
    }

    /**
     * Collects every active reminder hour across global default hour, per-item configs, and optional daily summary,
     * and computes the earliest next trigger timestamp strictly after `nowMillis + 60_000`.
     */
    fun nextAlarmTriggerMillis(nowMillis: Long, targetHours24: Set<Int>): Long {
        val validHours = targetHours24.map { it.coerceIn(6, 22) }.ifEmpty { listOf(9) }
        return validHours.minOf { h ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis + 60_000L) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            cal.timeInMillis
        }
    }

    fun collectScheduledHours(
        defaultHour: Int,
        configs: Map<String, ItemReminderConfig>,
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        insurances: List<InsuranceEntity>,
        recurring: List<RecurringEntity>,
        dailySummaryEnabled: Boolean,
        dailySummaryHour: Int
    ): Set<Int> {
        val hours = mutableSetOf(defaultHour.coerceIn(6, 22))
        if (dailySummaryEnabled) hours.add(dailySummaryHour.coerceIn(6, 22))
        loans.filter { it.outstanding > 0.0 && it.emi > 0.0 }.forEach { l ->
            val cfg = configs[itemKey(ReminderItemType.LOAN, l.id)]
            if (cfg == null || cfg.enabled) hours.add((cfg?.hour ?: defaultHour).coerceIn(6, 22))
        }
        cards.filter { it.outstanding > 0.0 }.forEach { c ->
            val cfg = configs[itemKey(ReminderItemType.CARD, c.id)]
            if (cfg == null || cfg.enabled) hours.add((cfg?.hour ?: defaultHour).coerceIn(6, 22))
        }
        insurances.filter { it.nextDueDate.isNotBlank() && it.premiumAmount > 0.0 }.forEach { ins ->
            val cfg = configs[itemKey(ReminderItemType.INSURANCE, ins.id)]
            if (cfg == null || cfg.enabled) hours.add((cfg?.hour ?: defaultHour).coerceIn(6, 22))
        }
        recurring.forEach { r ->
            val cfg = configs[itemKey(ReminderItemType.RECURRING, r.id)]
            if (cfg == null || cfg.enabled) hours.add((cfg?.hour ?: defaultHour).coerceIn(6, 22))
        }
        return hours
    }

    fun encodeConfigsJson(configs: Map<String, ItemReminderConfig>): String {
        val arr = JSONArray()
        configs.values.sortedBy { it.itemKey }.forEach { cfg ->
            arr.put(
                JSONObject().apply {
                    put("key", cfg.itemKey)
                    put("enabled", cfg.enabled)
                    put("daysBefore", cfg.daysBefore.coerceIn(0, 30))
                    put("hour", cfg.hour.coerceIn(6, 22))
                    put("snoozedUntil", cfg.snoozedUntilYmd)
                }
            )
        }
        return arr.toString()
    }

    fun decodeConfigsJson(raw: String?): Map<String, ItemReminderConfig> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val arr = JSONArray(raw)
            val map = linkedMapOf<String, ItemReminderConfig>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key").trim()
                if (key.isEmpty()) continue
                map[key] = ItemReminderConfig(
                    itemKey = key,
                    enabled = obj.optBoolean("enabled", true),
                    daysBefore = obj.optInt("daysBefore", 0).coerceIn(0, 30),
                    hour = obj.optInt("hour", 9).coerceIn(6, 22),
                    snoozedUntilYmd = obj.optString("snoozedUntil", "").trim()
                )
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
