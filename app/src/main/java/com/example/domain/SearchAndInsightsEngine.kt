package com.example.domain

import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Saved or built-in filter preset for Activity global search & quick filtering.
 */
data class SavedSearchPreset(
    val id: String,
    val name: String,
    val query: String = "",
    val tab: String = "ALL", // ALL, EXPENSES, INCOME
    val category: String? = null,
    val accountKey: String? = null,
    val tagFilter: String = "",
    val fromDate: String = "",
    val toDate: String = "",
    val minAmount: Double? = null,
    val maxAmount: Double? = null,
    val onlyNeedsReview: Boolean = false,
    val onlySubscriptions: Boolean = false,
    val isBuiltIn: Boolean = false
)

enum class AskDataIntent {
    CATEGORY_OR_MERCHANT_SPEND,
    EMI_INTEREST,
    INCOME,
    SAVINGS_RATE,
    BIGGEST_EXPENSE,
    TOP_CATEGORY,
    SUBSCRIPTIONS,
    TOTAL_SPENT,
    UNSUPPORTED
}

data class AskDataAnswer(
    val query: String,
    val understood: Boolean,
    val intent: AskDataIntent,
    val headline: String,
    val detail: String,
    val periodLabel: String,
    val primaryAmount: Double? = null,
    val secondaryPercent: Double? = null,
    val matchingTxIds: List<Long> = emptyList(),
    val warningNote: String? = null,
    val suggestions: List<String> = emptyList()
)

data class DetectedRecurringSubscription(
    val merchantKey: String,
    val displayName: String,
    val category: String,
    val cadenceLabel: String, // Monthly, Weekly, Quarterly, Annual
    val latestAmount: Double,
    val previousAmount: Double,
    val medianBaselineAmount: Double,
    val monthlyEquivalent: Double,
    val annualizedCost: Double,
    val priceDelta: Double,
    val priceChangePct: Double?,
    val hasPriceIncrease: Boolean,
    val occurrenceCount: Int,
    val lastDateYmd: String,
    val isTrackedInRecurring: Boolean,
    val txIds: List<Long>
)

data class YearInReviewCategoryRow(
    val category: String,
    val emoji: String,
    val total: Double,
    val sharePct: Double,
    val txCount: Int
)

data class YearInReviewSummary(
    val year: Int,
    val hasData: Boolean,
    val txCount: Int,
    val totalIncome: Double,
    val totalConsumption: Double,
    val loanPrincipalPaid: Double,
    val loanInterestPaid: Double,
    val loanChargesPaid: Double,
    val investmentContributions: Double,
    val insurancePremiums: Double,
    val totalRealExpenses: Double,
    val netSavings: Double,
    val savingsRatePct: Double?,
    val missingInterestEmiCount: Int,
    val topCategories: List<YearInReviewCategoryRow>,
    val topMerchants: List<MerchantSummaryRow>,
    val highestSpendMonth: MonthComparisonRow?,
    val mostFrugalActiveMonth: MonthComparisonRow?,
    val biggestSingleExpense: TransactionEntity?,
    val monthlyBreakdown: List<MonthComparisonRow>
)

/**
 * Deterministic, on-device Search, Natural-Language Q&A, Recurring Merchant & Price-Hike Detector,
 * and Year-in-Review Engine. Zero network calls, zero fabricated numbers, exact BigDecimal math.
 */
object SearchAndInsightsEngine {

    val BUILT_IN_PRESETS: List<SavedSearchPreset> = listOf(
        SavedSearchPreset(
            id = "builtin_needs_review",
            name = "Needs review",
            tagFilter = "needs-review",
            onlyNeedsReview = true,
            isBuiltIn = true
        ),
        SavedSearchPreset(
            id = "builtin_large_spends",
            name = "Large spends (₹5K+)",
            tab = "EXPENSES",
            minAmount = 5000.0,
            isBuiltIn = true
        ),
        SavedSearchPreset(
            id = "builtin_subscriptions",
            name = "Subscriptions",
            tab = "EXPENSES",
            onlySubscriptions = true,
            isBuiltIn = true
        )
    )

    private val SUBSCRIPTION_HINTS = listOf(
        "netflix", "spotify", "prime", "amazon prime", "hotstar", "jiohotstar",
        "youtube", "apple", "icloud", "google one", "sony liv", "sonyliv",
        "zee5", "chatgpt", "openai", "adobe", "canva", "microsoft", "dropbox",
        "gym", "cult", "broadband", "fiber", "jiofiber", "airtel", "tatasky",
        "membership", "subscription", "plan"
    )

