package com.example.domain

import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.CategoryRuleEntity
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.round

object MoneyUtils {
    const val CATEGORY_SAVINGS_INVESTMENTS = "Savings & Investments"

    val DEFAULT_CATEGORIES = listOf(
        CategoryEntity("Food", "🍽️", "#F97316", 0.0, 0),
        CategoryEntity("Transport", "🚌", "#3B82F6", 0.0, 1),
        CategoryEntity("Shopping", "🛍️", "#EC4899", 0.0, 2),
        CategoryEntity("Bills", "💡", "#EAB308", 0.0, 3),
        CategoryEntity("Health", "💊", "#10B981", 0.0, 4),
        CategoryEntity("Fun", "🎬", "#8B5CF6", 0.0, 5),
        CategoryEntity("Other", "📦", "#64748B", 0.0, 6),
        CategoryEntity(CATEGORY_SAVINGS_INVESTMENTS, "📈", "#0EA5E9", 0.0, 7)
    )

    val ASSET_CATEGORIES = listOf(
        "Property",
        "Vehicle",
        "Gold",
        "Fixed Deposit",
        "PPF",
        "EPF",
        "NPS",
        "Mutual Funds",
        "Other"
    )

    val CATEGORY_COLORS = listOf(
        "Orange" to "#F97316",
        "Blue" to "#3B82F6",
        "Pink" to "#EC4899",
        "Yellow" to "#EAB308",
        "Green" to "#10B981",
        "Purple" to "#8B5CF6",
        "Slate" to "#64748B",
        "Sky" to "#0EA5E9",
        "Red" to "#EF4444",
        "Teal" to "#14B8A6",
        "Violet" to "#A855F7",
        "Lime" to "#84CC16"
    )

    val CURRENCIES = listOf("₹", "$", "€", "£")

    fun round2(value: Double): Double {
        if (value.isNaN() || value.isInfinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    /** Exact decimal addition avoiding IEEE-754 floating point drift on balances. */
    fun addMoney(a: Double, b: Double): Double {
        val bdA = if (a.isNaN() || a.isInfinite()) BigDecimal.ZERO else BigDecimal.valueOf(a)
        val bdB = if (b.isNaN() || b.isInfinite()) BigDecimal.ZERO else BigDecimal.valueOf(b)
        return bdA.add(bdB).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    /** Exact decimal subtraction avoiding IEEE-754 floating point drift on balances. */
    fun subMoney(a: Double, b: Double): Double {
        val bdA = if (a.isNaN() || a.isInfinite()) BigDecimal.ZERO else BigDecimal.valueOf(a)
        val bdB = if (b.isNaN() || b.isInfinite()) BigDecimal.ZERO else BigDecimal.valueOf(b)
        return bdA.subtract(bdB).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    private fun formatIndianInteger(value: Long): String {
        val digits = abs(value).toString()
        if (digits.length <= 3) return digits
        val lastThree = digits.takeLast(3)
        val rest = digits.dropLast(3)
        val sb = StringBuilder()
        val firstLen = if (rest.length % 2 == 0) 2 else 1
        var i = 0
        while (i < rest.length) {
            if (i > 0) sb.append(',')
            val step = if (i == 0) firstLen else 2
            sb.append(rest.substring(i, i + step))
            i += step
        }
        sb.append(',').append(lastThree)
        return sb.toString()
    }

    private fun formatGroupedInteger(value: Long, currency: String): String {
        if (currency == "₹") return formatIndianInteger(value)
        val df = DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US))
        return df.format(abs(value))
    }

    fun formatMoney(amount: Double, currency: String): String {
        val safe = if (amount.isNaN() || amount.isInfinite()) 0.0 else amount
        val bd = BigDecimal.valueOf(abs(safe)).setScale(2, RoundingMode.HALF_UP)
        val sign = if (safe < 0.0 && bd.signum() > 0) "-" else ""
        val plain = bd.toPlainString()
        val dotIdx = plain.indexOf('.')
        val intPart = (if (dotIdx >= 0) plain.substring(0, dotIdx) else plain).toLongOrNull() ?: 0L
        val fracPart = if (dotIdx >= 0) plain.substring(dotIdx + 1).trimEnd('0') else ""
        val intStr = formatGroupedInteger(intPart, currency)
        return if (fracPart.isEmpty()) "$sign$currency$intStr" else "$sign$currency$intStr.$fracPart"
    }

    /** Formats monetary amounts with exactly two decimal places everywhere (e.g., ₹448.60, ₹4,644.93). */
    fun formatMoneyExact2(amount: Double, currency: String): String {
        val safe = if (amount.isNaN() || amount.isInfinite()) 0.0 else amount
        val bd = BigDecimal.valueOf(abs(safe)).setScale(2, RoundingMode.HALF_UP)
        val sign = if (safe < 0.0 && bd.signum() > 0) "-" else ""
        val plain = bd.toPlainString()
        val parts = plain.split(".")
        val intPart = parts[0].toLongOrNull() ?: 0L
        val fracPart = parts.getOrElse(1) { "00" }.padEnd(2, '0').take(2)
        val intStr = formatGroupedInteger(intPart, currency)
        return "$sign$currency$intStr.$fracPart"
    }

    fun formatBigParts(amount: Double, currency: String): Triple<String, String, String> {
        val safe = if (amount.isNaN() || amount.isInfinite()) 0.0 else amount
        val bd = BigDecimal.valueOf(abs(safe)).setScale(2, RoundingMode.HALF_UP)
        val sign = if (safe < 0.0 && bd.signum() > 0) "-" else ""
        val plain = bd.toPlainString()
        val parts = plain.split(".")
        val intPart = parts[0].toLongOrNull() ?: 0L
        val fracPart = parts.getOrElse(1) { "00" }.padEnd(2, '0').take(2)
        return Triple("$sign$currency", formatGroupedInteger(intPart, currency), ".$fracPart")
    }

    /**
     * Formats large amounts using Indian numbering units instead of million/billion:
     * Crore (Cr) >= 1,00,00,000 · Lakh (L) >= 1,00,000 · Thousand (K) >= 1,000 · exact below 1,000.
     */
    fun formatCompactMoney(amount: Double, currency: String): String {
        val safe = if (amount.isNaN() || amount.isInfinite()) 0.0 else amount
        val v = abs(safe)
        if (v < 1_000.0) return formatMoney(safe, currency)
        val sign = if (safe < 0.0) "-" else ""

        val lakhsRounded = BigDecimal.valueOf(v / 100_000.0).setScale(2, RoundingMode.HALF_UP)
        if (v >= 10_000_000.0 || lakhsRounded >= BigDecimal("100")) {
            val crores = BigDecimal.valueOf(v / 10_000_000.0)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
            return "$sign$currency${crores}Cr"
        }

        val thousandsRounded = BigDecimal.valueOf(v / 1_000.0).setScale(2, RoundingMode.HALF_UP)
        if (v >= 100_000.0 || thousandsRounded >= BigDecimal("100")) {
            val lakhs = lakhsRounded.stripTrailingZeros().toPlainString()
            return "$sign$currency${lakhs}L"
        }

        val thousands = thousandsRounded.stripTrailingZeros().toPlainString()
        return "$sign$currency${thousands}K"
    }

    fun displayMoney(amount: Double, currency: String, hideBalances: Boolean, compact: Boolean = false): String {
        if (hideBalances) return "$currency••••"
        return if (compact) formatCompactMoney(amount, currency) else formatMoney(amount, currency)
    }

    fun timeOfDayGreeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Good morning."
            in 12..16 -> "Good afternoon."
            else -> "Good evening."
        }
    }

