package com.example.domain

import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.CategoryRuleEntity
import com.example.data.CreditCardEntity
import java.util.Locale

data class QuickTextParseResult(
    val amount: Double?,
    val isIncome: Boolean,
    val note: String,
    val categoryName: String?,
    val paymentModeKey: String?,
    val tags: String
)

/**
 * Pure, deterministic parser for one-line quick expense/income entry, e.g.:
 *  - "Lunch 250"
 *  - "Swiggy dinner 480.50 upi"
 *  - "Salary +85000"
 *  - "Netflix 649 card #sub"
 *  - "Coffee 180 cash"
 */
object QuickTextEntryParser {
    private val TAG_REGEX = Regex("""#([A-Za-z0-9_-]+)""")
    private val SIGNED_AMOUNT_REGEX = Regex("""(?<!\w)([+-]?)\s*(?:₹|rs\.?|inr)?\s*(\d[\d,]*(?:\.\d{1,2})?)\b""", RegexOption.IGNORE_CASE)

    fun parse(
        raw: String,
        categories: List<CategoryEntity> = MoneyUtils.DEFAULT_CATEGORIES,
        rules: List<CategoryRuleEntity> = emptyList(),
        accounts: List<AccountEntity> = emptyList(),
        cards: List<CreditCardEntity> = emptyList()
    ): QuickTextParseResult? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // 1. Extract explicit #tags
        val extractedTags = TAG_REGEX.findAll(trimmed)
            .map { it.groupValues[1].lowercase(Locale.US) }
            .distinct()
            .toList()
        var working = TAG_REGEX.replace(trimmed, " ").trim()

        // 2. Extract amount (prefer last numeric token unless + prefix signals income)
        val matches = SIGNED_AMOUNT_REGEX.findAll(working).toList()
        val chosenMatch = matches.lastOrNull()
        val amount = chosenMatch?.groupValues?.getOrNull(2)
            ?.replace(",", "")
            ?.toDoubleOrNull()
            ?.let { MoneyUtils.round2(it) }
            ?.takeIf { it > 0.0 }

        val plusPrefix = chosenMatch?.groupValues?.getOrNull(1) == "+"
        if (chosenMatch != null && amount != null) {
            working = working.removeRange(chosenMatch.range).replace(Regex("""\s+"""), " ").trim()
        }

        // 3. Detect payment mode cue (account name, card name/last4, "upi"/"bank"/"cash"/"card")
        var paymentModeKey: String? = null
        val lowerTokens = working.lowercase(Locale.US).split(Regex("""\s+""")).filter { it.isNotBlank() }

        // Check exact account or card matches first
        val matchedCard = cards.firstOrNull { card ->
            val name = card.name.trim().lowercase(Locale.US)
            (name.isNotBlank() && working.contains(name, ignoreCase = true)) ||
                (card.last4.isNotBlank() && working.contains(card.last4))
        }
        val matchedAccount = accounts.firstOrNull { acc ->
            val name = acc.name.trim().lowercase(Locale.US)
            name.isNotBlank() && working.contains(name, ignoreCase = true)
        }

        when {
            matchedCard != null -> paymentModeKey = "c:${matchedCard.id}"
            matchedAccount != null -> paymentModeKey = "a:${matchedAccount.id}"
            lowerTokens.any { it in setOf("cash", "नकद") } -> {
                val cashAcc = accounts.firstOrNull { it.accountType.equals("Cash", ignoreCase = true) || it.name.contains("cash", ignoreCase = true) }
                if (cashAcc != null) paymentModeKey = "a:${cashAcc.id}"
            }
            lowerTokens.any { it in setOf("upi", "gpay", "phonepe", "paytm", "bank", "imps", "neft") } -> {
                val bankAcc = accounts.firstOrNull { !it.accountType.equals("Cash", ignoreCase = true) } ?: accounts.firstOrNull()
                if (bankAcc != null) paymentModeKey = "a:${bankAcc.id}"
            }
            lowerTokens.any { it in setOf("card", "credit", "cc") } -> {
                val firstCard = cards.firstOrNull()
                if (firstCard != null) paymentModeKey = "c:${firstCard.id}"
            }
        }

        // Clean trailing payment-hint tokens ("upi", "cash", "card", account name) from note so note stays tidy
        val cleanupWords = setOf("upi", "cash", "card", "credit", "gpay", "phonepe", "paytm", "via", "by", "on", "at")
        val cleanedWords = working.split(Regex("""\s+""")).filter { w ->
            val lw = w.lowercase(Locale.US)
            lw.isNotBlank() && lw !in cleanupWords
        }
        val cleanNote = cleanedWords.joinToString(" ").ifBlank { working }

        // 4. Income vs Expense detection
        val isIncome = plusPrefix ||
            lowerTokens.any { it in setOf("income", "salary", "bonus", "dividend", "cashback", "refund", "received", "interest") } ||
            cleanNote.contains("salary", ignoreCase = true)

        // 5. Category inference (user rules -> built-in keyword map -> category name token)
        val matchedRule = rules.firstOrNull { rule ->
            rule.keyword.isNotBlank() && cleanNote.contains(rule.keyword, ignoreCase = true)
        }?.categoryName

        val matchedCategory = matchedRule
            ?: categories.firstOrNull { cat ->
                cleanNote.contains(cat.name, ignoreCase = true)
            }?.name
            ?: inferDefaultCategory(cleanNote, categories, isIncome)

        return QuickTextParseResult(
            amount = amount,
            isIncome = isIncome,
            note = cleanNote.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() },
            categoryName = matchedCategory,
            paymentModeKey = paymentModeKey,
            tags = extractedTags.joinToString(",")
        )
    }

    private fun inferDefaultCategory(
        note: String,
        categories: List<CategoryEntity>,
        isIncome: Boolean
    ): String? {
        val n = note.lowercase(Locale.US)
        if (isIncome) {
            return categories.firstOrNull { it.name.equals("Salary", ignoreCase = true) || it.name.equals("Income", ignoreCase = true) }?.name
        }
        val targetName = when {
            listOf("lunch", "dinner", "breakfast", "coffee", "tea", "swiggy", "zomato", "food", "grocery", "groceries", "milk", "snack", "cafe", "restaurant")
                .any { n.contains(it) } -> "Food"
            listOf("uber", "ola", "metro", "bus", "petrol", "fuel", "diesel", "flight", "train", "auto", "cab", "parking")
                .any { n.contains(it) } -> "Transport"
            listOf("rent", "electricity", "wifi", "internet", "mobile", "recharge", "gas", "water", "bill", "emi", "insurance")
                .any { n.contains(it) } -> "Bills"
            listOf("amazon", "flipkart", "myntra", "shopping", "clothes", "shoes", "mall")
                .any { n.contains(it) } -> "Shopping"
            listOf("netflix", "spotify", "movie", "cinema", "prime", "hotstar", "game")
                .any { n.contains(it) } -> "Entertainment"
            listOf("pharmacy", "doctor", "hospital", "medicine", "chemist", "clinic", "health")
                .any { n.contains(it) } -> "Health"
            listOf("sip", "mutual", "ppf", "nps", "gold", "fd", "stock", "etf")
                .any { n.contains(it) } -> MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS
            else -> null
        }
        return targetName?.let { target ->
            categories.firstOrNull { it.name.equals(target, ignoreCase = true) }?.name ?: target
        }
    }
}