    private val MONTH_NAME_MAP = mapOf(
        "jan" to 0, "january" to 0,
        "feb" to 1, "february" to 1,
        "mar" to 2, "march" to 2,
        "apr" to 3, "april" to 3,
        "may" to 4,
        "jun" to 5, "june" to 5,
        "jul" to 6, "july" to 6,
        "aug" to 7, "august" to 7,
        "sep" to 8, "sept" to 8, "september" to 8,
        "oct" to 9, "october" to 9,
        "nov" to 10, "november" to 10,
        "dec" to 11, "december" to 11
    )

    fun encodeSavedPresetsJson(presets: List<SavedSearchPreset>): String {
        val arr = JSONArray()
        presets.filter { !it.isBuiltIn }.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("query", p.query)
            obj.put("tab", p.tab)
            if (p.category != null) obj.put("category", p.category)
            if (p.accountKey != null) obj.put("accountKey", p.accountKey)
            obj.put("tagFilter", p.tagFilter)
            obj.put("fromDate", p.fromDate)
            obj.put("toDate", p.toDate)
            if (p.minAmount != null) obj.put("minAmount", p.minAmount)
            if (p.maxAmount != null) obj.put("maxAmount", p.maxAmount)
            obj.put("onlyNeedsReview", p.onlyNeedsReview)
            obj.put("onlySubscriptions", p.onlySubscriptions)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeSavedPresetsJson(raw: String?): List<SavedSearchPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) return@mapNotNull null
                SavedSearchPreset(
                    id = obj.optString("id", "user_${i}_${name.hashCode()}"),
                    name = name,
                    query = obj.optString("query", ""),
                    tab = obj.optString("tab", "ALL"),
                    category = obj.optString("category", "").takeIf { it.isNotBlank() },
                    accountKey = obj.optString("accountKey", "").takeIf { it.isNotBlank() },
                    tagFilter = obj.optString("tagFilter", ""),
                    fromDate = obj.optString("fromDate", ""),
                    toDate = obj.optString("toDate", ""),
                    minAmount = if (obj.has("minAmount")) obj.optDouble("minAmount") else null,
                    maxAmount = if (obj.has("maxAmount")) obj.optDouble("maxAmount") else null,
                    onlyNeedsReview = obj.optBoolean("onlyNeedsReview", false),
                    onlySubscriptions = obj.optBoolean("onlySubscriptions", false),
                    isBuiltIn = false
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveAccountLabel(
        paymentMode: String,
        accounts: List<AccountEntity>,
        cards: List<CreditCardEntity>
    ): String {
        if (paymentMode.startsWith("a:")) {
            val id = paymentMode.removePrefix("a:").toLongOrNull()
            return accounts.firstOrNull { it.id == id }?.name ?: ""
        }
        if (paymentMode.startsWith("c:")) {
            val id = paymentMode.removePrefix("c:").toLongOrNull()
            val c = cards.firstOrNull { it.id == id }
            return if (c != null) "${c.name} ${c.last4}".trim() else ""
        }
        return paymentMode
    }

    /**
     * Global multi-field search across note/merchant, category, tags (including #tag),
     * account/card name, AND numeric or formatted amount (e.g., "1499", "1,499", "1499.50").
     */
    fun matchesEnhancedSearch(
        tx: TransactionEntity,
        query: String,
        accounts: List<AccountEntity>,
        cards: List<CreditCardEntity>,
        currency: String = "₹"
    ): Boolean {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return true
        val tagsList = tx.tags.lowercase(Locale.US).split(Regex("""\s*,\s*""")).filter { it.isNotBlank() }
        if (q.startsWith("#")) {
            val prefix = q.drop(1)
            return tagsList.any { it.startsWith(prefix) }
        }
        val acctLabel = resolveAccountLabel(tx.paymentMode, accounts, cards).lowercase(Locale.US)
        val plainAmt = BigDecimal.valueOf(tx.amount).stripTrailingZeros().toPlainString()
        val exactAmt = MoneyUtils.round2(tx.amount).toString()
        val formattedAmt = MoneyUtils.formatMoney(tx.amount, currency).lowercase(Locale.US)
        val queryDigits = q.replace(",", "").replace(currency.lowercase(Locale.US), "").trim()

        val textHaystack = "${tx.note} ${tx.category} $acctLabel ${tx.tags}".lowercase(Locale.US)
        if (textHaystack.contains(q)) return true
        if (formattedAmt.contains(q)) return true
        if (queryDigits.isNotEmpty() && (plainAmt.contains(queryDigits) || exactAmt.contains(queryDigits))) return true
        return false
    }

    fun matchesPreset(
        tx: TransactionEntity,
        preset: SavedSearchPreset,
        accounts: List<AccountEntity>,
        cards: List<CreditCardEntity>,
        currency: String = "₹"
    ): Boolean {
        if (preset.onlyNeedsReview) {
            val tags = tx.tags.lowercase(Locale.US).split(Regex("""\s*,\s*"""))
            val autoSuggested = FinancialAnalyticsEngine.inspectClassification(tx).isAutoSuggested
            val isNeedsReview = tags.any { it == "needs-review" || it == "auto-classified" } ||
                autoSuggested ||
                (tx.category.equals("Other", ignoreCase = true) && !tx.isIncome)
            if (!isNeedsReview) return false
        }
        if (preset.onlySubscriptions) {
            if (tx.isIncome) return false
            val tags = tx.tags.lowercase(Locale.US).split(Regex("""\s*,\s*"""))
            val noteLower = tx.note.lowercase(Locale.US)
            val isSub = tags.contains("recurring") ||
                SUBSCRIPTION_HINTS.any { hint -> Regex("""\b${Regex.escape(hint)}\b""").containsMatchIn(noteLower) }
            if (!isSub) return false
        }
        if (preset.tagFilter.isNotBlank() && !preset.onlyNeedsReview) {
            val want = preset.tagFilter.trim().lowercase(Locale.US)
            val tags = tx.tags.lowercase(Locale.US).split(Regex("""\s*,\s*"""))
            if (!tags.any { it == want || it.contains(want) }) return false
        }
        if (preset.category != null && !tx.category.equals(preset.category, ignoreCase = true)) return false
        if (preset.accountKey != null && tx.paymentMode != preset.accountKey) return false
        val date = tx.date.trim().take(10)
        if (preset.fromDate.isNotBlank() && date < preset.fromDate) return false
        if (preset.toDate.isNotBlank() && date > preset.toDate) return false
        if (preset.minAmount != null && tx.amount < preset.minAmount) return false
        if (preset.maxAmount != null && tx.amount > preset.maxAmount) return false
        if (preset.query.isNotBlank() && !matchesEnhancedSearch(tx, preset.query, accounts, cards, currency)) return false
        return true
    }

    private data class ResolvedPeriod(
        val startYmd: String,
        val endYmd: String,
        val label: String
    )

    private fun resolveQuestionPeriod(
        qLower: String,
        refYear: Int,
        refMonthZeroBased: Int
    ): ResolvedPeriod {
        fun monthRange(y: Int, m: Int): ResolvedPeriod {
            val maxD = MoneyUtils.daysInMonth(y, m)
            return ResolvedPeriod(
                startYmd = MoneyUtils.formatYmd(y, m, 1),
                endYmd = MoneyUtils.formatYmd(y, m, maxD),
                label = MoneyUtils.monthShortLabel(y, m)
            )
        }
        fun yearRange(y: Int): ResolvedPeriod = ResolvedPeriod(
            startYmd = String.format(Locale.US, "%04d-01-01", y),
            endYmd = String.format(Locale.US, "%04d-12-31", y),
            label = y.toString()
        )

        if (qLower.contains("all time") || qLower.contains("ever") || qLower.contains("overall")) {
            return ResolvedPeriod("0000-01-01", "9999-12-31", "All time")
        }
        if (qLower.contains("today")) {
            val today = MoneyUtils.todayYmd()
            return ResolvedPeriod(today, today, "Today")
        }
        if (qLower.contains("last month") || qLower.contains("previous month")) {
            val (py, pm) = MoneyUtils.prevYearMonth(refYear, refMonthZeroBased)
            return monthRange(py, pm)
        }
        if (qLower.contains("this month") || qLower.contains("current month")) {
            return monthRange(refYear, refMonthZeroBased)
        }
        if (qLower.contains("last year") || qLower.contains("previous year")) {
            return yearRange(refYear - 1)
        }
        if (qLower.contains("this year") || qLower.contains("ytd") || qLower.contains("year to date")) {
            return yearRange(refYear)
        }

        val explicitYear = Regex("""\b(20\d{2})\b""").find(qLower)?.groupValues?.get(1)?.toIntOrNull()
        val matchedMonth = Regex("""\b([a-z]+)\b""").findAll(qLower)
            .mapNotNull { MONTH_NAME_MAP[it.groupValues[1]] }
            .firstOrNull()

        return when {
            matchedMonth != null -> monthRange(explicitYear ?: refYear, matchedMonth)
            explicitYear != null -> yearRange(explicitYear)
            else -> monthRange(refYear, refMonthZeroBased)
        }
    }

    /**
     * Deterministic on-device natural-language financial Q&A.
     * Uses exact `FinancialAnalyticsEngine` classifications and `BigDecimal` math.
     */
    fun answerQuery(
        rawQuery: String,
        transactions: List<TransactionEntity>,
        transfers: List<TransferEntity>,
        accounts: List<AccountEntity>,
        loans: List<LoanEntity>,
        categories: List<CategoryEntity>,
        recurring: List<RecurringEntity>,
        cards: List<CreditCardEntity>,
        insurances: List<com.example.data.InsuranceEntity>,
        currency: String,
        hideBalances: Boolean,
        referenceYear: Int,
        referenceMonth: Int
    ): AskDataAnswer {
        val cleanQ = rawQuery.trim()
        val defaultSuggestions = listOf(
            "how much on food last month",
            "total emi interest this year",
            "biggest expense this month",
            "savings rate last month"
        )
        if (cleanQ.length < 3) {
            return AskDataAnswer(
                query = cleanQ,
                understood = false,
                intent = AskDataIntent.UNSUPPORTED,
                headline = "Ask a question about your finances",
                detail = "Try asking about a category, merchant, EMI interest, income, savings rate, or biggest spend.",
                periodLabel = "",
                suggestions = defaultSuggestions
            )
        }

        val qLower = cleanQ.lowercase(Locale.US)
        val period = resolveQuestionPeriod(qLower, referenceYear, referenceMonth)
        val periodTxs = transactions
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= period.startYmd && d <= period.endYmd
            }

        // 1. EMI / Loan Interest query
        val mentionsEmiInterest = (qLower.contains("emi") || qLower.contains("loan")) &&
            qLower.contains("interest")
        if (mentionsEmiInterest) {
            val summary = FinancialAnalyticsEngine.summarizePeriod(
                transactions = periodTxs,
                transfers = transfers,
                accounts = accounts,
                startYmd = period.startYmd,
                endYmd = period.endYmd,
                allTransactionsForBalance = transactions,
                loans = loans
            )
            val emiTxs = periodTxs.filter {
                FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.LOAN_EMI_REPAYMENT
            }
            val amtStr = MoneyUtils.displayMoney(summary.loanInterestPaid, currency, hideBalances)
            val principalStr = MoneyUtils.displayMoney(summary.loanPrincipalPaid, currency, hideBalances)
            val warning = if (summary.missingInterestEmiCount > 0) {
                "${summary.missingInterestEmiCount} EMI(s) have no interest split yet — recorded interest is a lower bound."
            } else null
            return AskDataAnswer(
                query = cleanQ,
                understood = true,
                intent = AskDataIntent.EMI_INTEREST,
                headline = "EMI Interest (${period.label}): $amtStr",
                detail = if (emiTxs.isEmpty()) {
                    "No loan EMI payments recorded in ${period.label}."
                } else {
                    "Across ${emiTxs.size} EMI ${if (emiTxs.size == 1) "payment" else "payments"} (Principal paid: $principalStr)."
                },
                periodLabel = period.label,
                primaryAmount = summary.loanInterestPaid,
                matchingTxIds = emiTxs.map { it.id },
                warningNote = warning
            )
        }

        // 2. Savings rate / how much did I save
        if (qLower.contains("savings rate") || Regex("""\bhow much\b.*\bsave(d)?\b|\btotal savings\b""").containsMatchIn(qLower)) {
            val summary = FinancialAnalyticsEngine.summarizePeriod(
                transactions = periodTxs,
                transfers = transfers,
                accounts = accounts,
                startYmd = period.startYmd,
                endYmd = period.endYmd,
                allTransactionsForBalance = transactions,
                loans = loans
            )
            val trust = FinancialAnalyticsEngine.formatSavingsRateTrust(summary)
            val savedStr = MoneyUtils.displayMoney(summary.savingsAmount, currency, hideBalances)
            val incStr = MoneyUtils.displayMoney(summary.totalIncome, currency, hideBalances)
            val expStr = MoneyUtils.displayMoney(summary.totalRealExpenses, currency, hideBalances)
            return AskDataAnswer(
                query = cleanQ,
                understood = true,
                intent = AskDataIntent.SAVINGS_RATE,
                headline = "Savings (${period.label}): $savedStr (${trust.label})",
                detail = "Income $incStr minus real expenses $expStr.",
                periodLabel = period.label,
                primaryAmount = summary.savingsAmount,
                secondaryPercent = summary.savingsRatePercent,
                matchingTxIds = periodTxs.map { it.id },
                warningNote = trust.note
            )
        }

        // 3. Income query
        if (Regex("""\b(income|earned|salary|inflow)\b""").containsMatchIn(qLower) &&
            !qLower.contains("rate")
        ) {
            val incomeTxs = periodTxs.filter {
                FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.INCOME
            }
            val totalInc = incomeTxs.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
            val incStr = MoneyUtils.displayMoney(totalInc, currency, hideBalances)
            return AskDataAnswer(
                query = cleanQ,
                understood = true,
                intent = AskDataIntent.INCOME,
                headline = "Income (${period.label}): $incStr",
                detail = if (incomeTxs.isEmpty()) "No income entries found in ${period.label}."
                else "From ${incomeTxs.size} income ${if (incomeTxs.size == 1) "entry" else "entries"}.",
                periodLabel = period.label,
                primaryAmount = totalInc,
                matchingTxIds = incomeTxs.map { it.id }
            )
        }

        // 4. Biggest / largest expense
        if (Regex("""\b(biggest|largest|highest|max|top single)\b.*\b(expense|spend|transaction|purchase)\b|\b(biggest|largest) spend\b""").containsMatchIn(qLower)) {
            val top = FinancialAnalyticsEngine.topLargestTransactions(periodTxs, limit = 1).firstOrNull()
            return if (top == null) {
                AskDataAnswer(
                    query = cleanQ,
                    understood = true,
                    intent = AskDataIntent.BIGGEST_EXPENSE,
                    headline = "No expenses in ${period.label}",
                    detail = "No non-transfer outflows recorded in ${period.label}.",
                    periodLabel = period.label,
                    primaryAmount = 0.0
                )
            } else {
                val amtStr = MoneyUtils.displayMoney(top.amount, currency, hideBalances)
                val title = top.note.ifBlank { top.category }
                AskDataAnswer(
                    query = cleanQ,
                    understood = true,
                    intent = AskDataIntent.BIGGEST_EXPENSE,
                    headline = "Biggest expense (${period.label}): $amtStr",
                    detail = "$title · ${top.category} on ${MoneyUtils.formatDisplayDate(top.date)}",
                    periodLabel = period.label,
                    primaryAmount = top.amount,
                    matchingTxIds = listOf(top.id)
                )
            }
        }

        // 5. Top category query
        if (Regex("""\b(top|highest|most)\b.*\bcategory\b|\bwhere did i spend most\b""").containsMatchIn(qLower)) {
            val spending = periodTxs.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
            val byCat = spending.groupBy { it.category }
                .mapValues { (_, list) -> list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }
                .maxByOrNull { it.value }
            return if (byCat == null) {
                AskDataAnswer(
                    query = cleanQ,
                    understood = true,
                    intent = AskDataIntent.TOP_CATEGORY,
                    headline = "No category spending in ${period.label}",
                    detail = "No consumption expenses recorded in ${period.label}.",
                    periodLabel = period.label,
                    primaryAmount = 0.0
                )
            } else {
                val matching = spending.filter { it.category == byCat.key }
                val amtStr = MoneyUtils.displayMoney(byCat.value, currency, hideBalances)
                AskDataAnswer(
                    query = cleanQ,
                    understood = true,
                    intent = AskDataIntent.TOP_CATEGORY,
                    headline = "Top category (${period.label}): ${byCat.key} ($amtStr)",
                    detail = "${matching.size} ${if (matching.size == 1) "entry" else "entries"} in ${byCat.key}.",
                    periodLabel = period.label,
                    primaryAmount = byCat.value,
                    matchingTxIds = matching.map { it.id }
                )
            }
        }

        // 6. Subscriptions query
        if (Regex("""\b(subscription|subscriptions|recurring)\b""").containsMatchIn(qLower)) {
            val analysis = FinancialAnalyticsEngine.computeSubscriptionRecurringAnalysis(
                recurring = recurring,
                loans = loans,
                cards = cards,
                insurances = insurances,
                transactions = transactions,
                year = referenceYear,
                month = referenceMonth
            )
            val detected = detectRecurringMerchantsWithPriceChanges(transactions, recurring)
            val mStr = MoneyUtils.displayMoney(analysis.recurringBillsMonthly, currency, hideBalances)
            val detectedOnly = detected.filter { !it.isTrackedInRecurring }
            val hikeCount = detected.count { it.hasPriceIncrease }
            val extraNote = buildString {
                if (detectedOnly.isNotEmpty()) {
                    append("${detectedOnly.size} auto-detected merchant(s) not yet in recurring bills. ")
                }
                if (hikeCount > 0) {
                    append("$hikeCount price increase(s) flagged.")
                }
            }.trim().ifEmpty { null }
            return AskDataAnswer(
                query = cleanQ,
                understood = true,
                intent = AskDataIntent.SUBSCRIPTIONS,
                headline = "Tracked bills & subscriptions: $mStr/mo",
                detail = "${analysis.paidCount} paid · ${analysis.pendingCount} pending this month (EMIs + cards + bills total ${MoneyUtils.displayMoney(analysis.totalMonthlyCommitment, currency, hideBalances)}/mo).",
                periodLabel = MoneyUtils.monthShortLabel(referenceYear, referenceMonth),
                primaryAmount = analysis.recurringBillsMonthly,
                matchingTxIds = detected.flatMap { it.txIds }.distinct(),
                warningNote = extraNote
            )
        }

        // 7. Category or Merchant spend: "how much on food last month", "spend on coffee", "spent on netflix"
        val stopWords = setOf(
            "how", "much", "did", "i", "spend", "spent", "spending", "on", "for", "in",
            "during", "total", "what", "is", "my", "the", "was", "last", "this", "current",
            "previous", "month", "year", "today", "all", "time", "ever", "overall", "ytd",
            "to", "date", "expenses", "expense", "of", "at", "from", "with"
        ) + MONTH_NAME_MAP.keys

        val cleanedTargetTokens = qLower
            .replace(Regex("""[^a-z0-9\s&-]"""), " ")
            .split(Regex("""\s+"""))
            .filter { tok -> tok.isNotBlank() && tok !in stopWords && !tok.matches(Regex("""20\d{2}""")) }

        val targetPhrase = cleanedTargetTokens.joinToString(" ").trim()
        val matchedCat = categories.firstOrNull { cat ->
            val cn = cat.name.lowercase(Locale.US)
            targetPhrase.isNotBlank() && (cn == targetPhrase || cn.contains(targetPhrase) || cleanedTargetTokens.any { cn == it })
        }

        if (matchedCat != null) {
            val catTxs = periodTxs.filter {
                !it.isIncome &&
                    it.category.equals(matchedCat.name, ignoreCase = true) &&
                    FinancialAnalyticsEngine.classifyTransaction(it) != TransactionKind.INTERNAL_TRANSFER
            }
            val total = catTxs.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
            val amtStr = MoneyUtils.displayMoney(total, currency, hideBalances)
            return AskDataAnswer(
                query = cleanQ,
                understood = true,
                intent = AskDataIntent.CATEGORY_OR_MERCHANT_SPEND,
                headline = "${matchedCat.name} (${period.label}): $amtStr",
                detail = if (catTxs.isEmpty()) "No ${matchedCat.name} expenses found in ${period.label}."
                else "Across ${catTxs.size} ${if (catTxs.size == 1) "transaction" else "transactions"}.",
                periodLabel = period.label,
                primaryAmount = total,
                matchingTxIds = catTxs.map { it.id }
            )
        }

        val hasSpendCue = Regex("""\b(spend|spent|spending|paid|cost|how much|transactions|entries|purchases|expenses)\b""")
            .containsMatchIn(qLower)

        if (targetPhrase.isNotBlank()) {
            val tokenRegexes = cleanedTargetTokens.map { tok ->
                Regex("""\b${Regex.escape(tok)}\b""", RegexOption.IGNORE_CASE)
            }
            val matching = periodTxs.filter { tx ->
                !tx.isIncome &&
                    FinancialAnalyticsEngine.classifyTransaction(tx) != TransactionKind.INTERNAL_TRANSFER &&
                    (tx.note.contains(targetPhrase, ignoreCase = true) ||
                        tx.tags.contains(targetPhrase, ignoreCase = true) ||
                        tokenRegexes.all { rx -> rx.containsMatchIn("${tx.note} ${tx.category} ${tx.tags}") })
            }
            if (matching.isNotEmpty() || hasSpendCue) {
                val total = matching.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
                val amtStr = MoneyUtils.displayMoney(total, currency, hideBalances)
                return AskDataAnswer(
                    query = cleanQ,
                    understood = true,
                    intent = AskDataIntent.CATEGORY_OR_MERCHANT_SPEND,
                    headline = "\"$targetPhrase\" (${period.label}): $amtStr",
                    detail = if (matching.isEmpty()) "No matching expenses found in ${period.label}."
                    else "Across ${matching.size} matching ${if (matching.size == 1) "entry" else "entries"}.",
                    periodLabel = period.label,
                    primaryAmount = total,
                    matchingTxIds = matching.map { it.id }
                )
            }
        }

        // 8. Total spent / expenses
        if (Regex("""\b(spend|spent|spending|expense|expenses)\b""").containsMatchIn(qLower)) {
            val summary = FinancialAnalyticsEngine.summarizePeriod(
                transactions = periodTxs,
                transfers = transfers,
                accounts = accounts,
                startYmd = period.startYmd,
                endYmd = period.endYmd,
                allTransactionsForBalance = transactions,
                loans = loans
            )
            val realSpendTxs = periodTxs.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
            val amtStr = MoneyUtils.displayMoney(summary.totalRealExpenses, currency, hideBalances)
            return AskDataAnswer(
                query = cleanQ,
                understood = true,
                intent = AskDataIntent.TOTAL_SPENT,
                headline = "Total real expenses (${period.label}): $amtStr",
                detail = "Consumption ${MoneyUtils.displayMoney(summary.consumptionExpenses, currency, hideBalances)} + EMI interest/insurance; excludes investments & transfers.",
                periodLabel = period.label,
                primaryAmount = summary.totalRealExpenses,
                matchingTxIds = realSpendTxs.map { it.id }
            )
        }

        return AskDataAnswer(
            query = cleanQ,
            understood = false,
            intent = AskDataIntent.UNSUPPORTED,
            headline = "Couldn't match that question",
            detail = "Try asking with a category, merchant, metric, and time range.",
            periodLabel = period.label,
            suggestions = defaultSuggestions
        )
    }