    fun monthNameOnly(year: Int, monthZeroBased: Int): String {
        val c = Calendar.getInstance()
        c.set(year, monthZeroBased, 1)
        return String.format(Locale.getDefault(), "%tB", c)
    }

    fun prevYearMonth(year: Int, monthZeroBased: Int): Pair<Int, Int> =
        if (monthZeroBased == 0) (year - 1) to 11 else year to (monthZeroBased - 1)

    fun pctChange(current: Double, previous: Double): Double? {
        if (previous <= 0.0) return null
        return ((current - previous) / previous) * 100.0
    }

    fun currencyCode(symbol: String): String = when (symbol) {
        "₹" -> "INR"
        "$" -> "USD"
        "€" -> "EUR"
        "£" -> "GBP"
        else -> symbol
    }

    /** Safe recursive-descent math expression evaluator supporting +, -, *, /, parentheses. */
    fun evalMathExpression(raw: String): Double? {
        val s = raw
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(",", "")
            .replace(" ", "")
        if (s.isEmpty() || !s.matches(Regex("""^[0-9+\-*/().]+$"""))) return null
        return try {
            val parser = ExprParser(s)
            val result = parser.parseExpression()
            if (parser.pos != s.length || result.isNaN() || result.isInfinite()) null
            else round2(result)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses user-entered decimal or currency-formatted strings (e.g., "1,00,000.50", "₹ 25,000")
     * safely without failing on locale grouping commas or leading currency symbols.
     */
    fun parseDecimalInput(raw: String): Double? {
        val cleaned = raw.trim()
            .replace(",", "")
            .replace("_", "")
            .replace(" ", "")
            .replace("₹", "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
        if (cleaned.isEmpty()) return null
        val parsed = cleaned.toDoubleOrNull() ?: return null
        return if (parsed.isNaN() || parsed.isInfinite()) null else parsed
    }

    private class ExprParser(private val s: String) {
        var pos = 0

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> break
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; x *= parseFactor() }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) return Double.NaN
                        x /= d
                    }
                    else -> break
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '+') { pos++; return parseFactor() }
            if (pos < s.length && s[pos] == '-') { pos++; return -parseFactor() }
            if (pos < s.length && s[pos] == '(') {
                pos++
                val x = parseExpression()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Unclosed (")
                pos++
                return x
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("Expected number")
            return s.substring(start, pos).toDouble()
        }
    }

    fun todayYmd(): String {
        val c = Calendar.getInstance()
        return formatYmd(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }

    fun yesterdayYmd(): String {
        val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }
        return formatYmd(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }

    data class LoanScheduleRow(
        val monthIndex: Int,
        val monthLabel: String,
        val payment: Double,
        val principalPart: Double,
        val interestPart: Double,
        val endingBalance: Double
    )

    data class LoanBreakdown(
        val originalPrincipal: Double,
        val outstanding: Double,
        val paidPrincipal: Double,
        val hasOriginalAmount: Boolean,
        val paidPct: Double,
        val remainingPct: Double,
        val monthsRemaining: Int?,
        val emiCoversInterest: Boolean,
        val remainingInterest: Double,
        val totalRemainingPayable: Double,
        val extraInterestPctOfRemaining: Double,
        val nextEmiInterest: Double,
        val nextEmiPrincipal: Double,
        val dailyInterestCost: Double,
        val monthlyInterestNow: Double,
        val payoffDateLabel: String,
        val tenureLabel: String,
        val fullTenureTotalInterest: Double?,
        val fullTenureTotalPayable: Double?,
        val upcomingSchedule: List<LoanScheduleRow>
    )

    data class PrepaymentImpact(
        val extraAmount: Double,
        val interestSaved: Double,
        val monthsSaved: Int,
        val newMonthsRemaining: Int,
        val newPayoffDateLabel: String
    )

    fun formatMonthsAsYearsMonths(months: Int): String {
        if (months <= 0) return "Paid off"
        val years = months / 12
        val remMonths = months % 12
        return when {
            years == 0 -> "${remMonths}m"
            remMonths == 0 -> "${years}y"
            else -> "${years}y ${remMonths}m"
        }
    }

    fun futureMonthYearLabel(monthsAhead: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.MONTH, monthsAhead.coerceAtLeast(0))
        return String.format(Locale.getDefault(), "%tb %tY", c, c)
    }

