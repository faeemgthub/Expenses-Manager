package com.example.domain

import com.example.data.CategoryEntity
import com.example.data.CategoryRuleEntity
import com.example.data.TransactionEntity
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.round

object MoneyUtils {
    val DEFAULT_CATEGORIES = listOf(
        CategoryEntity("Food", "🍽️", "#F97316", 0.0, 0),
        CategoryEntity("Transport", "🚌", "#3B82F6", 0.0, 1),
        CategoryEntity("Shopping", "🛍️", "#EC4899", 0.0, 2),
        CategoryEntity("Bills", "💡", "#EAB308", 0.0, 3),
        CategoryEntity("Health", "💊", "#10B981", 0.0, 4),
        CategoryEntity("Fun", "🎬", "#8B5CF6", 0.0, 5),
        CategoryEntity("Other", "📦", "#64748B", 0.0, 6)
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

    fun round2(value: Double): Double = round(value * 100.0) / 100.0

    fun formatMoney(amount: Double, currency: String): String {
        val df = DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.getDefault()))
        return if (amount < 0) "-$currency${df.format(abs(amount))}"
        else "$currency${df.format(amount)}"
    }

    fun formatBigParts(amount: Double, currency: String): Triple<String, String, String> {
        val sign = if (amount < 0) "-" else ""
        val formatted = String.format(Locale.US, "%.2f", abs(amount))
        val parts = formatted.split(".")
        val intPart = parts[0].toLongOrNull() ?: 0L
        val df = DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.getDefault()))
        return Triple("$sign$currency", df.format(intPart), ".${parts[1]}")
    }

    fun formatCompactMoney(amount: Double, currency: String): String {
        val sign = if (amount < 0) "-" else ""
        val v = abs(amount)
        return when {
            v >= 1_000_000.0 -> String.format(Locale.US, "%s%s%.2fM", sign, currency, v / 1_000_000.0)
            v >= 100_000.0 -> String.format(Locale.US, "%s%s%.0fK", sign, currency, v / 1_000.0)
            v >= 1_000.0 -> String.format(Locale.US, "%s%s%.2fK", sign, currency, v / 1_000.0)
            else -> formatMoney(amount, currency)
        }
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

    fun friendlyDateHeader(ymd: String): String {
        val parts = ymd.split("-")
        if (parts.size != 3) return ymd
        val c = Calendar.getInstance()
        c.set(parts[0].toIntOrNull() ?: return ymd, (parts[1].toIntOrNull() ?: 1) - 1, parts[2].toIntOrNull() ?: 1)
        return String.format(Locale.getDefault(), "%ta, %te %tb", c, c, c)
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
        val dateStr = String.format(Locale.getDefault(), "%te %tb", target, target).trim()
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
            "Food" to Regex("swiggy|zomato|restaurant|cafe|food|pizza|dominos|mcdonald"),
            "Transport" to Regex("uber|ola|rapido|irctc|metro|fuel|petrol|fastag|redbus"),
            "Shopping" to Regex("amazon|flipkart|myntra|ajio|mart|store"),
            "Bills" to Regex("electric|bescom|jio|airtel|recharge|bill|insurance|gas|broadband"),
            "Health" to Regex("pharma|apollo|hospital|clinic|medic"),
            "Fun" to Regex("netflix|prime|hotstar|spotify|bookmyshow|movie")
        )
        for ((cat, regex) in patterns) {
            if (regex.containsMatchIn(s)) return cat
        }
        return "Other"
    }

    fun parseSmsDate(msg: String): String {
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
        if (d <= 0 || y <= 0 || mo !in 1..12 || d > 31) return todayYmd()
        if (y < 100) y += 2000
        val cal = Calendar.getInstance()
        cal.set(y, mo - 1, d, 0, 0, 0)
        return if (cal.timeInMillis > System.currentTimeMillis() + 86_400_000L) todayYmd()
        else formatYmd(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    }

    fun parseBankSms(text: String, rules: List<CategoryRuleEntity>): List<TransactionEntity> {
        val results = mutableListOf<TransactionEntity>()
        val amountRe = Regex("""(?:rs\.?|inr|₹)\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        val debitRe = Regex("""debited|spent|paid|sent|withdrawn|purchase|txn""", RegexOption.IGNORE_CASE)
        val creditRe = Regex("""credited|received|deposited""", RegexOption.IGNORE_CASE)
        val merchantRe = Regex("""(?:\bto\b|\bat\b|\bfrom\b|info[:-]?)\s+([A-Za-z0-9][A-Za-z0-9 &._@-]{2,28})""", RegexOption.IGNORE_CASE)
        val trimTailRe = Regex("""\s+(on|ref|upi|avl|bal|is|via)\b.*$""", RegexOption.IGNORE_CASE)
        val refRe = Regex("""(?:upi\s*ref(?:erence)?(?:\s*no)?|ref(?:erence)?\s*no\.?|rrn|ref)\s*[:.-]?\s*(\d{6,})""", RegexOption.IGNORE_CASE)

        val blocks = text.split(Regex("""\n\s*\n"""))
        var seq = 0L
        for (m in blocks) {
            val aMatch = amountRe.find(m) ?: continue
            val isOut = debitRe.containsMatchIn(m)
            val isInc = creditRe.containsMatchIn(m) && !isOut
            if (!isOut && !isInc) continue
            val amt = aMatch.groupValues[1].replace(",", "").toDoubleOrNull() ?: continue
            if (amt <= 0) continue
            val wMatch = merchantRe.find(m)
            val note = wMatch?.groupValues?.get(1)?.replace(trimTailRe, "")?.trim()?.ifEmpty { "Bank SMS" } ?: "Bank SMS"
            val ref = refRe.find(m)?.groupValues?.get(1)
            results.add(
                TransactionEntity(
                    id = System.currentTimeMillis() + (seq++),
                    amount = amt,
                    category = if (isInc) "Income" else guessCategory(m, rules),
                    isIncome = isInc,
                    note = note,
                    tags = "sms",
                    date = parseSmsDate(m),
                    paymentMode = "",
                    ref = ref
                )
            )
        }
        return results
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
                    id = System.currentTimeMillis() + (seq++),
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
                tx.date,
                if (tx.isIncome) "Income" else "Expense",
                tx.category,
                tx.note,
                tx.tags,
                tx.amount
            ).joinToString(",") { q(it) }
        }
        return (listOf(header) + rows).joinToString("\n")
    }
}
