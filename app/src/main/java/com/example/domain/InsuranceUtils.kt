package com.example.domain

import com.example.data.InsuranceEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object InsuranceUtils {
    val INSURANCE_TYPES = listOf(
        "Health",
        "Term",
        "Home Loan",
        "Vehicle",
        "Life",
        "Travel",
        "Other"
    )

    val FREQUENCIES = listOf(
        "Yearly",
        "Half-Yearly",
        "Quarterly",
        "Monthly",
        "One-Time"
    )

    data class InsuranceDueInfo(
        val daysUntil: Int?,
        val label: String,
        val isUrgent: Boolean,
        val isOverdue: Boolean
    )

    data class InsurancePortfolioSummary(
        val policyCount: Int,
        val totalCoverage: Double,
        val annualPremium: Double,
        val monthlyEquivalent: Double,
        val dueSoonCount: Int
    )

    fun frequencyShortSuffix(frequency: String): String = when (frequency.trim().lowercase(Locale.US)) {
        "monthly" -> "/mo"
        "quarterly" -> "/qtr"
        "half-yearly", "semi-annual", "semi-annually" -> "/6m"
        "yearly", "annual", "annually" -> "/yr"
        "one-time", "single" -> " one-time"
        else -> "/yr"
    }

    fun annualizedPremium(premium: Double, frequency: String): Double {
        if (premium <= 0.0) return 0.0
        val mult = when (frequency.trim().lowercase(Locale.US)) {
            "monthly" -> 12.0
            "quarterly" -> 4.0
            "half-yearly", "semi-annual", "semi-annually" -> 2.0
            "yearly", "annual", "annually" -> 1.0
            "one-time", "single" -> 0.0
            else -> 1.0
        }
        return MoneyUtils.round2(premium * mult)
    }

    fun monthlyEquivalent(premium: Double, frequency: String): Double {
        val annual = annualizedPremium(premium, frequency)
        return if (annual <= 0.0) 0.0 else MoneyUtils.round2(annual / 12.0)
    }

    fun parseYmdToCalendar(ymd: String): Calendar? {
        val clean = ymd.trim().take(10)
        val parts = clean.split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..31) return null
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m - 1)
            set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun advanceDueDate(currentYmd: String, frequency: String, fallbackTodayYmd: String = MoneyUtils.todayYmd()): String {
        val freqLower = frequency.trim().lowercase(Locale.US)
        if (freqLower == "one-time" || freqLower == "single") return currentYmd.trim()
        val base = parseYmdToCalendar(currentYmd) ?: parseYmdToCalendar(fallbackTodayYmd) ?: return ""
        when (freqLower) {
            "monthly" -> base.add(Calendar.MONTH, 1)
            "quarterly" -> base.add(Calendar.MONTH, 3)
            "half-yearly", "semi-annual", "semi-annually" -> base.add(Calendar.MONTH, 6)
            else -> base.add(Calendar.YEAR, 1)
        }
        return MoneyUtils.formatYmd(
            base.get(Calendar.YEAR),
            base.get(Calendar.MONTH),
            base.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun dueInfo(
        nextDueDate: String,
        frequency: String,
        todayYmd: String = MoneyUtils.todayYmd()
    ): InsuranceDueInfo {
        if (frequency.equals("One-Time", ignoreCase = true)) {
            return InsuranceDueInfo(
                daysUntil = null,
                label = "Single premium · Active",
                isUrgent = false,
                isOverdue = false
            )
        }
        val dueCal = parseYmdToCalendar(nextDueDate)
            ?: return InsuranceDueInfo(
                daysUntil = null,
                label = "No renewal date set",
                isUrgent = false,
                isOverdue = false
            )
        val todayCal = parseYmdToCalendar(todayYmd) ?: Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMs = dueCal.timeInMillis - todayCal.timeInMillis
        val days = TimeUnit.MILLISECONDS.toDays(diffMs).toInt()
        val displayDate = MoneyUtils.formatDisplayDate(
            MoneyUtils.formatYmd(
                dueCal.get(Calendar.YEAR),
                dueCal.get(Calendar.MONTH),
                dueCal.get(Calendar.DAY_OF_MONTH)
            )
        )

        return when {
            days < 0 -> InsuranceDueInfo(
                daysUntil = days,
                label = "Overdue ${abs(days)}d · $displayDate",
                isUrgent = true,
                isOverdue = true
            )
            days == 0 -> InsuranceDueInfo(
                daysUntil = 0,
                label = "Due today · $displayDate",
                isUrgent = true,
                isOverdue = false
            )
            days == 1 -> InsuranceDueInfo(
                daysUntil = 1,
                label = "Due tomorrow · $displayDate",
                isUrgent = true,
                isOverdue = false
            )
            days <= 30 -> InsuranceDueInfo(
                daysUntil = days,
                label = "Due in ${days}d · $displayDate",
                isUrgent = days <= 15,
                isOverdue = false
            )
            else -> InsuranceDueInfo(
                daysUntil = days,
                label = "Renews $displayDate",
                isUrgent = false,
                isOverdue = false
            )
        }
    }

    fun summarizePortfolio(
        insurances: List<InsuranceEntity>,
        todayYmd: String = MoneyUtils.todayYmd()
    ): InsurancePortfolioSummary {
        val totalCover = MoneyUtils.round2(insurances.sumOf { it.coverageAmount.coerceAtLeast(0.0) })
        val totalAnnual = MoneyUtils.round2(insurances.sumOf { annualizedPremium(it.premiumAmount, it.frequency) })
        val monthlyEq = if (totalAnnual <= 0.0) 0.0 else MoneyUtils.round2(totalAnnual / 12.0)
        val dueSoon = insurances.count {
            val info = dueInfo(it.nextDueDate, it.frequency, todayYmd)
            info.isUrgent || info.isOverdue
        }
        return InsurancePortfolioSummary(
            policyCount = insurances.size,
            totalCoverage = totalCover,
            annualPremium = totalAnnual,
            monthlyEquivalent = monthlyEq,
            dueSoonCount = dueSoon
        )
    }
}