    /**
     * Automatically detects recurring merchants/subscriptions from transaction history and
     * flags price increases compared with the immediately prior charge (e.g., ₹499 -> ₹649).
     */
    fun detectRecurringMerchantsWithPriceChanges(
        transactions: List<TransactionEntity>,
        trackedRecurring: List<RecurringEntity> = emptyList()
    ): List<DetectedRecurringSubscription> {
        val trackedNames = trackedRecurring.map { normalizeMerchantKey(it.name) }.toSet()
        val candidates = transactions
            .distinctBy { it.id }
            .filter { tx ->
                !tx.isIncome &&
                    tx.amount > 0.0 &&
                    tx.note.isNotBlank() &&
                    MoneyUtils.isValidYmd(tx.date.trim().take(10)) &&
                    FinancialAnalyticsEngine.classifyTransaction(tx).let { kind ->
                        kind != TransactionKind.INTERNAL_TRANSFER &&
                            kind != TransactionKind.CREDIT_CARD_PAYMENT &&
                            kind != TransactionKind.LOAN_EMI_REPAYMENT &&
                            kind != TransactionKind.REFUND
                    }
            }

        val grouped = candidates.groupBy { normalizeMerchantKey(it.note) }
            .filterKeys { it.length >= 2 }

        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        fun daysBetween(aYmd: String, bYmd: String): Long? {
            val da = runCatching { sdf.parse(aYmd.trim().take(10)) }.getOrNull() ?: return null
            val db = runCatching { sdf.parse(bYmd.trim().take(10)) }.getOrNull() ?: return null
            return ((db.time - da.time) / 86_400_000L)
        }

        val results = mutableListOf<DetectedRecurringSubscription>()
        for ((key, rawList) in grouped) {
            if (rawList.size < 2) continue
            val ordered = rawList.sortedWith(compareBy<TransactionEntity> { it.date.trim().take(10) }.thenBy { it.id })
            val distinctMonths = ordered.map { it.date.trim().take(7) }.distinct().size

            val intervals = ordered.zipWithNext { a, b -> daysBetween(a.date, b.date) }
                .filterNotNull()
                .filter { it >= 1L }
            val medianInterval = if (intervals.isNotEmpty()) {
                val sortedInt = intervals.sorted()
                sortedInt[sortedInt.size / 2]
            } else 0L

            val looksPeriodic = when {
                intervals.isNotEmpty() && medianInterval in 5L..9L -> true // Weekly
                intervals.isNotEmpty() && medianInterval in 18L..42L -> true // Monthly
                intervals.isNotEmpty() && medianInterval in 80L..105L -> true // Quarterly
                intervals.isNotEmpty() && medianInterval in 345L..385L -> true // Annual
                distinctMonths >= 2 && ordered.any { tx ->
                    val nl = tx.note.lowercase(Locale.US)
                    tx.tags.contains("recurring", ignoreCase = true) ||
                        SUBSCRIPTION_HINTS.any { hint -> nl.contains(hint) }
                } -> true
                else -> false
            }
            if (!looksPeriodic) continue

            val (cadenceLabel, monthlyFactor) = when {
                medianInterval in 5L..9L -> "Weekly" to (52.0 / 12.0)
                medianInterval in 80L..105L -> "Quarterly" to (1.0 / 3.0)
                medianInterval in 345L..385L -> "Annual" to (1.0 / 12.0)
                else -> "Monthly" to 1.0
            }

            val latest = ordered.last()
            val prev = ordered[ordered.size - 2]
            val priorAmounts = ordered.dropLast(1).map { it.amount }.sorted()
            val medianBaseline = priorAmounts[priorAmounts.size / 2]

            val delta = MoneyUtils.subMoney(latest.amount, prev.amount)
            val pctChange = if (prev.amount > 0.01) {
                MoneyUtils.round2((delta / prev.amount) * 100.0)
            } else null
            val hasHike = delta >= 1.0 && ((pctChange ?: 0.0) >= 1.0)

            val monthlyEq = MoneyUtils.round2(latest.amount * monthlyFactor)
            val annualCost = MoneyUtils.round2(monthlyEq * 12.0)

            results.add(
                DetectedRecurringSubscription(
                    merchantKey = key,
                    displayName = latest.note.trim(),
                    category = latest.category,
                    cadenceLabel = cadenceLabel,
                    latestAmount = MoneyUtils.round2(latest.amount),
                    previousAmount = MoneyUtils.round2(prev.amount),
                    medianBaselineAmount = MoneyUtils.round2(medianBaseline),
                    monthlyEquivalent = monthlyEq,
                    annualizedCost = annualCost,
                    priceDelta = delta,
                    priceChangePct = pctChange,
                    hasPriceIncrease = hasHike,
                    occurrenceCount = ordered.size,
                    lastDateYmd = latest.date.trim().take(10),
                    isTrackedInRecurring = key in trackedNames,
                    txIds = ordered.map { it.id }
                )
            )
        }

        return results.sortedWith(
            compareByDescending<DetectedRecurringSubscription> { it.hasPriceIncrease }
                .thenByDescending { it.monthlyEquivalent }
                .thenBy { it.displayName }
        )
    }