    fun loanMonthsRemaining(outstanding: Double, emi: Double, annualRatePct: Double): Int? {
        if (outstanding <= 0 || emi <= 0) return null
        val r = annualRatePct / 1200.0
        if (r <= 0.0) return ceil(outstanding / emi).toInt()
        val monthlyInterest = outstanding * r
        if (emi <= monthlyInterest) return null
        var rem = outstanding
        var months = 0
        while (rem > 0.01 && months < 600) {
            val interest = rem * r
            rem -= (emi - interest)
            months++
        }
        return months
    }

    /** Computes full remaining amortization, remaining %, extra interest, daily interest burn, and upcoming EMI split. */
    fun calculateLoanBreakdown(
        originalAmount: Double,
        outstanding: Double,
        emi: Double,
        annualRatePct: Double
    ): LoanBreakdown {
        val safeOut = outstanding.coerceAtLeast(0.0)
        val hasOrig = originalAmount > 0.0
        val baseOrig = if (hasOrig) maxOf(originalAmount, safeOut) else safeOut
        val paidPrincipal = if (hasOrig) round2((baseOrig - safeOut).coerceAtLeast(0.0)) else 0.0
        val remainingPct = if (baseOrig > 0.0) ((safeOut / baseOrig) * 100.0).coerceIn(0.0, 100.0) else 0.0
        val paidPct = if (baseOrig > 0.0) (100.0 - remainingPct).coerceIn(0.0, 100.0) else 100.0

        val monthlyRate = annualRatePct.coerceAtLeast(0.0) / 1200.0
        val monthlyInterestNow = round2(safeOut * monthlyRate)
        val dailyInterestCost = round2(safeOut * (annualRatePct.coerceAtLeast(0.0) / 100.0) / 365.0)

        if (safeOut <= 0.01) {
            return LoanBreakdown(
                originalPrincipal = baseOrig,
                outstanding = 0.0,
                paidPrincipal = baseOrig,
                hasOriginalAmount = hasOrig,
                paidPct = 100.0,
                remainingPct = 0.0,
                monthsRemaining = 0,
                emiCoversInterest = true,
                remainingInterest = 0.0,
                totalRemainingPayable = 0.0,
                extraInterestPctOfRemaining = 0.0,
                nextEmiInterest = 0.0,
                nextEmiPrincipal = 0.0,
                dailyInterestCost = 0.0,
                monthlyInterestNow = 0.0,
                payoffDateLabel = "Paid off",
                tenureLabel = "Paid off",
                fullTenureTotalInterest = null,
                fullTenureTotalPayable = null,
                upcomingSchedule = emptyList()
            )
        }

        val coversInterest = emi > 0.0 && (monthlyRate <= 0.0 || emi > monthlyInterestNow + 0.01)
        var rem = safeOut
        var months = 0
        var totalInterestRem = 0.0
        var totalPayableRem = 0.0
        val schedule = mutableListOf<LoanScheduleRow>()

        if (coversInterest) {
            while (rem > 0.01 && months < 600) {
                months++
                val interest = rem * monthlyRate
                val principalPart = min(rem, emi - interest)
                val payment = principalPart + interest
                rem = (rem - principalPart).coerceAtLeast(0.0)
                totalInterestRem += interest
                totalPayableRem += payment
                if (schedule.size < 6) {
                    schedule.add(
                        LoanScheduleRow(
                            monthIndex = months,
                            monthLabel = futureMonthYearLabel(months),
                            payment = round2(payment),
                            principalPart = round2(principalPart),
                            interestPart = round2(interest),
                            endingBalance = round2(rem)
                        )
                    )
                }
            }
        }

        val nextInt = monthlyInterestNow
        val nextPrin = if (emi > 0.0) {
            round2(min(safeOut, (emi - nextInt).coerceAtLeast(0.0)))
        } else 0.0

        val roundedRemInt = round2(totalInterestRem)
        val roundedRemTotal = round2(if (coversInterest) totalPayableRem else safeOut)
        val extraPct = if (safeOut > 0.0 && coversInterest) (roundedRemInt / safeOut) * 100.0 else 0.0

        // Estimate full-tenure original interest if original amount & valid EMI are known
        var fullInt: Double? = null
        var fullPayable: Double? = null
        if (hasOrig && emi > 0.0 && (monthlyRate <= 0.0 || emi > baseOrig * monthlyRate + 0.01)) {
            var rFull = baseOrig
            var mFull = 0
            var intFull = 0.0
            while (rFull > 0.01 && mFull < 600) {
                mFull++
                val i = rFull * monthlyRate
                val p = min(rFull, emi - i)
                rFull = (rFull - p).coerceAtLeast(0.0)
                intFull += i
            }
            if (rFull <= 0.01) {
                fullInt = round2(intFull)
                fullPayable = round2(baseOrig + intFull)
            }
        }

        return LoanBreakdown(
            originalPrincipal = baseOrig,
            outstanding = safeOut,
            paidPrincipal = paidPrincipal,
            hasOriginalAmount = hasOrig,
            paidPct = paidPct,
            remainingPct = remainingPct,
            monthsRemaining = if (coversInterest) months else null,
            emiCoversInterest = coversInterest,
            remainingInterest = roundedRemInt,
            totalRemainingPayable = roundedRemTotal,
            extraInterestPctOfRemaining = extraPct,
            nextEmiInterest = nextInt,
            nextEmiPrincipal = nextPrin,
            dailyInterestCost = dailyInterestCost,
            monthlyInterestNow = monthlyInterestNow,
            payoffDateLabel = if (coversInterest) futureMonthYearLabel(months) else "EMI too low",
            tenureLabel = if (coversInterest) formatMonthsAsYearsMonths(months) else "—",
            fullTenureTotalInterest = fullInt,
            fullTenureTotalPayable = fullPayable,
            upcomingSchedule = schedule
        )
    }

    /** Simulates how much extra interest and tenure months a one-time prepayment saves. */
    fun simulateLoanPrepayment(
        outstanding: Double,
        emi: Double,
        annualRatePct: Double,
        extraPayment: Double
    ): PrepaymentImpact? {
        if (outstanding <= 0.01 || emi <= 0.0 || extraPayment <= 0.0) return null
        val base = calculateLoanBreakdown(outstanding, outstanding, emi, annualRatePct)
        val baseMonths = base.monthsRemaining ?: return null
        val newOut = (outstanding - extraPayment).coerceAtLeast(0.0)
        val after = calculateLoanBreakdown(newOut, newOut, emi, annualRatePct)
        val newMonths = after.monthsRemaining ?: 0
        val interestSaved = round2((base.remainingInterest - after.remainingInterest).coerceAtLeast(0.0))
        val monthsSaved = (baseMonths - newMonths).coerceAtLeast(0)
        return PrepaymentImpact(
            extraAmount = round2(min(extraPayment, outstanding)),
            interestSaved = interestSaved,
            monthsSaved = monthsSaved,
            newMonthsRemaining = newMonths,
            newPayoffDateLabel = if (newMonths == 0) "Paid off immediately" else futureMonthYearLabel(newMonths)
        )
    }

    fun currentYearMonth(): Pair<Int, Int> {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) to c.get(Calendar.MONTH)
    }

    fun formatYmd(year: Int, monthZeroBased: Int, day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, monthZeroBased + 1, day)

    fun yearMonthKey(year: Int, monthZeroBased: Int): String =
        String.format(Locale.US, "%04d-%02d", year, monthZeroBased + 1)

    fun daysInMonth(year: Int, monthZeroBased: Int): Int {
        val c = Calendar.getInstance()
        c.set(year, monthZeroBased, 1)
        return c.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun firstDayOfWeekInMonth(year: Int, monthZeroBased: Int): Int {
        val c = Calendar.getInstance()
        c.set(year, monthZeroBased, 1)
        return c.get(Calendar.DAY_OF_WEEK) - 1 // 0 = Sunday .. 6 = Saturday
    }

    fun clampDate(year: Int, monthZeroBased: Int, day: Int): Calendar {
        val c = Calendar.getInstance()
        c.set(Calendar.YEAR, year)
        c.set(Calendar.MONTH, monthZeroBased)
        c.set(Calendar.DAY_OF_MONTH, 1)
        val maxD = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        c.set(Calendar.DAY_OF_MONTH, min(day.coerceAtLeast(1), maxD))
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c
    }

    fun monthLongLabel(year: Int, monthZeroBased: Int): String {
        val c = Calendar.getInstance()
        c.set(year, monthZeroBased, 1)
        return String.format(Locale.getDefault(), "%tB %tY", c, c)
    }

    fun monthShortLabel(year: Int, monthZeroBased: Int): String {
        val c = Calendar.getInstance()
        c.set(year, monthZeroBased, 1)
        return String.format(Locale.getDefault(), "%tb", c)
    }

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun daysInMonthExact(year: Int, monthOneBased: Int): Int = when (monthOneBased) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 0
    }

    /** Strictly validates a canonical ISO YYYY-MM-DD string including leap-year boundaries. */
    fun isValidYmd(ymd: String): Boolean {
        val clean = ymd.trim().take(10)
        val parts = clean.split("-")
        if (parts.size != 3 || parts[0].length != 4 || parts[1].length != 2 || parts[2].length != 2) return false
        val y = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        val d = parts[2].toIntOrNull() ?: return false
        if (y !in 1900..2200 || m !in 1..12) return false
        return d in 1..daysInMonthExact(y, m)
    }

    /** Converts canonical YYYY-MM-DD into UTC midnight millis for Material 3 DatePicker without timezone shift. */
    fun ymdToUtcMillis(ymd: String): Long? {
        if (!isValidYmd(ymd)) return null
        val parts = ymd.trim().take(10).split("-")
        val y = parts[0].toInt()
        val m = parts[1].toInt() - 1
        val d = parts[2].toInt()
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(y, m, d, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    /** Converts Material 3 DatePicker UTC millis back into canonical YYYY-MM-DD without timezone drift. */
    fun utcMillisToYmd(utcMillis: Long): String {
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        return formatYmd(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    }

    /**
     * Converts canonical YYYY-MM-DD (or already formatted DD-MM-YYYY) into standardized user-facing DD-MM-YYYY.
     */
    fun formatDisplayDate(dateStr: String): String {
        val clean = dateStr.trim()
        if (clean.isEmpty()) return ""
        val isoPrefix = clean.take(10)
        if (isValidYmd(isoPrefix)) {
            val parts = isoPrefix.split("-")
            return "${parts[2]}-${parts[1]}-${parts[0]}"
        }
        val dmyRe = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""").matchEntire(clean)
        if (dmyRe != null) {
            val d = dmyRe.groupValues[1].toIntOrNull() ?: return clean
            val m = dmyRe.groupValues[2].toIntOrNull() ?: return clean
            val y = dmyRe.groupValues[3].toIntOrNull() ?: return clean
            if (y in 1900..2200 && m in 1..12 && d in 1..daysInMonthExact(y, m)) {
                return String.format(Locale.US, "%02d-%02d-%04d", d, m, y)
            }
        }
        return clean
    }

    /** Parses user-facing DD-MM-YYYY (or canonical YYYY-MM-DD) into validated canonical YYYY-MM-DD. */
    fun parseDmyToYmd(input: String): String? {
        val clean = input.trim()
        if (clean.isEmpty()) return null
        if (isValidYmd(clean)) return clean.take(10)
        val m = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""").matchEntire(clean) ?: return null
        val d = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val y = m.groupValues[3].toIntOrNull() ?: return null
        if (y !in 1900..2200 || mo !in 1..12 || d !in 1..daysInMonthExact(y, mo)) return null
        return formatYmd(y, mo - 1, d)
    }

    /** Formats an epoch timestamp to standardized DD-MM-YYYY. */
    fun formatTimestampDmy(epochMillis: Long): String {
        if (epochMillis <= 0L) return "—"
        return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date(epochMillis))
    }

    /** Formats an epoch timestamp to standardized DD-MM-YYYY, h:mm a. */
    fun formatTimestampDmyTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return "—"
        return SimpleDateFormat("dd-MM-yyyy, h:mm a", Locale.US).format(Date(epochMillis))
    }

    /** True if a transaction represents settling a credit card bill (internal debt transfer, not new expense). */
    fun isCardBillPayment(tx: TransactionEntity): Boolean {
        if (tx.tags.isBlank()) return false
        return tx.tags.split(",").any { it.trim().equals("card-payment", ignoreCase = true) }
    }

    /** True if a transaction is a true spending-category expense (excludes income, transfers, investments, loan EMIs, and card bills). */
    fun isOperatingExpense(tx: TransactionEntity): Boolean =
        FinancialAnalyticsEngine.isSpendingCategoryTransaction(tx)

    /** Extracts the linked credit card id from tags such as "card-payment,card:3". */
    fun extractCardIdFromTags(tags: String): Long? {
        if (tags.isBlank()) return null
        for (raw in tags.split(",")) {
            val token = raw.trim()
            if (token.startsWith("card:", ignoreCase = true)) {
                token.substring(5).trim().toLongOrNull()?.let { return it }
            }
        }
        return null
    }

    fun friendlyDateHeader(ymd: String): String {
        val clean = ymd.trim().take(10)
        if (!isValidYmd(clean)) return formatDisplayDate(ymd)
        val parts = clean.split("-")
        val c = Calendar.getInstance()
        c.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        val dow = String.format(Locale.getDefault(), "%ta", c)
        return "$dow, ${formatDisplayDate(clean)}"
    }

    /** Standardized app-wide human-readable date format: "Sun, 13 Dec". */
    fun formatShortDate(ymd: String): String {
        val clean = ymd.trim().take(10)
        if (!isValidYmd(clean)) return formatDisplayDate(ymd)
        val parts = clean.split("-")
        val c = Calendar.getInstance()
        c.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        return SimpleDateFormat("EEE, d MMM", Locale.US).format(c.time)
    }

    /** Compact day + month due date format: "3 Jan". */
    fun formatDueShortDate(ymd: String): String {
        val clean = ymd.trim().take(10)
        if (!isValidYmd(clean)) return formatDisplayDate(ymd)
        val parts = clean.split("-")
        val c = Calendar.getInstance()
        c.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        return SimpleDateFormat("d MMM", Locale.US).format(c.time)
    }

    fun todayDayOfMonth(): Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)

    data class DueInfo(val daysUntil: Int, val label: String)

    fun dueInfo(dayOfMonth: Int): DueInfo {
        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var target = clampDate(now.get(Calendar.YEAR), now.get(Calendar.MONTH), dayOfMonth)
        if (target.before(now)) {
            val nextM = now.get(Calendar.MONTH) + 1
            val y = now.get(Calendar.YEAR) + if (nextM > 11) 1 else 0
            target = clampDate(y, nextM % 12, dayOfMonth)
        }
        val days = round((target.timeInMillis - now.timeInMillis) / 86_400_000.0).toInt()
        val targetYmd = formatYmd(target.get(Calendar.YEAR), target.get(Calendar.MONTH), target.get(Calendar.DAY_OF_MONTH))
        val dateStr = formatDisplayDate(targetYmd)
        val prefix = when (days) {
            0 -> "Due today"
            1 -> "Due tomorrow"
            else -> "Due in $days days"
        }
        return DueInfo(days, "$prefix · $dateStr")
    }

    fun goalMonthlyNeed(saved: Double, target: Double, targetDateYmd: String, currency: String): String {
        if (saved >= target || targetDateYmd.isBlank()) return ""
        val parts = targetDateYmd.split("-")
        if (parts.size != 3) return ""
        val cal = Calendar.getInstance()
        cal.set(parts[0].toIntOrNull() ?: return "", (parts[1].toIntOrNull() ?: 1) - 1, parts[2].toIntOrNull() ?: 1)
        val monthsLeft = ceil((cal.timeInMillis - System.currentTimeMillis()) / 2_592_000_000.0).toInt().coerceAtLeast(1)
        return " · ${formatMoney((target - saved) / monthsLeft, currency)}/month"
    }

    fun ruleCategory(text: String, rules: List<CategoryRuleEntity>): String? {
        val lower = text.lowercase(Locale.getDefault())
        val sorted = rules.sortedByDescending { it.keyword.length }
        for (rule in sorted) {
            if (rule.keyword.isNotEmpty() && lower.contains(rule.keyword)) {
                return rule.categoryName
            }
        }
        return null
    }

    fun guessCategory(text: String, rules: List<CategoryRuleEntity>): String {
        ruleCategory(text, rules)?.let { return it }
        val s = text.lowercase(Locale.getDefault())
        val patterns = listOf(
            "Food" to Regex("swiggy|zomato|restaurant|cafe|coffee|starbucks|bakery|bistro|food|pizza|dominos|mcdonald|kfc|burger|blinkit|zepto|instamart|bigbasket|grocery"),
            "Transport" to Regex("uber|ola|rapido|irctc|metro|fuel|petrol|diesel|fastag|redbus|parking|toll"),
            "Shopping" to Regex("amazon|flipkart|myntra|ajio|mart|store|mall|decathlon|ikea"),
            "Bills" to Regex("electric|bescom|jio|airtel|recharge|bill|insurance|gas|broadband|wifi|water"),
            "Health" to Regex("pharma|apollo|hospital|clinic|medic|1mg|netmeds|doctor|lab"),
            "Fun" to Regex("netflix|prime|hotstar|spotify|bookmyshow|movie|cinema|pvr|inox")
        )
        for ((cat, regex) in patterns) {
            if (regex.containsMatchIn(s)) return cat
        }
        return "Other"
    }

    /** Parses a date from receipt OCR or freeform text into canonical YYYY-MM-DD. */
    fun parseFlexibleDate(msg: String): String {
        val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        var d = 0
        var mo = 0
        var y = 0
        val r1 = Regex("""\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{2,4})\b""").find(msg)
        if (r1 != null) {
            d = r1.groupValues[1].toIntOrNull() ?: 0
            mo = r1.groupValues[2].toIntOrNull() ?: 0
            y = r1.groupValues[3].toIntOrNull() ?: 0
        } else {
            val r2 = Regex("""\b(\d{1,2})[-/. ]?([A-Za-z]{3})[a-z]*[-/., ]*(\d{2,4})\b""").find(msg)
            if (r2 != null) {
                val idx = months.indexOf(r2.groupValues[2].lowercase(Locale.US))
                if (idx >= 0) {
                    d = r2.groupValues[1].toIntOrNull() ?: 0
                    mo = idx + 1
                    y = r2.groupValues[3].toIntOrNull() ?: 0
                }
            }
        }
        if (d <= 0 || y <= 0 || mo !in 1..12) return todayYmd()
        if (y < 100) y += 2000
        if (d > daysInMonthExact(y, mo)) return todayYmd()
        val cal = Calendar.getInstance()
        cal.set(y, mo - 1, d, 0, 0, 0)
        return if (cal.timeInMillis > System.currentTimeMillis() + 86_400_000L) todayYmd()
        else formatYmd(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    }

    fun parseCsv(text: String, rules: List<CategoryRuleEntity>): Pair<List<TransactionEntity>, String?> {
        val lines = text.split(Regex("""\r?\n""")).filter { it.trim().isNotEmpty() }
        if (lines.size < 2) return emptyList<TransactionEntity>() to "No rows found"

        fun splitLine(line: String): List<String> {
            val cols = mutableListOf<String>()
            val sb = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (c == '"') {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                } else if (c == ',' && !inQuotes) {
                    cols.add(sb.toString().trim())
                    sb.clear()
                } else {
                    sb.append(c)
                }
                i++
            }
            cols.add(sb.toString().trim())
            return cols
        }

        val headers = splitLine(lines[0]).map { it.lowercase(Locale.US) }
        fun idxOf(re: Regex): Int = headers.indexOfFirst { re.containsMatchIn(it) }

        val cd = idxOf(Regex("date"))
        val cn = idxOf(Regex("desc|narr|particular|detail|remark|note"))
        val cdr = idxOf(Regex("debit|withdraw"))
        val ccr = idxOf(Regex("credit|deposit"))
        val ca = idxOf(Regex("^amount|amt"))

        if (cd < 0 || (ca < 0 && cdr < 0 && ccr < 0)) {
            return emptyList<TransactionEntity>() to "Need a Date column and Amount or Debit/Credit columns"
        }

        fun parseNum(v: String?): Double =
            (v ?: "").replace(Regex("""[^\d.-]"""), "").toDoubleOrNull() ?: 0.0

        val dmyRe = Regex("""^(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{2,4})$""")
        val isoRe = Regex("""^\d{4}-\d{2}-\d{2}""")
        val out = mutableListOf<TransactionEntity>()
        var seq = 0L

        for (line in lines.drop(1)) {
            val cols = splitLine(line)
            val dStr = cols.getOrNull(cd) ?: ""
            val m = dmyRe.find(dStr)
            val dt = when {
                m != null -> {
                    val yr = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
                    val mo = m.groupValues[2].padStart(2, '0')
                    val dy = m.groupValues[1].padStart(2, '0')
                    "$yr-$mo-$dy"
                }
                isoRe.containsMatchIn(dStr) -> dStr.take(10)
                else -> continue
            }
            val dr = if (cdr >= 0) parseNum(cols.getOrNull(cdr)) else 0.0
            val cr = if (ccr >= 0) parseNum(cols.getOrNull(ccr)) else 0.0
            val a = if (ca >= 0) parseNum(cols.getOrNull(ca)) else 0.0
            var isInc = false
            var amt = 0.0
            when {
                dr > 0 -> amt = dr
                cr > 0 -> { amt = cr; isInc = true }
                a != 0.0 -> { amt = abs(a); isInc = a > 0 }
            }
            if (amt <= 0) continue
            val note = (if (cn >= 0) cols.getOrNull(cn) else "Bank")?.take(40) ?: "Bank"
            out.add(
                TransactionEntity(
                    id = IdGenerator.nextId(),
                    amount = amt,
                    category = if (isInc) "Income" else guessCategory(note, rules),
                    isIncome = isInc,
                    note = note,
                    tags = "import",
                    date = dt
                )
            )
        }
        return out to null
    }

    fun exportToCsv(items: List<TransactionEntity>): String {
        fun q(s: Any?): String = "\"${(s ?: "").toString().replace("\"", "\"\"")}\""
        val header = "Date,Type,Category,Note,Tags,Amount"
        val rows = items.sortedBy { it.date }.map { tx ->
            listOf(
                formatDisplayDate(tx.date),
                if (tx.isIncome) "Income" else "Expense",
                tx.category,
                tx.note,
                tx.tags,
                tx.amount
            ).joinToString(",") { q(it) }
        }
        return (listOf(header) + rows).joinToString("\n")
    }

    /**
     * Generates a multi-sheet Excel SpreadsheetML (.xls) workbook containing Summary,
     * Transactions, Accounts & Cards, and Loans sheets. Opens natively in Microsoft Excel
     * and Google Sheets without requiring third-party spreadsheet dependencies.
     */
    fun exportToExcelXml(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        cards: List<CreditCardEntity>,
        loans: List<LoanEntity>,
        currency: String
    ): String {
        fun esc(raw: Any?): String = (raw ?: "").toString()
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        fun rowXml(cells: List<Pair<String, Boolean>>): String = buildString {
            append("   <Row>")
            cells.forEach { (value, isNum) ->
                val type = if (isNum) "Number" else "String"
                append("<Cell><Data ss:Type=\"$type\">${esc(value)}</Data></Cell>")
            }
            append("</Row>\n")
        }

        val uniqueTxs = transactions.distinctBy { it.id }
        val totalIncome = uniqueTxs
            .filter { FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.INCOME }
            .fold(BigDecimal.ZERO) { acc, tx -> acc.add(BigDecimal.valueOf(round2(tx.amount))) }
            .setScale(2, RoundingMode.HALF_UP).toDouble()
        var consumptionTotal = BigDecimal.ZERO
        var refundTotal = BigDecimal.ZERO
        var loanInterestTotal = BigDecimal.ZERO
        var loanPrincipalTotal = BigDecimal.ZERO
        var insuranceTotal = BigDecimal.ZERO
        var investmentTotal = BigDecimal.ZERO
        var cardBillsTotal = BigDecimal.ZERO
        uniqueTxs.forEach { tx ->
            val amt = BigDecimal.valueOf(round2(tx.amount))
            when (FinancialAnalyticsEngine.classifyTransaction(tx)) {
                TransactionKind.CONSUMPTION_EXPENSE -> consumptionTotal = consumptionTotal.add(amt)
                TransactionKind.INSURANCE_PREMIUM -> insuranceTotal = insuranceTotal.add(amt)
                TransactionKind.LOAN_EMI_REPAYMENT -> {
                    val split = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(tx, loans)
                    loanInterestTotal = loanInterestTotal.add(BigDecimal.valueOf(addMoney(split.interest, split.charges)))
                    loanPrincipalTotal = loanPrincipalTotal.add(BigDecimal.valueOf(split.principal))
                }
                TransactionKind.INVESTMENT_CONTRIBUTION -> investmentTotal = investmentTotal.add(amt)
                TransactionKind.CREDIT_CARD_PAYMENT -> cardBillsTotal = cardBillsTotal.add(amt)
                TransactionKind.REFUND -> refundTotal = refundTotal.add(amt)
                else -> Unit
            }
        }
        val netConsumption = consumptionTotal.subtract(refundTotal).max(BigDecimal.ZERO)
        val totalExpense = netConsumption.add(insuranceTotal).add(loanInterestTotal)
            .setScale(2, RoundingMode.HALF_UP).toDouble()
        val totalLoanPrincipal = loanPrincipalTotal.setScale(2, RoundingMode.HALF_UP).toDouble()
        val totalInvestments = investmentTotal.setScale(2, RoundingMode.HALF_UP).toDouble()
        val totalCardBills = cardBillsTotal.setScale(2, RoundingMode.HALF_UP).toDouble()
        val totalLiquid = accounts.fold(BigDecimal.ZERO) { acc, a ->
            acc.add(BigDecimal.valueOf(a.balance))
        }.setScale(2, RoundingMode.HALF_UP).toDouble()
        val totalCardDebt = cards.fold(BigDecimal.ZERO) { acc, c ->
            acc.add(BigDecimal.valueOf(c.outstanding))
        }.setScale(2, RoundingMode.HALF_UP).toDouble()
        val totalLoanDebt = loans.fold(BigDecimal.ZERO) { acc, l ->
            acc.add(BigDecimal.valueOf(l.outstanding))
        }.setScale(2, RoundingMode.HALF_UP).toDouble()

        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<?mso-application progid=\"Excel.Sheet\"?>\n")
            append("<Workbook xmlns=\"urn:schemas-microsoft-com:office:spreadsheet\" ")
            append("xmlns:ss=\"urn:schemas-microsoft-com:office:spreadsheet\">\n")

            // Sheet 1: Summary
            append(" <Worksheet ss:Name=\"Summary\">\n  <Table>\n")
            append(rowXml(listOf("Metric" to false, "Value (${currencyCode(currency)})" to false)))
            append(rowXml(listOf("Total Income" to false, totalIncome.toString() to true)))
            append(rowXml(listOf("Total Expenses" to false, totalExpense.toString() to true)))
            append(rowXml(listOf("Loan Principal Repaid" to false, totalLoanPrincipal.toString() to true)))
            append(rowXml(listOf("Investments & Savings" to false, totalInvestments.toString() to true)))
            append(rowXml(listOf("Card Bill Settlements" to false, totalCardBills.toString() to true)))
            append(rowXml(listOf("Net Cashflow" to false, subMoney(totalIncome, totalExpense).toString() to true)))
            append(rowXml(listOf("Bank & Cash Balance" to false, totalLiquid.toString() to true)))
            append(rowXml(listOf("Credit Card Outstanding" to false, totalCardDebt.toString() to true)))
            append(rowXml(listOf("Loan Outstanding" to false, totalLoanDebt.toString() to true)))
            append(rowXml(listOf("Net Worth (Liquid - Debts)" to false, subMoney(totalLiquid, addMoney(totalCardDebt, totalLoanDebt)).toString() to true)))
            append("  </Table>\n </Worksheet>\n")

            // Sheet 2: Transactions
            append(" <Worksheet ss:Name=\"Transactions\">\n  <Table>\n")
            append(rowXml(listOf("Date" to false, "Type" to false, "Category" to false, "Note" to false, "Tags" to false, "Amount" to false)))
            uniqueTxs.sortedByDescending { it.date }.forEach { tx ->
                append(
                    rowXml(
                        listOf(
                            formatDisplayDate(tx.date) to false,
                            (if (tx.isIncome) "Income" else "Expense") to false,
                            tx.category to false,
                            tx.note to false,
                            tx.tags to false,
                            round2(tx.amount).toString() to true
                        )
                    )
                )
            }
            append("  </Table>\n </Worksheet>\n")

            // Sheet 3: Accounts & Cards
            append(" <Worksheet ss:Name=\"Accounts\">\n  <Table>\n")
            append(rowXml(listOf("Type" to false, "Name" to false, "Balance / Due" to false, "Credit Limit" to false)))
            accounts.forEach { a ->
                append(rowXml(listOf("Account" to false, a.name to false, round2(a.balance).toString() to true, "0" to true)))
            }
            cards.forEach { c ->
                append(rowXml(listOf("Credit Card" to false, c.name to false, round2(c.outstanding).toString() to true, round2(c.creditLimit).toString() to true)))
            }
            append("  </Table>\n </Worksheet>\n")

            // Sheet 4: Loans
            append(" <Worksheet ss:Name=\"Loans\">\n  <Table>\n")
            append(rowXml(listOf("Loan Name" to false, "Original Principal" to false, "Outstanding" to false, "EMI" to false, "APR %" to false, "Est. Interest Left" to false)))
            loans.forEach { l ->
                val bd = calculateLoanBreakdown(l.originalAmount, l.outstanding, l.emi, l.interestRate)
                append(
                    rowXml(
                        listOf(
                            l.name to false,
                            round2(l.originalAmount).toString() to true,
                            round2(l.outstanding).toString() to true,
                            round2(l.emi).toString() to true,
                            round2(l.interestRate).toString() to true,
                            round2(bd.remainingInterest).toString() to true
                        )
                    )
                )
            }
            append("  </Table>\n </Worksheet>\n")
            append("</Workbook>\n")
        }
    }

    data class ParsedReceipt(
        val amount: Double?,
        val merchant: String,
        val dateYmd: String,
        val category: String
    )

    /** Extracts total amount, merchant name, date, and category from OCR receipt text. */
    fun parseReceiptText(rawText: String, rules: List<CategoryRuleEntity>): ParsedReceipt {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val totalLineRegex = Regex(
            """(?i)(?:grand\s*total|net\s*total|total\s*(?:amount|payable|due)?|amount\s*paid|bill\s*total|balance\s*due|paid)\D{0,14}(?:rs\.?|inr|₹|\$|€|£)?\s*([\d,]+(?:\.\d{1,2})?)"""
        )
        val currencyAmountRegex = Regex("""(?:rs\.?|inr|₹|\$|€|£)\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        val plainDecimalRegex = Regex("""\b(\d{1,6}(?:,\d{2,3})*\.\d{2})\b""")

        var detectedAmount: Double? = null
        // 1. Prefer explicit "Total / Grand Total / Amount Paid" lines (bottom-up on receipt)
        for (line in lines.asReversed()) {
            val m = totalLineRegex.find(line)
            val v = m?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
            if (v != null && v > 0.0 && v < 10_000_000.0) {
                detectedAmount = round2(v)
                break
            }
        }
        // 2. Fallback to highest currency-prefixed amount
        if (detectedAmount == null) {
            val candidates = currencyAmountRegex.findAll(rawText)
                .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
                .filter { it > 0.0 && it < 10_000_000.0 }
                .toList()
            detectedAmount = candidates.maxOrNull()?.let { round2(it) }
        }
        // 3. Fallback to highest decimal currency-shaped figure (e.g., 425.00)
        if (detectedAmount == null) {
            val candidates = plainDecimalRegex.findAll(rawText)
                .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
                .filter { it > 0.0 && it < 1_000_000.0 }
                .toList()
            detectedAmount = candidates.maxOrNull()?.let { round2(it) }
        }

        // First meaningful non-numeric header line is typically the merchant / store name
        val merchant = lines.firstOrNull { line ->
            line.length in 3..40 &&
                line.any { it.isLetter() } &&
                !line.lowercase(Locale.US).contains("tax invoice") &&
                !line.lowercase(Locale.US).contains("receipt") &&
                !line.lowercase(Locale.US).startsWith("gst") &&
                !line.lowercase(Locale.US).startsWith("tel") &&
                !line.lowercase(Locale.US).startsWith("ph")
        }?.take(36) ?: "Scanned Receipt"

        val dateYmd = parseFlexibleDate(rawText).ifBlank { todayYmd() }
        val category = guessCategory("$merchant $rawText", rules)
        return ParsedReceipt(
            amount = detectedAmount,
            merchant = merchant,
            dateYmd = dateYmd,
            category = category
        )
    }

    data class BankCashSplit(
        val bankTotal: Double,
        val cashTotal: Double,
        val bankCount: Int,
        val cashCount: Int
    ) {
        val total: Double get() = addMoney(bankTotal, cashTotal)
    }

    fun splitBankAndCash(accounts: List<AccountEntity>): BankCashSplit {
        var bank = 0.0
        var cash = 0.0
        var bankCnt = 0
        var cashCnt = 0
        accounts.forEach { acc ->
            val name = acc.name.trim().lowercase(Locale.US)
            if (name.contains("cash") || name.contains("wallet")) {
                cash = addMoney(cash, acc.balance)
                cashCnt++
            } else {
                bank = addMoney(bank, acc.balance)
                bankCnt++
            }
        }
        return BankCashSplit(
            bankTotal = round2(bank),
            cashTotal = round2(cash),
            bankCount = bankCnt,
            cashCount = cashCnt
        )
    }
}