    private fun normalizeMerchantKey(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("""#\d+"""), "")
            .replace(Regex("""\b\d{4,}\b"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /**
     * Visual Year-in-Review annual report computed strictly from actual ledger records
     * using FinancialAnalyticsEngine's canonical classification and exact BigDecimal arithmetic.
     */
    fun computeYearInReview(
        year: Int,
        transactions: List<TransactionEntity>,
        transfers: List<TransferEntity>,
        accounts: List<AccountEntity>,
        loans: List<LoanEntity>,
        categories: List<CategoryEntity>
    ): YearInReviewSummary {
        val startYmd = String.format(Locale.US, "%04d-01-01", year)
        val endYmd = String.format(Locale.US, "%04d-12-31", year)
        val uniqueTxs = transactions.distinctBy { it.id }
        val yearTxs = uniqueTxs.filter {
            val d = it.date.trim().take(10)
            d >= startYmd && d <= endYmd
        }
        val yearSummary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = uniqueTxs,
            transfers = transfers,
            accounts = accounts,
            startYmd = startYmd,
            endYmd = endYmd,
            allTransactionsForBalance = uniqueTxs,
            loans = loans
        )
        val monthlyBreakdown = FinancialAnalyticsEngine.computeYearlyComparison(uniqueTxs, year)

        val spendingTxs = yearTxs.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
        val spendingTotal = spendingTxs.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
        val emojiMap = categories.associate { it.name to it.emoji }

        val topCategories = spendingTxs
            .groupBy { it.category.ifBlank { "Other" } }
            .map { (cat, list) ->
                val sum = list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
                val share = if (spendingTotal > 0.01) MoneyUtils.round2((sum / spendingTotal) * 100.0) else 0.0
                YearInReviewCategoryRow(
                    category = cat,
                    emoji = emojiMap[cat] ?: "📦",
                    total = sum,
                    sharePct = share,
                    txCount = list.size
                )
            }
            .sortedByDescending { it.total }
            .take(5)

        val topMerchants = FinancialAnalyticsEngine.computeMerchantAnalysis(yearTxs).take(5)
        val activeMonths = monthlyBreakdown.filter {
            it.income > 0.01 || it.consumption > 0.01 || it.loanRepayments > 0.01 || it.totalOutflow > 0.01
        }
        val highestSpendMonth = activeMonths.maxByOrNull { MoneyUtils.addMoney(it.consumption, it.insurance) }
        val mostFrugalMonth = activeMonths.filter { it.consumption > 0.01 }
            .minByOrNull { it.consumption }
        val biggestSingle = FinancialAnalyticsEngine.topLargestTransactions(yearTxs, limit = 1).firstOrNull()

        return YearInReviewSummary(
            year = year,
            hasData = yearTxs.isNotEmpty(),
            txCount = yearTxs.size,
            totalIncome = yearSummary.totalIncome,
            totalConsumption = yearSummary.consumptionExpenses,
            loanPrincipalPaid = yearSummary.loanPrincipalPaid,
            loanInterestPaid = yearSummary.loanInterestPaid,
            loanChargesPaid = yearSummary.loanChargesPaid,
            investmentContributions = yearSummary.investmentContributions,
            insurancePremiums = yearSummary.insurancePremiums,
            totalRealExpenses = yearSummary.totalRealExpenses,
            netSavings = yearSummary.savingsAmount,
            savingsRatePct = yearSummary.savingsRatePercent,
            missingInterestEmiCount = yearSummary.missingInterestEmiCount,
            topCategories = topCategories,
            topMerchants = topMerchants,
            highestSpendMonth = highestSpendMonth,
            mostFrugalActiveMonth = mostFrugalMonth,
            biggestSingleExpense = biggestSingle,
            monthlyBreakdown = monthlyBreakdown
        )
    }
}
