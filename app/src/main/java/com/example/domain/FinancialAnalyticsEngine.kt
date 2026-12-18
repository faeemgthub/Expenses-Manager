package com.example.domain

import com.example.data.AccountEntity
import com.example.data.AssetEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.NetWorthSnapshotEntity
import com.example.data.RecurringEntity
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.vault.data.VaultAsset
import com.example.vault.data.VaultBankAccount
import com.example.vault.data.VaultInvestment
import com.example.vault.data.VaultLiability
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class TransactionKind(val label: String) {
    INCOME("Income"),
    CONSUMPTION_EXPENSE("Expense"),
    LOAN_EMI_REPAYMENT("Loan EMI"),
    INVESTMENT_CONTRIBUTION("Savings & Investments"),
    INSURANCE_PREMIUM("Insurance"),
    CREDIT_CARD_PAYMENT("Card Bill"),
    INTERNAL_TRANSFER("Transfer"),
    REFUND("Refund"),
    REIMBURSEMENT("Reimbursement")
}

data class LoanEmiSplitResult(
    val principal: Double,
    val interest: Double,
    val charges: Double,
    val isEstimated: Boolean,
    val outstandingBefore: Double? = null,
    val outstandingAfter: Double? = null
)

enum class FinancialReportType(val title: String) {
    MONTHLY_SUMMARY("Monthly Summary"),
    YEARLY_FINANCIAL("Yearly Financial"),
    INCOME_REPORT("Income Report"),
    EXPENSE_REPORT("Expense Report"),
    CATEGORY_ANALYSIS("Category Analysis"),
    ACCOUNT_WISE_REPORT("Account-Wise Report"),
    LOAN_REPAYMENT_REPORT("Loan Repayment"),
    INVESTMENT_CONTRIBUTION_REPORT("Investments"),
    CASH_FLOW_ANALYSIS("Cash Flow Analysis"),
    BUDGET_PERFORMANCE("Budget Performance"),
    NET_WORTH_REPORT("Net Worth Report"),
    CUSTOM_DATE_RANGE("Custom Date Range")
}

data class PeriodFinancialSummary(
    val totalIncome: Double,
    val consumptionExpenses: Double,
    val loanPrincipalPaid: Double,
    val loanInterestPaid: Double,
    val loanChargesPaid: Double,
    val totalLoanRepayments: Double,
    val investmentContributions: Double,
    val insurancePremiums: Double,
    val creditCardPayments: Double,
    val internalTransfers: Double,
    val totalCashOutflow: Double,
    val netCashFlow: Double,
    val savingsRatePercent: Double?,
    val isCashDeficit: Boolean,
    val isMonthToDate: Boolean,
    val openingBalance: Double,
    val closingBalance: Double,
    val incomeCount: Int,
    val expenseCount: Int,
    val totalCount: Int,
    /** Real expenses = consumption + loan interest + loan charges + insurance (excludes loan principal & investments). */
    val totalRealExpenses: Double = MoneyUtils.addMoney(
        MoneyUtils.addMoney(consumptionExpenses, loanInterestPaid),
        MoneyUtils.addMoney(loanChargesPaid, insurancePremiums)
    ),
    /** Real savings = income - totalRealExpenses. */
    val savingsAmount: Double = MoneyUtils.subMoney(
        totalIncome,
        MoneyUtils.addMoney(
            MoneyUtils.addMoney(consumptionExpenses, loanInterestPaid),
            MoneyUtils.addMoney(loanChargesPaid, insurancePremiums)
        )
    ),
    val loanEmiCount: Int = 0,
    val investmentCount: Int = 0,
    /** Credit-card consumption purchases (excluded from bank cash outflow to prevent double-counting when the card bill is paid). */
    val creditCardPurchases: Double = 0.0,
    /** Refunds offset consumption expenses rather than inflating earned income. */
    val refundsTotal: Double = 0.0,
    /** Reimbursements tracked separately from ordinary consumption & earned income. */
    val reimbursementsTotal: Double = 0.0,
    /** True when one or more historical EMIs lacked stored principal/interest splits and could not be verified. */
    val hasEstimatedLoanSplits: Boolean = false,
    val estimatedLoanSplitCount: Int = 0,
    /** Number of EMI transactions in the period that have NO stored split (interest missing -> savings rate is only an upper bound). */
    val missingInterestEmiCount: Int = 0
)

data class SavingsRateTrustDisplay(
    val label: String,
    val note: String?,
    val isAmberWarning: Boolean,
    val isDeficit: Boolean,
    val missingInterestEmiCount: Int
)

data class NetWorthBreakdown(
    val liquidAssets: Double,
    val goalsAssets: Double,
    val receivables: Double,
    val vaultUnlinkedAssets: Double,
    val totalAssets: Double,
    val loanLiabilities: Double,
    val cardLiabilities: Double,
    val payables: Double,
    val vaultUnlinkedLiabilities: Double,
    val totalLiabilities: Double,
    val netWorth: Double,
    val recordedAssets: Double = 0.0
) {
    companion object {
        val EMPTY = NetWorthBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    }
}

data class NetWorthTrendResult(
    val points: List<Pair<String, Double>>,
    val historyStartLabel: String,
    val hasEnoughHistory: Boolean,
    val usesSavedSnapshots: Boolean
)

data class FinancialInsightItem(
    val message: String,
    val isWarning: Boolean
)

data class AccountPeriodSummary(
    val account: AccountEntity,
    val openingBalance: Double,
    val totalCredits: Double,
    val totalDebits: Double,
    val closingBalance: Double,
    val txCount: Int
)

data class DuplicateTransactionGroup(
    val key: String,
    val date: String,
    val amount: Double,
    val transactions: List<TransactionEntity>
)

data class DataQualityReport(
    val duplicateGroups: List<DuplicateTransactionGroup>,
    val misclassifiedInvestments: List<TransactionEntity>,
    val invalidAmountOrDate: List<TransactionEntity>,
    val unreconciledAccounts: List<AccountEntity>
) {
    val totalIssues: Int
        get() = duplicateGroups.size +
            misclassifiedInvestments.size +
            invalidAmountOrDate.size +
            unreconciledAccounts.size
}

data class FinancialCalendarEvent(
    val id: String,
    val title: String,
    val type: String,
    val dateYmd: String,
    val dayOfMonth: Int,
    val amount: Double,
    val isPaid: Boolean
)

data class EmergencyFundStatus(
    val liquidCash: Double,
    val averageMonthlyEssentialBurn: Double,
    val targetMonths: Int,
    val targetAmount: Double,
    val monthsCovered: Double,
    val shortfall: Double
)

data class DebtFreePlan(
    val totalDebt: Double,
    val avalancheMonths: Int,
    val avalancheTotalInterest: Double,
    val avalancheOrder: List<String>,
    val snowballMonths: Int,
    val snowballTotalInterest: Double,
    val snowballOrder: List<String>
)

data class MerchantSummaryRow(
    val merchant: String,
    val totalSpent: Double,
    val txCount: Int,
    val averageAmount: Double,
    val topCategory: String
)

data class MonthComparisonRow(
    val year: Int,
    val month: Int,
    val monthLabel: String,
    val income: Double,
    val consumption: Double,
    val loanRepayments: Double,
    val investments: Double,
    val insurance: Double,
    val totalOutflow: Double,
    val netCashFlow: Double
)

data class RecurringCommitmentAnalysisRow(
    val id: String,
    val title: String,
    val group: String,
    val category: String,
    val monthlyCost: Double,
    val annualCost: Double,
    val dueDay: Int,
    val isPaidThisMonth: Boolean
)

data class SubscriptionRecurringAnalysis(
    val items: List<RecurringCommitmentAnalysisRow>,
    val totalMonthlyCommitment: Double,
    val totalAnnualizedCommitment: Double,
    val recurringBillsMonthly: Double,
    val loanEmisMonthly: Double,
    val cardDuesMonthly: Double,
    val insuranceMonthlyEq: Double,
    val paidCount: Int,
    val pendingCount: Int
)

data class CashFlowForecastMonth(
    val year: Int,
    val month: Int,
    val monthLabel: String,
    val estimatedIncome: Double,
    val scheduledCommitments: Double,
    val estimatedOtherSpend: Double,
    val estimatedNetCashFlow: Double,
    val projectedClosingLiquidBalance: Double,
    val isEstimate: Boolean = true
)

data class CashFlowForecastReport(
    val startingLiquidBalance: Double,
    val historicalMonthsUsed: Int,
    val averageMonthlyIncome: Double,
    val averageMonthlyVariableSpend: Double,
    val months: List<CashFlowForecastMonth>,
    val basisSummary: String
)

enum class HealthTrafficLight { GREEN, AMBER, RED }

data class FinancialHealthMeasure(
    val key: String,
    val title: String,
    val valueLabel: String,
    val statusLabel: String,
    val light: HealthTrafficLight,
    val whatThisMeans: String,
    val whatToDo: String
)

data class NumberCalculationGuide(
    val key: String,
    val title: String,
    val formula: String,
    val liveResult: String,
    val liveWorkedExample: String,
    val plainExplanation: String
)

data class FinancialHealthDashboard(
    val overallScore: Int,
    val ratingLabel: String,
    val hasEnoughData: Boolean,
    val savingsRatePercent: Double?,
    val emergencyMonthsCovered: Double,
    val monthlyIncome: Double,
    val monthlyEmiBurden: Double,
    val emiToIncomePercent: Double?,
    val creditCardUtilizationPercent: Double?,
    val activeInsuranceCount: Int,
    val dataQualityIssues: Int,
    val observations: List<String>,
    val onTimePaymentsPercent: Double? = null,
    val measures: List<FinancialHealthMeasure> = emptyList()
)

/**
 * Single source of truth for transaction classification, period P&L / Cash-Flow reconciliation,
 * account opening/closing balance reconstruction, duplicate detection, data quality scanning,
 * emergency fund tracking, Avalanche vs Snowball debt payoff modeling, and multi-period comparisons.
 */
object FinancialAnalyticsEngine {

    private fun wordBoundaryRegex(phrase: String): Regex {
        val trimmed = phrase.trim()
        val body = trimmed.split(Regex("\\s+")).joinToString("\\s+") { Regex.escape(it) }
        val startBound = if (trimmed.isNotEmpty() && trimmed.first().isLetterOrDigit()) "\\b" else ""
        val endBound = if (trimmed.isNotEmpty() && trimmed.last().isLetterOrDigit()) "\\b" else ""
        return Regex("$startBound$body$endBound", RegexOption.IGNORE_CASE)
    }

    private val INVESTMENT_KEYWORDS = listOf(
        "ppf", "sip", "mutual fund", "mf", "nps", "epf", "vpf", "elss", "fd", "fixed deposit",
        "rd", "recurring deposit", "sukanya", "ssy", "stocks", "equity", "zerodha", "groww",
        "kuvera", "coin", "demat", "sgb", "sovereign gold", "gold etf", "etf", "index fund",
        "nifty", "sensex", "investment", "savings goal", "goal:"
    )

    private val INSURANCE_KEYWORDS = listOf(
        "insurance", "policy", "lic", "term plan", "term life", "health policy", "mediclaim",
        "star health", "hdfc ergo", "icici lombard", "max bupa", "niva bupa",
        "care health", "policybazaar", "max life", "axis max life", "sbi life", "hdfc life",
        "icici prudential", "tata aia", "bajaj allianz", "kotak life", "aditya birla",
        "birla sun life", "acko", "digit insurance", "oriental insurance",
        "new india assurance", "united india", "national insurance",
        "life insurance", "health insurance", "motor insurance", "car insurance", "bike insurance"
    )

    private val LOAN_EMI_PHRASES = listOf(
        "loan emi", "emi", "loan prepayment", "loan installment"
    )

    private val CARD_BILL_PHRASES = listOf(
        "credit card bill", "credit card payment", "card bill", "card payment"
    )

    private val INVESTMENT_REGEXES: List<Regex> = INVESTMENT_KEYWORDS.map(::wordBoundaryRegex)
    private val INSURANCE_REGEXES: List<Regex> = INSURANCE_KEYWORDS.map(::wordBoundaryRegex)
    private val LOAN_EMI_REGEXES: List<Regex> = LOAN_EMI_PHRASES.map(::wordBoundaryRegex)
    private val CARD_BILL_REGEXES: List<Regex> = CARD_BILL_PHRASES.map(::wordBoundaryRegex)

    private fun parseTagTokens(tags: String): List<String> =
        tags.split(",").map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }

    private fun hasExplicitLoanOrEmiTag(tagTokens: List<String>, rawTags: String): Boolean {
        if (extractLoanIdFromTags(rawTags) != null) return true
        return tagTokens.any { token ->
            token == "emi" || token == "loan" || token == "prepayment" || token.startsWith("loan:")
        }
    }

    fun classifyTransaction(tx: TransactionEntity): TransactionKind {
        // 1. Honor explicit user-confirmed reclassification override first
        val explicit = tx.txKind.trim()
        if (explicit.isNotEmpty()) {
            TransactionKind.entries.firstOrNull { it.name.equals(explicit, ignoreCase = true) }?.let {
                return it
            }
        }

        val tagTokens = parseTagTokens(tx.tags)
        val noteLower = tx.note.lowercase(Locale.US)
        val catLower = tx.category.lowercase(Locale.US)
        val combined = "$catLower $noteLower ${tagTokens.joinToString(" ")}"

        // 2. Refunds and reimbursements take precedence over generic income/expense flags
        if (tagTokens.any { it == "refund" } || catLower == "refund" || catLower == "refunds") {
            return TransactionKind.REFUND
        }
        if (tagTokens.any { it == "reimbursement" } || catLower == "reimbursement" || catLower == "reimbursements") {
            return TransactionKind.REIMBURSEMENT
        }

        // 3. Income classifies as INCOME
        if (tx.isIncome) return TransactionKind.INCOME

        // 4. Explicit system & structural tags (card payments, transfers)
        if (MoneyUtils.isCardBillPayment(tx) || tagTokens.any { it == "card-payment" }) {
            return TransactionKind.CREDIT_CARD_PAYMENT
        }
        if (tagTokens.any { it == "transfer" } || catLower == "transfer") {
            return TransactionKind.INTERNAL_TRANSFER
        }

        // 5. Insurance checked BEFORE loan EMI (explicit tags, category, and whole-word regexes)
        val hasLinkedLoanId = extractLoanIdFromTags(tx.tags) != null
        val hasLinkedCardId = MoneyUtils.extractCardIdFromTags(tx.tags) != null
        if (tagTokens.any { it == "insurance" || it.startsWith("ins:") } || catLower == "insurance") {
            return TransactionKind.INSURANCE_PREMIUM
        }
        val isExplicitLoanTagged = hasExplicitLoanOrEmiTag(tagTokens, tx.tags)
        if (!hasLinkedLoanId && !hasLinkedCardId && INSURANCE_REGEXES.any { it.containsMatchIn(combined) }) {
            return TransactionKind.INSURANCE_PREMIUM
        }

        // 6. Loan EMI: linked loan ID, explicit emi/loan/prepayment tag, or whole-word EMI phrase
        if (isExplicitLoanTagged || (!hasLinkedCardId && LOAN_EMI_REGEXES.any { it.containsMatchIn(combined) })) {
            return TransactionKind.LOAN_EMI_REPAYMENT
        }

        // 7. Credit card bill payment phrases (whole words, case-insensitive)
        if (CARD_BILL_REGEXES.any { it.containsMatchIn(combined) }) {
            return TransactionKind.CREDIT_CARD_PAYMENT
        }

        // 8. Savings & Investments (explicit tags, category, or whole-word regex match)
        if (tagTokens.any { it == "investment" || it == "goal" || it.startsWith("goal:") } ||
            catLower == "investment" || catLower == "investments" || catLower == "savings" ||
            catLower == "savings & investments" || catLower == "savings and investments"
        ) {
            return TransactionKind.INVESTMENT_CONTRIBUTION
        }
        if (INVESTMENT_REGEXES.any { it.containsMatchIn(combined) }) {
            return TransactionKind.INVESTMENT_CONTRIBUTION
        }

        return TransactionKind.CONSUMPTION_EXPENSE
    }

    /**
     * Returns true when a transaction has NO confirmed `txKind` and NO authoritative system link
     * (`loan:<id>`, `card:<id>`, `transfer`) and was auto-suggested into a non-default category
     * (Loan EMI, Card Bill, Insurance, Savings & Investments, etc.) so the UI can show
     * "Auto-classified: <type>" with one-tap Confirm / Change / Link without rewriting old rows.
     */
    fun isAutoClassifiedSpecial(tx: TransactionEntity): Boolean {
        if (tx.isIncome) return false
        if (tx.txKind.trim().isNotEmpty()) return false
        val tagTokens = parseTagTokens(tx.tags)
        val catLower = tx.category.lowercase(Locale.US)
        val hasAuthoritativeLink = extractLoanIdFromTags(tx.tags) != null ||
            MoneyUtils.extractCardIdFromTags(tx.tags) != null ||
            tagTokens.any { it == "transfer" || it.startsWith("ins:") } ||
            catLower == "transfer"
        if (hasAuthoritativeLink) return false
        return classifyTransaction(tx) != TransactionKind.CONSUMPTION_EXPENSE
    }

    data class TransactionClassificationInfo(
        val kind: TransactionKind,
        val isAutoSuggested: Boolean,
        val isConfirmed: Boolean,
        val linkedLoanId: Long?,
        val linkedCardId: Long?,
        val needsLoanLink: Boolean,
        val needsCardLink: Boolean,
        val suggestedLoan: LoanEntity? = null,
        val suggestedCard: CreditCardEntity? = null
    )

    private val LINK_STOPWORDS = setOf(
        "loan", "emi", "bill", "card", "payment", "pay", "prepayment", "installment",
        "credit", "bank", "account", "the", "for", "to", "from", "and", "of", "monthly"
    )

    private fun extractDistinctiveTokens(text: String): Set<String> =
        text.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in LINK_STOPWORDS }
            .toSet()

    fun findBestMatchingLoan(tx: TransactionEntity, loans: List<LoanEntity>): LoanEntity? {
        if (loans.isEmpty()) return null
        val linkedId = extractLoanIdFromTags(tx.tags)
        if (linkedId != null) {
            loans.firstOrNull { it.id == linkedId }?.let { return it }
        }
        val txTokens = extractDistinctiveTokens("${tx.note} ${tx.category} ${tx.tags}")
        val noteLower = tx.note.lowercase(Locale.US)
        var best: LoanEntity? = null
        var bestScore = 0
        loans.forEach { loan ->
            var score = 0
            if (loan.name.isNotBlank() && noteLower.contains(loan.name.lowercase(Locale.US))) {
                score += 10
            }
            val loanTokens = extractDistinctiveTokens(loan.name)
            score += txTokens.intersect(loanTokens).size * 3
            if (abs(loan.emi - tx.amount) < 1.0) {
                score += 2
            }
            if (score > bestScore) {
                bestScore = score
                best = loan
            }
        }
        return best ?: if (loans.size == 1) loans.first() else null
    }

    fun findBestMatchingCard(tx: TransactionEntity, cards: List<CreditCardEntity>): CreditCardEntity? {
        if (cards.isEmpty()) return null
        val linkedId = MoneyUtils.extractCardIdFromTags(tx.tags)
        if (linkedId != null) {
            cards.firstOrNull { it.id == linkedId }?.let { return it }
        }
        val txTokens = extractDistinctiveTokens("${tx.note} ${tx.category} ${tx.tags}")
        val noteLower = tx.note.lowercase(Locale.US)
        var best: CreditCardEntity? = null
        var bestScore = 0
        cards.forEach { card ->
            var score = 0
            if (card.name.isNotBlank() && noteLower.contains(card.name.lowercase(Locale.US))) {
                score += 10
            }
            if (card.last4.isNotBlank() && noteLower.contains(card.last4.lowercase(Locale.US))) {
                score += 8
            }
            val cardTokens = extractDistinctiveTokens(card.name)
            score += txTokens.intersect(cardTokens).size * 3
            if (score > bestScore) {
                bestScore = score
                best = card
            }
        }
        return best ?: if (cards.size == 1) cards.first() else null
    }

    fun inspectClassification(
        tx: TransactionEntity,
        loans: List<LoanEntity> = emptyList(),
        cards: List<CreditCardEntity> = emptyList()
    ): TransactionClassificationInfo {
        val kind = classifyTransaction(tx)
        val linkedLoanId = extractLoanIdFromTags(tx.tags)
        val linkedCardId = MoneyUtils.extractCardIdFromTags(tx.tags)
        val isAuto = isAutoClassifiedSpecial(tx)
        val needsLoanLink = !tx.isIncome && kind == TransactionKind.LOAN_EMI_REPAYMENT && linkedLoanId == null
        val needsCardLink = !tx.isIncome && kind == TransactionKind.CREDIT_CARD_PAYMENT && linkedCardId == null
        return TransactionClassificationInfo(
            kind = kind,
            isAutoSuggested = isAuto,
            isConfirmed = tx.txKind.trim().isNotEmpty(),
            linkedLoanId = linkedLoanId,
            linkedCardId = linkedCardId,
            needsLoanLink = needsLoanLink,
            needsCardLink = needsCardLink,
            suggestedLoan = if (kind == TransactionKind.LOAN_EMI_REPAYMENT) findBestMatchingLoan(tx, loans) else null,
            suggestedCard = if (kind == TransactionKind.CREDIT_CARD_PAYMENT) findBestMatchingCard(tx, cards) else null
        )
    }

    fun looksLikeMisclassifiedInvestment(tx: TransactionEntity): Boolean {
        if (tx.isIncome) return false
        val explicit = tx.txKind.trim()
        if (explicit.equals(TransactionKind.INVESTMENT_CONTRIBUTION.name, ignoreCase = true)) return false
        if (explicit.equals(TransactionKind.CONSUMPTION_EXPENSE.name, ignoreCase = true)) return false
        val catLower = tx.category.lowercase(Locale.US)
        val noteLower = tx.note.lowercase(Locale.US)
        val isGenericCat = catLower !in setOf("investment", "investments", "savings", "savings & investments", "savings and investments")
        val matchesInv = INVESTMENT_REGEXES.any { it.containsMatchIn(noteLower) }
        return isGenericCat && matchesInv
    }

    fun extractLoanIdFromTags(tags: String): Long? {
        return tags.split(",")
            .map { it.trim() }
            .firstOrNull { it.startsWith("loan:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            ?.toLongOrNull()
    }

    fun extractTagDouble(tags: String, prefix: String): Double? {
        return tags.split(",")
            .map { it.trim() }
            .firstOrNull { it.startsWith(prefix, ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            ?.toDoubleOrNull()
    }

    fun extractInterestSource(tags: String): String? {
        val tok = tags.split(",")
            .map { it.trim() }
            .firstOrNull { it.startsWith("interest_src:", ignoreCase = true) }
            ?: return null
        return tok.substringAfter(":").trim().lowercase(Locale.US).ifBlank { null }
    }

    fun hasStoredEmiSplit(tx: TransactionEntity): Boolean {
        if (tx.principalPart > 0.005 || tx.interestPart > 0.005 || tx.chargesPart > 0.005) return true
        val src = extractInterestSource(tx.tags)
        return src == "statement" || src == "estimated" || src == "formula"
    }

    /**
     * Reconstructs a loan's historical balance just prior to [tx] by starting from [loan.outstanding]
     * and adding back principal paid on the same loan in transactions occurring after [tx], unless
     * a reliable `bal_before:<amount>` tag is already stored on [tx].
     * Estimates reducing-balance monthly interest using [loan.interestRate] at that date.
     */
    fun estimateLoanEmiSplitAtDate(
        tx: TransactionEntity,
        loan: LoanEntity,
        allTransactions: List<TransactionEntity> = emptyList()
    ): LoanEmiSplitResult {
        val amt = MoneyUtils.round2(tx.amount)
        val charges = MoneyUtils.round2(tx.chargesPart.coerceAtLeast(0.0))
        val netAmt = max(0.0, MoneyUtils.subMoney(amt, charges))
        val txDate = tx.date.trim().take(10)

        val storedBalBefore = extractTagDouble(tx.tags, "bal_before:")?.takeIf { it > 0.01 }
        val reconstructedBalBefore = storedBalBefore ?: run {
            val tagLoanId = extractLoanIdFromTags(tx.tags)
            val txAlreadyAdjustsThisLoan = !BalanceLedgerCalculator.hasNoBalanceTag(tx.tags) &&
                !BalanceLedgerCalculator.hasLoanNoBalanceTag(tx.tags) &&
                tagLoanId == loan.id

            val subsequentPrincipal = allTransactions
                .distinctBy { it.id }
                .filter { other ->
                    if (other.id == tx.id || other.isIncome) return@filter false
                    if (BalanceLedgerCalculator.hasNoBalanceTag(other.tags) || BalanceLedgerCalculator.hasLoanNoBalanceTag(other.tags)) {
                        return@filter false
                    }
                    val otherLoanId = extractLoanIdFromTags(other.tags)
                    if (otherLoanId != loan.id) return@filter false
                    val od = other.date.trim().take(10)
                    od > txDate || (od == txDate && other.id > tx.id)
                }
                .fold(0.0) { acc, other ->
                    MoneyUtils.addMoney(acc, BalanceLedgerCalculator.resolveLoanPrincipalEffect(other))
                }

            val selfPriorPrincipal = if (txAlreadyAdjustsThisLoan) {
                BalanceLedgerCalculator.resolveLoanPrincipalEffect(tx)
            } else 0.0

            MoneyUtils.addMoney(
                loan.outstanding.coerceAtLeast(0.0),
                MoneyUtils.addMoney(subsequentPrincipal, selfPriorPrincipal)
            )
        }

        if (netAmt <= 0.005) {
            return LoanEmiSplitResult(
                principal = 0.0,
                interest = 0.0,
                charges = charges,
                isEstimated = true,
                outstandingBefore = reconstructedBalBefore,
                outstandingAfter = reconstructedBalBefore
            )
        }

        val comp = BalanceLedgerCalculator.computeLoanEmiSplit(
            balanceBefore = reconstructedBalBefore,
            annualRate = loan.interestRate,
            emiAmount = netAmt,
            manualInterestOverride = null
        )
        return LoanEmiSplitResult(
            principal = comp.principalPart,
            interest = comp.interestPart,
            charges = charges,
            isEstimated = true,
            outstandingBefore = comp.balanceBefore,
            outstandingAfter = comp.balanceAfterEmi
        )
    }

    /**
     * Splits an EMI payment into (principal, interest, charges) with explicit estimation metadata.
     *
     * Rules:
     * 1. If the transaction stores explicit principal/interest/charges parts, return them directly;
     *    `isEstimated` is true if explicitly tagged `interest_src:estimated`, else false.
     * 2. Else if reliable historical balance (`bal_before:<amount>`) is recorded in tags along with a rate,
     *    compute the reducing-balance split from that historical balance and mark `isEstimated = true`.
     * 3. NEVER reconstruct historical interest from today's mutated `loan.outstanding` balance automatically; mark
     *    unsplit legacy EMIs as `isEstimated = true` with `interest = 0.0` so estimated interest is
     *    never presented as verified actual interest.
     */
    fun splitLoanEmiPaymentDetailed(
        tx: TransactionEntity,
        loans: List<LoanEntity> = emptyList()
    ): LoanEmiSplitResult {
        val amt = MoneyUtils.round2(tx.amount)
        val balBefore = extractTagDouble(tx.tags, "bal_before:")
        val balAfter = extractTagDouble(tx.tags, "bal_after:")
        val interestSrc = extractInterestSource(tx.tags)

        if (tx.principalPart > 0.0 || tx.interestPart > 0.0 || tx.chargesPart > 0.0) {
            return LoanEmiSplitResult(
                principal = MoneyUtils.round2(tx.principalPart),
                interest = MoneyUtils.round2(tx.interestPart),
                charges = MoneyUtils.round2(tx.chargesPart),
                isEstimated = interestSrc == "estimated",
                outstandingBefore = balBefore,
                outstandingAfter = balAfter
            )
        }

        val tagRate = extractTagDouble(tx.tags, "rate:")
        val tagLoanId = extractLoanIdFromTags(tx.tags)
        val matchedLoan = loans.firstOrNull { l -> tagLoanId != null && l.id == tagLoanId }
            ?: loans.firstOrNull { l ->
                l.name.isNotBlank() && tx.note.contains(l.name, ignoreCase = true)
            }
        val effectiveRate = tagRate ?: matchedLoan?.interestRate ?: 0.0

        // Only compute reducing-balance interest when a reliable historical balance-before-payment exists.
        if (balBefore != null && balBefore > 0.01 && effectiveRate > 0.0) {
            val computedInterest = MoneyUtils.round2(min(amt, balBefore * effectiveRate / 1200.0))
            val computedPrincipal = max(0.0, MoneyUtils.subMoney(amt, computedInterest))
            return LoanEmiSplitResult(
                principal = computedPrincipal,
                interest = computedInterest,
                charges = 0.0,
                isEstimated = true,
                outstandingBefore = balBefore,
                outstandingAfter = balAfter ?: max(0.0, MoneyUtils.subMoney(balBefore, computedPrincipal))
            )
        }

        // Legacy historical EMI without stored split or historical balance: do NOT fabricate interest from today's balance.
        return LoanEmiSplitResult(
            principal = amt,
            interest = 0.0,
            charges = 0.0,
            isEstimated = true,
            outstandingBefore = balBefore,
            outstandingAfter = balAfter
        )
    }

    /**
     * Backwards-compatible tuple wrapper returning (principal, interest, charges) via [splitLoanEmiPaymentDetailed].
     */
    fun splitLoanEmiPayment(
        tx: TransactionEntity,
        loans: List<LoanEntity> = emptyList()
    ): Triple<Double, Double, Double> {
        val res = splitLoanEmiPaymentDetailed(tx, loans)
        return Triple(res.principal, res.interest, res.charges)
    }

    private fun isCreditCardMode(paymentMode: String): Boolean =
        paymentMode.trim().startsWith("c:", ignoreCase = true)

    /** True if this transaction belongs to true spending categories (excludes EMIs, investments, card bills, transfers). */
    fun isSpendingCategoryTransaction(tx: TransactionEntity): Boolean {
        return when (classifyTransaction(tx)) {
            TransactionKind.CONSUMPTION_EXPENSE, TransactionKind.INSURANCE_PREMIUM -> true
            else -> false
        }
    }

    data class TopSpendingCategoryResult(
        val category: String,
        val amount: Double,
        val sharePct: Double
    )

    /**
     * Computes the largest true spending category for [startYmd..endYmd] using the exact same
     * deduplication, date-range, and spending-category predicate as [summarizePeriod].
     * Guarantees [TopSpendingCategoryResult.sharePct] is always strictly in 0.0..100.0.
     */
    fun computeTopSpendingCategory(
        transactions: List<TransactionEntity>,
        startYmd: String,
        endYmd: String,
        summary: PeriodFinancialSummary
    ): TopSpendingCategoryResult? {
        val spendingTxs = transactions
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= startYmd && d <= endYmd && isSpendingCategoryTransaction(it)
            }
        if (spendingTxs.isEmpty()) return null
        val byCat = spendingTxs
            .groupBy { it.category }
            .mapValues { (_, list) -> list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }
        val top = byCat.maxByOrNull { it.value } ?: return null
        val totalSpendingCategories = byCat.values.fold(0.0) { acc, v -> MoneyUtils.addMoney(acc, v) }
        val denominator = max(totalSpendingCategories, summary.totalRealExpenses)
        val pct = if (denominator > 0.005) {
            MoneyUtils.round2(((top.value / denominator) * 100.0).coerceIn(0.0, 100.0))
        } else 0.0
        return TopSpendingCategoryResult(
            category = top.key,
            amount = top.value,
            sharePct = pct
        )
    }

    fun summarizePeriod(
        transactions: List<TransactionEntity>,
        transfers: List<TransferEntity>,
        accounts: List<AccountEntity>,
        startYmd: String,
        endYmd: String,
        allTransactionsForBalance: List<TransactionEntity>? = null,
        loans: List<LoanEntity> = emptyList()
    ): PeriodFinancialSummary {
        val periodTxs = transactions
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= startYmd && d <= endYmd
            }

        var income = 0.0
        var consumption = 0.0
        var loanPrincipal = 0.0
        var loanInterest = 0.0
        var loanCharges = 0.0
        var totalLoans = 0.0
        var investments = 0.0
        var insurance = 0.0
        var cardPayments = 0.0
        var cardPurchases = 0.0
        var refunds = 0.0
        var reimbursements = 0.0
        var cardRefunds = 0.0
        var bankRefundAndReimbOffset = 0.0
        var bankCashOutflow = 0.0
        var txTransfers = 0.0
        var incomeCount = 0
        var expenseCount = 0
        var loanEmiCount = 0
        var investmentCount = 0
        var estimatedLoanSplitCount = 0
        var missingInterestEmiCount = 0

        for (tx in periodTxs) {
            val amt = MoneyUtils.round2(tx.amount)
            val onCreditCard = isCreditCardMode(tx.paymentMode)
            when (classifyTransaction(tx)) {
                TransactionKind.INCOME -> {
                    income = MoneyUtils.addMoney(income, amt)
                    incomeCount++
                }
                TransactionKind.CONSUMPTION_EXPENSE -> {
                    consumption = MoneyUtils.addMoney(consumption, amt)
                    if (onCreditCard) {
                        cardPurchases = MoneyUtils.addMoney(cardPurchases, amt)
                    } else {
                        bankCashOutflow = MoneyUtils.addMoney(bankCashOutflow, amt)
                    }
                    expenseCount++
                }
                TransactionKind.LOAN_EMI_REPAYMENT -> {
                    totalLoans = MoneyUtils.addMoney(totalLoans, amt)
                    val split = splitLoanEmiPaymentDetailed(tx, loans)
                    loanPrincipal = MoneyUtils.addMoney(loanPrincipal, split.principal)
                    loanInterest = MoneyUtils.addMoney(loanInterest, split.interest)
                    loanCharges = MoneyUtils.addMoney(loanCharges, split.charges)
                    if (split.isEstimated) estimatedLoanSplitCount++
                    if (!hasStoredEmiSplit(tx)) missingInterestEmiCount++
                    if (!onCreditCard) {
                        bankCashOutflow = MoneyUtils.addMoney(bankCashOutflow, amt)
                    } else {
                        cardPurchases = MoneyUtils.addMoney(cardPurchases, amt)
                    }
                    loanEmiCount++
                    if (split.interest > 0.005 || split.charges > 0.005) expenseCount++
                }
                TransactionKind.INVESTMENT_CONTRIBUTION -> {
                    investments = MoneyUtils.addMoney(investments, amt)
                    if (!onCreditCard) {
                        bankCashOutflow = MoneyUtils.addMoney(bankCashOutflow, amt)
                    } else {
                        cardPurchases = MoneyUtils.addMoney(cardPurchases, amt)
                    }
                    investmentCount++
                }
                TransactionKind.INSURANCE_PREMIUM -> {
                    insurance = MoneyUtils.addMoney(insurance, amt)
                    if (!onCreditCard) {
                        bankCashOutflow = MoneyUtils.addMoney(bankCashOutflow, amt)
                    } else {
                        cardPurchases = MoneyUtils.addMoney(cardPurchases, amt)
                    }
                    expenseCount++
                }
                TransactionKind.CREDIT_CARD_PAYMENT -> {
                    // Card bill settlement reduces credit-card liability and is an actual bank cash debit,
                    // NEVER a second consumption expense.
                    cardPayments = MoneyUtils.addMoney(cardPayments, amt)
                    if (!onCreditCard) {
                        bankCashOutflow = MoneyUtils.addMoney(bankCashOutflow, amt)
                    }
                }
                TransactionKind.INTERNAL_TRANSFER -> {
                    txTransfers = MoneyUtils.addMoney(txTransfers, amt)
                }
                TransactionKind.REFUND -> {
                    refunds = MoneyUtils.addMoney(refunds, amt)
                    if (onCreditCard) {
                        cardRefunds = MoneyUtils.addMoney(cardRefunds, amt)
                    } else {
                        bankRefundAndReimbOffset = MoneyUtils.addMoney(bankRefundAndReimbOffset, amt)
                    }
                }
                TransactionKind.REIMBURSEMENT -> {
                    reimbursements = MoneyUtils.addMoney(reimbursements, amt)
                    if (!tx.isIncome && !onCreditCard) {
                        bankCashOutflow = MoneyUtils.addMoney(bankCashOutflow, amt)
                    } else if (tx.isIncome && !onCreditCard) {
                        bankRefundAndReimbOffset = MoneyUtils.addMoney(bankRefundAndReimbOffset, amt)
                    }
                }
            }
        }
        consumption = max(0.0, MoneyUtils.subMoney(consumption, refunds))
        cardPurchases = max(0.0, MoneyUtils.subMoney(cardPurchases, cardRefunds))
        bankCashOutflow = max(0.0, MoneyUtils.subMoney(bankCashOutflow, bankRefundAndReimbOffset))

        val periodTransfers = transfers
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= startYmd && d <= endYmd
            }
            .fold(0.0) { acc, tr -> MoneyUtils.addMoney(acc, tr.amount) }
        val internalTransfers = MoneyUtils.addMoney(txTransfers, periodTransfers)

        // Real expenses = net consumption (incl. card purchases minus refunds) + loan interest + loan charges + insurance
        // Loan principal (debt reduction), Savings & Investments, and Card Bill Settlements are NOT spending.
        val totalRealExpenses = MoneyUtils.addMoney(
            MoneyUtils.addMoney(consumption, loanInterest),
            MoneyUtils.addMoney(loanCharges, insurance)
        )
        val savingsAmount = MoneyUtils.subMoney(income, totalRealExpenses)

        // Total cash outflow = actual bank/cash debits only (credit-card purchases are excluded here because
        // cash leaves the bank only when the credit-card bill is settled, eliminating double-counting).
        val totalOutflow = MoneyUtils.round2(bankCashOutflow)
        val netCashFlow = MoneyUtils.subMoney(income, totalOutflow)

        // Zero-income-safe savings rate based on true expenses (excludes loan principal & investments)
        val savingsRate: Double? = if (income > 0.005) {
            MoneyUtils.round2((savingsAmount / income) * 100.0)
        } else null
        val isCashDeficit = netCashFlow < -0.005

        val today = MoneyUtils.todayYmd()
        val isMonthToDate = today in startYmd..endYmd

        val acctRows = summarizeByAccount(
            accounts = accounts,
            transactions = allTransactionsForBalance ?: transactions,
            transfers = transfers,
            startYmd = startYmd,
            endYmd = endYmd
        )
        val openingBal = acctRows.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.openingBalance) }
        val closingBal = acctRows.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.closingBalance) }

        return PeriodFinancialSummary(
            totalIncome = income,
            consumptionExpenses = consumption,
            loanPrincipalPaid = loanPrincipal,
            loanInterestPaid = loanInterest,
            loanChargesPaid = loanCharges,
            totalLoanRepayments = totalLoans,
            investmentContributions = investments,
            insurancePremiums = insurance,
            creditCardPayments = cardPayments,
            internalTransfers = internalTransfers,
            totalCashOutflow = totalOutflow,
            netCashFlow = netCashFlow,
            savingsRatePercent = savingsRate,
            isCashDeficit = isCashDeficit,
            isMonthToDate = isMonthToDate,
            openingBalance = openingBal,
            closingBalance = closingBal,
            incomeCount = incomeCount,
            expenseCount = expenseCount,
            totalCount = periodTxs.size,
            totalRealExpenses = totalRealExpenses,
            savingsAmount = savingsAmount,
            loanEmiCount = loanEmiCount,
            investmentCount = investmentCount,
            creditCardPurchases = cardPurchases,
            refundsTotal = refunds,
            reimbursementsTotal = reimbursements,
            hasEstimatedLoanSplits = estimatedLoanSplitCount > 0,
            estimatedLoanSplitCount = estimatedLoanSplitCount,
            missingInterestEmiCount = missingInterestEmiCount
        )
    }

    /**
     * Formats the savings rate with explicit EMI-interest trust semantics:
     * when one or more EMIs in the period lack stored interest splits, the true expense
     * may be higher than shown, so the rate is capped with `"up to X%"` in amber with a
     * clear count note (`"2 EMIs without interest"`) — never a plain green figure.
     */
    fun formatSavingsRateTrust(summary: PeriodFinancialSummary): SavingsRateTrustDisplay {
        if (summary.totalCount == 0) {
            return SavingsRateTrustDisplay(
                label = "No data",
                note = null,
                isAmberWarning = false,
                isDeficit = false,
                missingInterestEmiCount = 0
            )
        }
        val missing = summary.missingInterestEmiCount
        val missingNote = if (missing > 0) {
            "$missing ${if (missing == 1) "EMI" else "EMIs"} without interest"
        } else null
        val rate = summary.savingsRatePercent
        if (rate == null) {
            return SavingsRateTrustDisplay(
                label = "No income",
                note = missingNote,
                isAmberWarning = missing > 0,
                isDeficit = false,
                missingInterestEmiCount = missing
            )
        }
        val pct = kotlin.math.round(rate).toInt()
        if (missing > 0) {
            val lbl = if (pct < 0) "at least ${abs(pct)}% deficit" else "up to ${pct}%"
            return SavingsRateTrustDisplay(
                label = lbl,
                note = missingNote,
                isAmberWarning = true,
                isDeficit = pct < 0,
                missingInterestEmiCount = missing
            )
        }
        val lbl = if (pct < 0) "${abs(pct)}% deficit" else "${pct}% saved"
        return SavingsRateTrustDisplay(
            label = lbl,
            note = null,
            isAmberWarning = false,
            isDeficit = pct < 0,
            missingInterestEmiCount = 0
        )
    }

    /**
     * Single shared definition of Net Worth (Assets - Liabilities) used by Home, Accounts, Reports,
     * Financial Tools, PDF Reports, and Family Legacy Vault. Deduplicates linked Vault items.
     *
     * Net worth = accounts + assets + goals + money to receive (+ unlinked vault assets)
     *             - loans - cards - money to pay (- unlinked vault liabilities).
     */
    fun computeNetWorth(
        accounts: List<AccountEntity>,
        goals: List<SavingsGoalEntity> = emptyList(),
        ious: List<IouEntity> = emptyList(),
        loans: List<LoanEntity> = emptyList(),
        cards: List<CreditCardEntity> = emptyList(),
        vaultBanks: List<VaultBankAccount> = emptyList(),
        vaultInvestments: List<VaultInvestment> = emptyList(),
        vaultAssets: List<VaultAsset> = emptyList(),
        vaultLiabilities: List<VaultLiability> = emptyList(),
        assets: List<AssetEntity> = emptyList()
    ): NetWorthBreakdown {
        val accountIds = accounts.map { it.id }.toSet()
        val loanIds = loans.map { it.id }.toSet()
        val cardIds = cards.map { it.id }.toSet()

        val liquidAssets = accounts.fold(0.0) { acc, a -> MoneyUtils.addMoney(acc, a.balance) }
        val recordedAssetsTotal = assets.fold(0.0) { acc, a -> MoneyUtils.addMoney(acc, a.currentValue.coerceAtLeast(0.0)) }
        val goalsAssets = goals.fold(0.0) { acc, g -> MoneyUtils.addMoney(acc, g.savedAmount.coerceAtLeast(0.0)) }
        val receivables = ious.filter { !it.isSettled && it.isLent }
            .fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.amount.coerceAtLeast(0.0)) }

        var vaultExtraAssets = 0.0
        vaultBanks.filter { it.linkedExpenseAccountId == null || it.linkedExpenseAccountId !in accountIds }
            .forEach { b ->
                val v = when {
                    b.approxBalance > 0.0 -> b.approxBalance
                    b.investmentAmount > 0.0 -> b.investmentAmount
                    else -> 0.0
                }
                vaultExtraAssets = MoneyUtils.addMoney(vaultExtraAssets, v)
            }
        vaultInvestments.forEach { inv ->
            vaultExtraAssets = MoneyUtils.addMoney(vaultExtraAssets, inv.approxValue.coerceAtLeast(0.0))
        }
        vaultAssets.forEach { a ->
            vaultExtraAssets = MoneyUtils.addMoney(vaultExtraAssets, a.approxValue.coerceAtLeast(0.0))
        }

        val totalAssets = MoneyUtils.addMoney(
            MoneyUtils.addMoney(liquidAssets, recordedAssetsTotal),
            MoneyUtils.addMoney(goalsAssets, MoneyUtils.addMoney(receivables, vaultExtraAssets))
        )

        val loanLiabilities = loans.fold(0.0) { acc, l -> MoneyUtils.addMoney(acc, l.outstanding.coerceAtLeast(0.0)) }
        val cardLiabilities = cards.fold(0.0) { acc, c -> MoneyUtils.addMoney(acc, c.outstanding.coerceAtLeast(0.0)) }
        val payables = ious.filter { !it.isSettled && !it.isLent }
            .fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.amount.coerceAtLeast(0.0)) }

        var vaultExtraLiabilities = 0.0
        vaultLiabilities.filter { vl ->
            !vl.isFromExpenseManager &&
                (vl.linkedExpenseLoanId == null || vl.linkedExpenseLoanId !in loanIds) &&
                (vl.linkedExpenseCardId == null || vl.linkedExpenseCardId !in cardIds)
        }.forEach { vl ->
            vaultExtraLiabilities = MoneyUtils.addMoney(vaultExtraLiabilities, vl.outstandingPrincipal.coerceAtLeast(0.0))
        }

        val totalLiabilities = MoneyUtils.addMoney(
            MoneyUtils.addMoney(loanLiabilities, cardLiabilities),
            MoneyUtils.addMoney(payables, vaultExtraLiabilities)
        )
        val netWorth = MoneyUtils.subMoney(totalAssets, totalLiabilities)

        return NetWorthBreakdown(
            liquidAssets = liquidAssets,
            goalsAssets = goalsAssets,
            receivables = receivables,
            vaultUnlinkedAssets = vaultExtraAssets,
            totalAssets = totalAssets,
            loanLiabilities = loanLiabilities,
            cardLiabilities = cardLiabilities,
            payables = payables,
            vaultUnlinkedLiabilities = vaultExtraLiabilities,
            totalLiabilities = totalLiabilities,
            netWorth = netWorth,
            recordedAssets = recordedAssetsTotal
        )
    }

    /** True when the user tracks active loans but hasn't added any physical/investment assets yet. */
    fun shouldPromptMissingAssets(
        assets: List<AssetEntity>,
        loans: List<LoanEntity>,
        vaultAssets: List<VaultAsset> = emptyList(),
        vaultInvestments: List<VaultInvestment> = emptyList()
    ): Boolean = assets.isEmpty() &&
        vaultAssets.isEmpty() &&
        vaultInvestments.isEmpty() &&
        loans.any { it.outstanding > 0.01 }

    /**
     * Builds a truthful Net Worth trend over up to 6 months ending at (viewYear, viewMonth).
     * Never invents flat history prior to the user's earliest recorded snapshot or transaction.
     */
    fun buildNetWorthTrend(
        currentNetWorth: Double,
        snapshots: List<NetWorthSnapshotEntity>,
        transactions: List<TransactionEntity>,
        viewYear: Int,
        viewMonth: Int
    ): NetWorthTrendResult {
        val viewYmKey = MoneyUtils.yearMonthKey(viewYear, viewMonth)
        val snapshotByYm = snapshots
            .filter { it.date.trim().length >= 7 }
            .sortedBy { it.date }
            .associate { it.date.trim().take(7) to it.netWorth }

        val validTxMonths = transactions
            .map { it.date.trim().take(7) }
            .filter { it.length == 7 && it[4] == '-' }
        val allHistoryMonths = (snapshotByYm.keys + validTxMonths).filter { it <= viewYmKey }
        val earliestYm = allHistoryMonths.minOrNull() ?: viewYmKey

        val earliestParts = earliestYm.split("-")
        val eYear = earliestParts.getOrNull(0)?.toIntOrNull() ?: viewYear
        val eMonth = (earliestParts.getOrNull(1)?.toIntOrNull() ?: (viewMonth + 1)) - 1
        val historyStartLabel = "History starts ${MoneyUtils.monthShortLabel(eYear, eMonth.coerceIn(0, 11))}"

        // Collect candidate months from oldest to newest within [max(view-5, earliestYm) .. viewYm]
        val windowMonths = (5 downTo 0).map { offset ->
            val c = Calendar.getInstance().apply {
                set(Calendar.YEAR, viewYear)
                set(Calendar.MONTH, viewMonth)
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, -offset)
            }
            val y = c.get(Calendar.YEAR)
            val m = c.get(Calendar.MONTH)
            Triple(y, m, MoneyUtils.yearMonthKey(y, m))
        }.filter { (_, _, ym) -> ym >= earliestYm }

        if (windowMonths.isEmpty()) {
            return NetWorthTrendResult(
                points = listOf(MoneyUtils.monthShortLabel(viewYear, viewMonth) to MoneyUtils.round2(currentNetWorth)),
                historyStartLabel = historyStartLabel,
                hasEnoughHistory = false,
                usesSavedSnapshots = snapshotByYm.isNotEmpty()
            )
        }

        // Compute monthly net worth from newest backward, anchoring on saved snapshots whenever present
        val uniqueTxs = transactions.distinctBy { it.id }
        val netByYm = mutableMapOf<String, Double>()
        var runningNw = MoneyUtils.round2(currentNetWorth)

        for (i in windowMonths.indices.reversed()) {
            val (_, _, ym) = windowMonths[i]
            val snapVal = snapshotByYm[ym]
            if (snapVal != null) {
                runningNw = MoneyUtils.round2(snapVal)
                netByYm[ym] = runningNw
            } else {
                netByYm[ym] = runningNw
            }
            if (i > 0) {
                val monthTxs = uniqueTxs.filter { it.date.trim().startsWith(ym) }
                var inc = 0.0
                var exp = 0.0
                for (tx in monthTxs) {
                    val kind = classifyTransaction(tx)
                    when (kind) {
                        TransactionKind.INCOME -> inc = MoneyUtils.addMoney(inc, tx.amount)
                        TransactionKind.CONSUMPTION_EXPENSE,
                        TransactionKind.INSURANCE_PREMIUM -> exp = MoneyUtils.addMoney(exp, tx.amount)
                        TransactionKind.LOAN_EMI_REPAYMENT -> {
                            // Only interest + charges reduce net worth; principal reduces both cash & loan equally
                            val (_, intr, chg) = splitLoanEmiPayment(tx)
                            exp = MoneyUtils.addMoney(exp, MoneyUtils.addMoney(intr, chg))
                        }
                        else -> Unit
                    }
                }
                val netDelta = MoneyUtils.subMoney(inc, exp)
                runningNw = MoneyUtils.subMoney(runningNw, netDelta)
            }
        }

        val points = windowMonths.map { (y, m, ym) ->
            MoneyUtils.monthShortLabel(y, m) to (netByYm[ym] ?: MoneyUtils.round2(currentNetWorth))
        }
        return NetWorthTrendResult(
            points = points,
            historyStartLabel = historyStartLabel,
            hasEnoughHistory = points.size >= 2,
            usesSavedSnapshots = snapshotByYm.isNotEmpty()
        )
    }

    /**
     * Generates factual, data-driven insights for a reporting period.
     * Never prints misleading "steady" copy when expenses exceed income or data is empty.
     */
    fun generatePeriodInsights(
        summary: PeriodFinancialSummary,
        periodTransactions: List<TransactionEntity>,
        previousTransactions: List<TransactionEntity>,
        monthlyBudget: Double,
        currency: String,
        hideBalances: Boolean = false
    ): List<FinancialInsightItem> {
        if (summary.totalCount == 0) return emptyList()
        fun amt(v: Double) = if (hideBalances) "$currency••••" else MoneyUtils.formatMoney(v, currency)

        val out = mutableListOf<FinancialInsightItem>()

        // 1. Overspending vs Income / Deficit check
        if (summary.totalIncome <= 0.005 && summary.totalRealExpenses > 0.005) {
            out.add(
                FinancialInsightItem(
                    message = "No income recorded this month against ${amt(summary.totalRealExpenses)} in real expenses.",
                    isWarning = true
                )
            )
        } else if (summary.totalIncome > 0.005 && summary.totalRealExpenses > summary.totalIncome + 0.005) {
            val ratio = summary.totalRealExpenses / summary.totalIncome
            val deficit = MoneyUtils.subMoney(summary.totalRealExpenses, summary.totalIncome)
            val ratioText = String.format(Locale.US, "%.1f×", ratio)
            out.add(
                FinancialInsightItem(
                    message = "Real expenses are $ratioText your income this month — shortfall of ${amt(deficit)}.",
                    isWarning = true
                )
            )
        } else if (summary.isCashDeficit && summary.totalIncome > 0.005) {
            val deficit = abs(summary.netCashFlow)
            out.add(
                FinancialInsightItem(
                    message = "Total cash outflow (${amt(summary.totalCashOutflow)}) exceeded income by ${amt(deficit)} (includes loan principal & investments).",
                    isWarning = true
                )
            )
        }

        // 2. Savings rate
        val rate = summary.savingsRatePercent
        if (rate != null) {
            val rounded = kotlin.math.round(rate).toInt()
            when {
                rate >= 20.0 -> out.add(
                    FinancialInsightItem(
                        message = "Savings rate is $rounded% (${amt(summary.savingsAmount)} saved after real expenses).",
                        isWarning = false
                    )
                )
                rate >= 0.0 -> out.add(
                    FinancialInsightItem(
                        message = "Savings rate is $rounded% (${amt(summary.savingsAmount)}) — below the 20% target.",
                        isWarning = true
                    )
                )
            }
        }

        // 3. Budget status
        if (monthlyBudget > 0.0 && summary.totalRealExpenses > monthlyBudget + 0.005) {
            val over = MoneyUtils.subMoney(summary.totalRealExpenses, monthlyBudget)
            out.add(
                FinancialInsightItem(
                    message = "Real expenses exceeded your monthly budget by ${amt(over)}.",
                    isWarning = true
                )
            )
        }

        // 4. Biggest spending category (true spending only, excluding EMIs & investments)
        val spendingTxs = periodTransactions.distinctBy { it.id }.filter { isSpendingCategoryTransaction(it) }
        val spendingTotal = spendingTxs.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
        if (spendingTotal > 0.005) {
            val byCat = spendingTxs.groupBy { it.category }
                .mapValues { (_, list) -> list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }
            val topEntry = byCat.maxByOrNull { it.value }
            if (topEntry != null) {
                val sharePct = kotlin.math.round((topEntry.value / spendingTotal) * 100.0).toInt()
                out.add(
                    FinancialInsightItem(
                        message = "${topEntry.key} is your largest spending category at $sharePct% (${amt(topEntry.value)}).",
                        isWarning = sharePct >= 65
                    )
                )
            }

            // 5. Unusual single expense outlier
            if (spendingTxs.size >= 3) {
                val avg = spendingTotal / spendingTxs.size
                val largest = spendingTxs.maxByOrNull { it.amount }
                if (largest != null && largest.amount >= avg * 2.0 && largest.amount >= spendingTotal * 0.35) {
                    val share = kotlin.math.round((largest.amount / spendingTotal) * 100.0).toInt()
                    val label = largest.note.ifBlank { largest.category }
                    out.add(
                        FinancialInsightItem(
                            message = "Unusual single expense: \"$label\" (${amt(largest.amount)}) made up $share% of monthly spending.",
                            isWarning = true
                        )
                    )
                }
            }

            // 6. Month-over-month category spike
            val prevSpendingByCat = previousTransactions.distinctBy { it.id }
                .filter { isSpendingCategoryTransaction(it) }
                .groupBy { it.category }
                .mapValues { (_, list) -> list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }

            var biggestSpikeCat: String? = null
            var biggestSpikePct = 0
            for ((cat, curAmt) in byCat) {
                val prevAmt = prevSpendingByCat[cat] ?: 0.0
                if (prevAmt > 0.005 && curAmt - prevAmt >= 500.0) {
                    val pct = kotlin.math.round(((curAmt - prevAmt) / prevAmt) * 100.0).toInt()
                    if (pct >= 25 && pct > biggestSpikePct) {
                        biggestSpikePct = pct
                        biggestSpikeCat = cat
                    }
                }
            }
            if (biggestSpikeCat != null) {
                out.add(
                    FinancialInsightItem(
                        message = "$biggestSpikeCat spending jumped +$biggestSpikePct% compared to last month.",
                        isWarning = true
                    )
                )
            }
        }

        // 7. Loan EMI & Investment summary context
        if (summary.totalLoanRepayments > 0.005) {
            val estSuffix = if (summary.hasEstimatedLoanSplits) {
                " (${summary.estimatedLoanSplitCount} legacy EMI split(s) estimated — historical interest not stored)"
            } else ""
            out.add(
                FinancialInsightItem(
                    message = "Loan repayments totalled ${amt(summary.totalLoanRepayments)} (${amt(summary.loanPrincipalPaid)} principal + ${amt(summary.loanInterestPaid)} interest)$estSuffix.",
                    isWarning = summary.totalIncome > 0.005 && summary.totalLoanRepayments > summary.totalIncome * 0.5
                )
            )
        }
        if (summary.investmentContributions > 0.005) {
            out.add(
                FinancialInsightItem(
                    message = "${amt(summary.investmentContributions)} moved to Savings & Investments (tracked separately from expenses).",
                    isWarning = false
                )
            )
        }

        return out.take(5)
    }

    /**
     * Reconstructs opening and closing balances for every account over [startYmd, endYmd]
     * backwards from each account's live current balance so:
     *   ClosingBalance = OpeningBalance + TotalCredits - TotalDebits
     */
    fun summarizeByAccount(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        transfers: List<TransferEntity>,
        startYmd: String,
        endYmd: String
    ): List<AccountPeriodSummary> {
        val uniqueTxs = transactions.distinctBy { it.id }
        val uniqueTransfers = transfers.distinctBy { it.id }

        return accounts.map { acc ->
            val key = "a:${acc.id}"
            var afterEndNetDelta = 0.0
            var periodCredits = 0.0
            var periodDebits = 0.0
            var txCount = 0

            for (tx in uniqueTxs) {
                if (tx.paymentMode != key) continue
                if (tx.tags.split(Regex("""\s*,\s*""")).any { it.trim().equals("no-bal", ignoreCase = true) }) continue
                val d = tx.date.trim().take(10)
                val delta = if (tx.isIncome) tx.amount else -tx.amount
                when {
                    d > endYmd -> afterEndNetDelta = MoneyUtils.addMoney(afterEndNetDelta, delta)
                    d >= startYmd && d <= endYmd -> {
                        if (tx.isIncome) periodCredits = MoneyUtils.addMoney(periodCredits, tx.amount)
                        else periodDebits = MoneyUtils.addMoney(periodDebits, tx.amount)
                        txCount++
                    }
                }
            }

            for (tr in uniqueTransfers) {
                val d = tr.date.trim().take(10)
                if (tr.fromAccount == key) {
                    when {
                        d > endYmd -> afterEndNetDelta = MoneyUtils.subMoney(afterEndNetDelta, tr.amount)
                        d >= startYmd && d <= endYmd -> {
                            periodDebits = MoneyUtils.addMoney(periodDebits, tr.amount)
                            txCount++
                        }
                    }
                }
                if (tr.toAccount == key) {
                    when {
                        d > endYmd -> afterEndNetDelta = MoneyUtils.addMoney(afterEndNetDelta, tr.amount)
                        d >= startYmd && d <= endYmd -> {
                            periodCredits = MoneyUtils.addMoney(periodCredits, tr.amount)
                            txCount++
                        }
                    }
                }
            }

            val closing = MoneyUtils.subMoney(acc.balance, afterEndNetDelta)
            val periodNet = MoneyUtils.subMoney(periodCredits, periodDebits)
            val opening = MoneyUtils.subMoney(closing, periodNet)

            AccountPeriodSummary(
                account = acc,
                openingBalance = opening,
                totalCredits = periodCredits,
                totalDebits = periodDebits,
                closingBalance = closing,
                txCount = txCount
            )
        }
    }

    /**
     * Checks whether a loan EMI for the exact same loan, date, and amount has already been posted.
     * Used as a strict guard to prevent accidental double-posting of EMIs.
     */
    fun hasDuplicateLoanEmi(
        existing: List<TransactionEntity>,
        loan: LoanEntity,
        dateYmd: String,
        amount: Double
    ): Boolean {
        val targetDate = dateYmd.trim().take(10)
        val loanTag = "loan:${loan.id}"
        return existing.any { tx ->
            !tx.isIncome &&
                tx.date.trim().take(10) == targetDate &&
                abs(tx.amount - amount) < 0.01 &&
                (
                    tx.tags.split(",").any { it.trim().equals(loanTag, ignoreCase = true) } ||
                        (classifyTransaction(tx) == TransactionKind.LOAN_EMI_REPAYMENT &&
                            loan.name.isNotBlank() &&
                            tx.note.contains(loan.name, ignoreCase = true))
                    )
        }
    }

    /**
     * Finds suspected duplicate EMI entries matching the same loan (by tag or name),
     * same date, and same amount (within 0.01), regardless of payment mode differences.
     */
    fun findDuplicateEmiGroups(
        transactions: List<TransactionEntity>,
        loans: List<LoanEntity> = emptyList()
    ): List<DuplicateTransactionGroup> {
        val emiTxs = transactions
            .distinctBy { it.id }
            .filter { tx ->
                !tx.isIncome && (
                    classifyTransaction(tx) == TransactionKind.LOAN_EMI_REPAYMENT ||
                        loans.any { l ->
                            l.name.isNotBlank() &&
                                tx.note.contains(l.name, ignoreCase = true) &&
                                l.emi > 0.0 &&
                                abs(tx.amount - l.emi) < 0.01
                        }
                    )
            }

        return emiTxs.groupBy { tx ->
            val d = tx.date.trim().take(10)
            val amtCents = kotlin.math.round(tx.amount * 100.0).toLong()
            val tagId = extractLoanIdFromTags(tx.tags)
            val matchedLoan = loans.firstOrNull { l -> tagId != null && l.id == tagId }
                ?: loans.firstOrNull { l -> l.name.isNotBlank() && tx.note.contains(l.name, ignoreCase = true) }
            val loanKey = when {
                matchedLoan != null -> "loan:${matchedLoan.id}"
                tagId != null -> "loan:$tagId"
                else -> tx.note.trim().lowercase(Locale.US)
                    .replace("emi", "")
                    .replace("–", "")
                    .replace("-", "")
                    .trim()
                    .ifBlank { "emi" }
            }
            "emi|$d|$amtCents|$loanKey"
        }
            .filter { it.value.size >= 2 }
            .map { (k, list) ->
                val sorted = list.sortedBy { it.id }
                DuplicateTransactionGroup(
                    key = k,
                    date = sorted.first().date.trim().take(10),
                    amount = sorted.first().amount,
                    transactions = sorted
                )
            }
            .sortedByDescending { it.date }
    }

    /**
     * Detects potential duplicate entries: same date, same amount (within 0.01),
     * same direction (income vs expense), and same payment mode / category,
     * merged with loan-specific EMI duplicate groups (even if payment modes differed).
     */
    fun findPotentialDuplicates(
        transactions: List<TransactionEntity>,
        loans: List<LoanEntity> = emptyList()
    ): List<DuplicateTransactionGroup> {
        val uniqueTxs = transactions.distinctBy { it.id }
        val emiGroups = findDuplicateEmiGroups(uniqueTxs, loans)
        val emiTxIds = emiGroups.flatMap { g -> g.transactions.map { it.id } }.toSet()

        val generalGroups = uniqueTxs
            .filter { it.id !in emiTxIds }
            .groupBy { tx ->
                val d = tx.date.trim().take(10)
                val amtCents = kotlin.math.round(tx.amount * 100.0).toLong()
                val pm = tx.paymentMode.trim().lowercase(Locale.US)
                val cat = tx.category.trim().lowercase(Locale.US)
                "$d|$amtCents|${tx.isIncome}|$pm|$cat"
            }
            .filter { it.value.size >= 2 }
            .map { (k, list) ->
                val sorted = list.sortedBy { it.id }
                DuplicateTransactionGroup(
                    key = k,
                    date = sorted.first().date.trim().take(10),
                    amount = sorted.first().amount,
                    transactions = sorted
                )
            }

        return (emiGroups + generalGroups).sortedByDescending { it.date }
    }

    fun findMatchesForCandidate(
        existing: List<TransactionEntity>,
        dateYmd: String,
        amount: Double,
        isIncome: Boolean,
        paymentMode: String,
        excludeId: Long? = null
    ): List<TransactionEntity> {
        val targetDate = dateYmd.trim().take(10)
        return existing.filter { tx ->
            tx.id != excludeId &&
                tx.isIncome == isIncome &&
                tx.date.trim().take(10) == targetDate &&
                abs(tx.amount - amount) < 0.01 &&
                (paymentMode.isBlank() || tx.paymentMode.isBlank() || tx.paymentMode == paymentMode)
        }
    }

    fun scanDataQuality(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        loans: List<LoanEntity> = emptyList()
    ): DataQualityReport {
        val uniqueTxs = transactions.distinctBy { it.id }
        val dups = findPotentialDuplicates(uniqueTxs, loans)
        val misInv = uniqueTxs.filter { looksLikeMisclassifiedInvestment(it) }
        val invalid = uniqueTxs.filter {
            it.amount <= 0.0 || it.amount.isNaN() || it.amount.isInfinite() || !MoneyUtils.isValidYmd(it.date.trim().take(10))
        }
        val staleCutoff = System.currentTimeMillis() - 30L * 86_400_000L
        val unreconciled = accounts.filter { it.lastReconciledAt == 0L || it.lastReconciledAt < staleCutoff }

        return DataQualityReport(
            duplicateGroups = dups,
            misclassifiedInvestments = misInv,
            invalidAmountOrDate = invalid,
            unreconciledAccounts = unreconciled
        )
    }

    fun computeFinancialCalendarEvents(
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        recurring: List<RecurringEntity>,
        insurances: List<InsuranceEntity>,
        transactions: List<TransactionEntity>,
        year: Int,
        month: Int
    ): List<FinancialCalendarEvent> {
        val cal = Calendar.getInstance().apply { set(year, month, 1) }
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val ymKey = MoneyUtils.yearMonthKey(year, month)
        val monthTxs = transactions.filter { it.date.startsWith(ymKey) }
        val events = mutableListOf<FinancialCalendarEvent>()

        loans.filter { it.outstanding > 0.0 && it.emi > 0.0 }.forEach { loan ->
            val day = loan.dueDay.coerceIn(1, maxDay)
            val paid = monthTxs.any {
                it.tags.contains("loan:${loan.id}") || it.note.contains(loan.name, ignoreCase = true)
            }
            events.add(
                FinancialCalendarEvent(
                    id = "loan_${loan.id}",
                    title = "${loan.name} EMI",
                    type = "Loan EMI",
                    dateYmd = MoneyUtils.formatYmd(year, month, day),
                    dayOfMonth = day,
                    amount = loan.emi,
                    isPaid = paid
                )
            )
        }

        cards.filter { it.outstanding > 0.0 }.forEach { card ->
            val day = card.dueDay.coerceIn(1, maxDay)
            val paid = monthTxs.any {
                it.tags.contains("card:${card.id}") && MoneyUtils.isCardBillPayment(it)
            }
            events.add(
                FinancialCalendarEvent(
                    id = "card_${card.id}",
                    title = "${card.name} Bill Due",
                    type = "Credit Card",
                    dateYmd = MoneyUtils.formatYmd(year, month, day),
                    dayOfMonth = day,
                    amount = if (card.statementBalance > 0.0) card.statementBalance else card.outstanding,
                    isPaid = paid
                )
            )
        }

        recurring.forEach { rec ->
            val day = rec.dayOfMonth.coerceIn(1, maxDay)
            val ymIndex = year * 12 + month
            val paid = rec.lastPostedYearMonth == ymIndex || monthTxs.any {
                it.note.equals(rec.name, ignoreCase = true) && abs(it.amount - rec.amount) < 1.0
            }
            events.add(
                FinancialCalendarEvent(
                    id = "rec_${rec.id}",
                    title = rec.name,
                    type = "Recurring Bill",
                    dateYmd = MoneyUtils.formatYmd(year, month, day),
                    dayOfMonth = day,
                    amount = rec.amount,
                    isPaid = paid
                )
            )
        }

        insurances.forEach { ins ->
            val due = ins.nextDueDate.trim().take(10)
            if (due.startsWith(ymKey) && due.length == 10) {
                val day = due.substring(8, 10).toIntOrNull()?.coerceIn(1, maxDay) ?: 1
                val paid = monthTxs.any { it.tags.contains("ins:${ins.id}") }
                events.add(
                    FinancialCalendarEvent(
                        id = "ins_${ins.id}",
                        title = "${ins.name} Renewal",
                        type = "Insurance",
                        dateYmd = due,
                        dayOfMonth = day,
                        amount = ins.premiumAmount,
                        isPaid = paid
                    )
                )
            }
        }

        return events.sortedWith(compareBy<FinancialCalendarEvent> { it.dayOfMonth }.thenBy { it.title })
    }

    fun computeEmergencyFundStatus(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        targetMonths: Int = 6
    ): EmergencyFundStatus {
        val liquid = MoneyUtils.round2(accounts.sumOf { max(0.0, it.balance) })
        // Compute average monthly essential outflow (consumption + EMIs + insurance) over months with data (up to last 6)
        val monthlyTotals = transactions
            .distinctBy { it.id }
            .filter {
                val kind = classifyTransaction(it)
                kind == TransactionKind.CONSUMPTION_EXPENSE ||
                    kind == TransactionKind.LOAN_EMI_REPAYMENT ||
                    kind == TransactionKind.INSURANCE_PREMIUM
            }
            .groupBy { it.date.trim().take(7) }
            .filter { it.key.length == 7 }
            .entries
            .sortedByDescending { it.key }
            .take(6)
            .map { it.value.sumOf { tx -> tx.amount } }

        val avgMonthly = if (monthlyTotals.isNotEmpty()) {
            MoneyUtils.round2(monthlyTotals.average())
        } else 0.0

        val safeTargetMonths = targetMonths.coerceIn(1, 24)
        val targetAmount = MoneyUtils.round2(avgMonthly * safeTargetMonths)
        val monthsCovered = if (avgMonthly > 0.01) MoneyUtils.round2(liquid / avgMonthly) else 0.0
        val shortfall = max(0.0, MoneyUtils.subMoney(targetAmount, liquid))

        return EmergencyFundStatus(
            liquidCash = liquid,
            averageMonthlyEssentialBurn = avgMonthly,
            targetMonths = safeTargetMonths,
            targetAmount = targetAmount,
            monthsCovered = monthsCovered,
            shortfall = shortfall
        )
    }

    private data class SimDebt(
        val name: String,
        var balance: Double,
        val annualRate: Double,
        val minPayment: Double
    )

    fun computeDebtFreePlan(
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        extraMonthlyPayment: Double = 0.0
    ): DebtFreePlan {
        val baseDebts = buildList {
            loans.filter { it.outstanding > 0.01 }.forEach { l ->
                val minPay = if (l.emi > 0.0) l.emi else max(500.0, l.outstanding * 0.02)
                add(SimDebt(l.name, l.outstanding, l.interestRate.coerceAtLeast(0.0), minPay))
            }
            cards.filter { it.outstanding > 0.01 }.forEach { c ->
                val minPay = if (c.minDue > 0.0) c.minDue else max(500.0, c.outstanding * 0.05)
                // Standard credit card APR fallback 36% if not tracked separately
                add(SimDebt(c.name, c.outstanding, 36.0, minPay))
            }
        }
        val totalDebt = MoneyUtils.round2(baseDebts.sumOf { it.balance })
        if (baseDebts.isEmpty()) {
            return DebtFreePlan(0.0, 0, 0.0, emptyList(), 0, 0.0, emptyList())
        }

        fun simulate(comparator: Comparator<SimDebt>): Triple<Int, Double, List<String>> {
            val items = baseDebts.map { it.copy() }.sortedWith(comparator)
            val order = items.map { it.name }
            val extra = max(0.0, extraMonthlyPayment)
            var months = 0
            var totalInterest = 0.0
            val maxMonths = 600 // 50-year cap

            while (months < maxMonths && items.any { it.balance > 0.01 }) {
                months++
                // 1. Accrue monthly interest
                for (d in items) {
                    if (d.balance <= 0.01) continue
                    val interest = MoneyUtils.round2(d.balance * d.annualRate / 1200.0)
                    totalInterest = MoneyUtils.addMoney(totalInterest, interest)
                    d.balance = MoneyUtils.addMoney(d.balance, interest)
                }

                // 2. Pay minimum on every active debt + free up paid-off minimums (snowball/avalanche rollover)
                var extraPool = extra
                for (d in items) {
                    if (d.balance <= 0.01) {
                        extraPool = MoneyUtils.addMoney(extraPool, d.minPayment)
                        continue
                    }
                    val pay = min(d.balance, d.minPayment)
                    d.balance = max(0.0, MoneyUtils.subMoney(d.balance, pay))
                    if (pay < d.minPayment) {
                        extraPool = MoneyUtils.addMoney(extraPool, d.minPayment - pay)
                    }
                }

                // 3. Apply extra pool to priority debts in chosen order
                for (d in items) {
                    if (extraPool <= 0.01) break
                    if (d.balance <= 0.01) continue
                    val pay = min(d.balance, extraPool)
                    d.balance = max(0.0, MoneyUtils.subMoney(d.balance, pay))
                    extraPool = max(0.0, MoneyUtils.subMoney(extraPool, pay))
                }
            }
            return Triple(months, MoneyUtils.round2(totalInterest), order)
        }

        val (avMonths, avInt, avOrder) = simulate(
            compareByDescending<SimDebt> { it.annualRate }.thenBy { it.balance }
        )
        val (snMonths, snInt, snOrder) = simulate(
            compareBy<SimDebt> { it.balance }.thenByDescending { it.annualRate }
        )

        return DebtFreePlan(
            totalDebt = totalDebt,
            avalancheMonths = avMonths,
            avalancheTotalInterest = avInt,
            avalancheOrder = avOrder,
            snowballMonths = snMonths,
            snowballTotalInterest = snInt,
            snowballOrder = snOrder
        )
    }

    fun computeMerchantAnalysis(transactions: List<TransactionEntity>): List<MerchantSummaryRow> {
        return transactions
            .distinctBy { it.id }
            .filter {
                val kind = classifyTransaction(it)
                kind == TransactionKind.CONSUMPTION_EXPENSE ||
                    kind == TransactionKind.INSURANCE_PREMIUM ||
                    kind == TransactionKind.LOAN_EMI_REPAYMENT
            }
            .groupBy { tx ->
                tx.note.trim().ifBlank { tx.category.trim().ifBlank { "Other" } }
            }
            .map { (merchant, list) ->
                val total = MoneyUtils.round2(list.sumOf { it.amount })
                val topCat = list.groupingBy { it.category }.eachCount().maxByOrNull { it.value }?.key ?: "Other"
                MerchantSummaryRow(
                    merchant = merchant,
                    totalSpent = total,
                    txCount = list.size,
                    averageAmount = MoneyUtils.round2(total / list.size),
                    topCategory = topCat
                )
            }
            .sortedByDescending { it.totalSpent }
    }

    fun computeYearlyComparison(
        transactions: List<TransactionEntity>,
        year: Int
    ): List<MonthComparisonRow> {
        val uniqueTxs = transactions.distinctBy { it.id }
        return (0..11).map { m ->
            val ymKey = MoneyUtils.yearMonthKey(year, m)
            val mTxs = uniqueTxs.filter { it.date.startsWith(ymKey) }
            var inc = 0.0
            var cons = 0.0
            var loans = 0.0
            var inv = 0.0
            var ins = 0.0
            var bankOut = 0.0
            var consRefunds = 0.0
            var bankOffsets = 0.0

            for (tx in mTxs) {
                val onCard = isCreditCardMode(tx.paymentMode)
                when (classifyTransaction(tx)) {
                    TransactionKind.INCOME -> inc = MoneyUtils.addMoney(inc, tx.amount)
                    TransactionKind.CONSUMPTION_EXPENSE -> {
                        cons = MoneyUtils.addMoney(cons, tx.amount)
                        if (!onCard) bankOut = MoneyUtils.addMoney(bankOut, tx.amount)
                    }
                    TransactionKind.LOAN_EMI_REPAYMENT -> {
                        loans = MoneyUtils.addMoney(loans, tx.amount)
                        if (!onCard) bankOut = MoneyUtils.addMoney(bankOut, tx.amount)
                    }
                    TransactionKind.INVESTMENT_CONTRIBUTION -> {
                        inv = MoneyUtils.addMoney(inv, tx.amount)
                        if (!onCard) bankOut = MoneyUtils.addMoney(bankOut, tx.amount)
                    }
                    TransactionKind.INSURANCE_PREMIUM -> {
                        ins = MoneyUtils.addMoney(ins, tx.amount)
                        if (!onCard) bankOut = MoneyUtils.addMoney(bankOut, tx.amount)
                    }
                    TransactionKind.CREDIT_CARD_PAYMENT -> {
                        if (!onCard) bankOut = MoneyUtils.addMoney(bankOut, tx.amount)
                    }
                    TransactionKind.REFUND -> {
                        consRefunds = MoneyUtils.addMoney(consRefunds, tx.amount)
                        if (!onCard) bankOffsets = MoneyUtils.addMoney(bankOffsets, tx.amount)
                    }
                    TransactionKind.REIMBURSEMENT -> {
                        if (!tx.isIncome && !onCard) bankOut = MoneyUtils.addMoney(bankOut, tx.amount)
                        else if (tx.isIncome && !onCard) bankOffsets = MoneyUtils.addMoney(bankOffsets, tx.amount)
                    }
                    TransactionKind.INTERNAL_TRANSFER -> Unit
                }
            }
            cons = max(0.0, MoneyUtils.subMoney(cons, consRefunds))
            bankOut = max(0.0, MoneyUtils.subMoney(bankOut, bankOffsets))
            val totalOut = MoneyUtils.round2(bankOut)
            MonthComparisonRow(
                year = year,
                month = m,
                monthLabel = MoneyUtils.monthShortLabel(year, m),
                income = inc,
                consumption = cons,
                loanRepayments = loans,
                investments = inv,
                insurance = ins,
                totalOutflow = totalOut,
                netCashFlow = MoneyUtils.subMoney(inc, totalOut)
            )
        }
    }

    /**
     * Returns true when a category breakdown is clearer as horizontal bars than a donut chart:
     * 2 or fewer categories, OR any single category accounts for more than 90% of the total.
     */
    fun shouldUseBarFallback(sharePcts: List<Double>): Boolean {
        if (sharePcts.isEmpty()) return false
        return sharePcts.size <= 2 || (sharePcts.maxOrNull() ?: 0.0) > 90.0
    }

    /**
     * Returns the top [limit] largest outflow transactions (excluding income and neutral internal transfers),
     * sorted by amount descending then date descending.
     */
    fun topLargestTransactions(
        periodTxs: List<TransactionEntity>,
        limit: Int = 5
    ): List<TransactionEntity> {
        if (limit <= 0) return emptyList()
        return periodTxs
            .asSequence()
            .filter { !it.isIncome && classifyTransaction(it) != TransactionKind.INTERNAL_TRANSFER }
            .sortedWith(compareByDescending<TransactionEntity> { it.amount }.thenByDescending { it.date }.thenByDescending { it.id })
            .take(limit)
            .toList()
    }

    /**
     * Phase 9 (#5): Subscription & Recurring Payment Analyser.
     * Aggregates active manual recurring bills/subscriptions, active loan EMIs, credit card dues,
     * and annual/periodic insurance premiums into exact monthly and annualized commitments.
     */
    fun computeSubscriptionRecurringAnalysis(
        recurring: List<RecurringEntity>,
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        insurances: List<InsuranceEntity>,
        transactions: List<TransactionEntity>,
        year: Int,
        month: Int
    ): SubscriptionRecurringAnalysis {
        val ymKey = MoneyUtils.yearMonthKey(year, month)
        val ymIndex = year * 12 + month
        val monthTxs = transactions.distinctBy { it.id }.filter { it.date.startsWith(ymKey) }
        val rows = mutableListOf<RecurringCommitmentAnalysisRow>()

        recurring.forEach { rec ->
            val paid = rec.lastPostedYearMonth == ymIndex || monthTxs.any {
                it.note.equals(rec.name, ignoreCase = true) && abs(it.amount - rec.amount) < 1.0
            }
            val monthly = MoneyUtils.round2(max(0.0, rec.amount))
            rows.add(
                RecurringCommitmentAnalysisRow(
                    id = "rec_${rec.id}",
                    title = rec.name,
                    group = "Bills & Subscriptions",
                    category = rec.category.ifBlank { "Bills" },
                    monthlyCost = monthly,
                    annualCost = MoneyUtils.round2(monthly * 12.0),
                    dueDay = rec.dayOfMonth.coerceIn(1, 31),
                    isPaidThisMonth = paid
                )
            )
        }

        loans.filter { it.outstanding > 0.01 && it.emi > 0.0 }.forEach { loan ->
            val paid = monthTxs.any {
                it.tags.contains("loan:${loan.id}") || it.note.contains(loan.name, ignoreCase = true)
            }
            val monthly = MoneyUtils.round2(loan.emi)
            rows.add(
                RecurringCommitmentAnalysisRow(
                    id = "loan_${loan.id}",
                    title = "${loan.name} EMI",
                    group = "Loan EMIs",
                    category = "Loan EMI",
                    monthlyCost = monthly,
                    annualCost = MoneyUtils.round2(monthly * 12.0),
                    dueDay = loan.dueDay.coerceIn(1, 31),
                    isPaidThisMonth = paid
                )
            )
        }

        cards.filter { it.outstanding > 0.01 }.forEach { card ->
            val paid = monthTxs.any {
                it.tags.contains("card:${card.id}") && MoneyUtils.isCardBillPayment(it)
            }
            val monthly = MoneyUtils.round2(if (card.statementBalance > 0.0) card.statementBalance else card.outstanding)
            rows.add(
                RecurringCommitmentAnalysisRow(
                    id = "card_${card.id}",
                    title = "${card.name} Statement",
                    group = "Credit Cards",
                    category = "Credit Card",
                    monthlyCost = monthly,
                    annualCost = monthly, // statement balance is current-cycle obligation, not 12x fixed fee
                    dueDay = card.dueDay.coerceIn(1, 31),
                    isPaidThisMonth = paid
                )
            )
        }

        insurances.forEach { ins ->
            val annual = MoneyUtils.round2(InsuranceUtils.annualizedPremium(ins.premiumAmount, ins.frequency))
            val monthlyEq = MoneyUtils.round2(annual / 12.0)
            val paid = monthTxs.any { it.tags.contains("ins:${ins.id}") }
            val dueDay = ins.nextDueDate.trim().take(10).takeIf { it.length == 10 }
                ?.substring(8, 10)?.toIntOrNull()?.coerceIn(1, 31) ?: 1
            rows.add(
                RecurringCommitmentAnalysisRow(
                    id = "ins_${ins.id}",
                    title = ins.name,
                    group = "Insurance",
                    category = ins.type.ifBlank { "Insurance" },
                    monthlyCost = monthlyEq,
                    annualCost = annual,
                    dueDay = dueDay,
                    isPaidThisMonth = paid
                )
            )
        }

        val sorted = rows.sortedWith(compareByDescending<RecurringCommitmentAnalysisRow> { it.monthlyCost }.thenBy { it.title })
        val recBills = sorted.filter { it.group == "Bills & Subscriptions" }.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.monthlyCost) }
        val loanEmis = sorted.filter { it.group == "Loan EMIs" }.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.monthlyCost) }
        val cardDues = sorted.filter { it.group == "Credit Cards" }.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.monthlyCost) }
        val insEq = sorted.filter { it.group == "Insurance" }.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.monthlyCost) }
        val totalMonthly = sorted.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.monthlyCost) }
        val totalAnnual = sorted.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, r.annualCost) }

        return SubscriptionRecurringAnalysis(
            items = sorted,
            totalMonthlyCommitment = totalMonthly,
            totalAnnualizedCommitment = totalAnnual,
            recurringBillsMonthly = recBills,
            loanEmisMonthly = loanEmis,
            cardDuesMonthly = cardDues,
            insuranceMonthlyEq = insEq,
            paidCount = sorted.count { it.isPaidThisMonth },
            pendingCount = sorted.count { !it.isPaidThisMonth }
        )
    }

    /**
     * Phase 9 (#6): Cash-Flow Forecasting (explicitly labeled as Estimate).
     * Never invents synthetic income or spend: averages only recorded ledger months (up to last 6)
     * plus actual scheduled EMIs, recurring bills, and upcoming insurance renewals.
     */
    fun computeCashFlowForecast(
        accounts: List<AccountEntity>,
        recurring: List<RecurringEntity>,
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        insurances: List<InsuranceEntity>,
        transactions: List<TransactionEntity>,
        baseYear: Int,
        baseMonth: Int,
        horizonMonths: Int = 3
    ): CashFlowForecastReport {
        val startBalance = MoneyUtils.round2(accounts.sumOf { it.balance })
        val uniqueTxs = transactions.distinctBy { it.id }

        // Group real transactions by YYYY-MM (up to last 6 active months)
        val byMonth = uniqueTxs
            .filter { it.date.trim().length >= 7 && MoneyUtils.isValidYmd(it.date.trim().take(10)) }
            .groupBy { it.date.trim().take(7) }
            .entries
            .sortedByDescending { it.key }
            .take(6)

        val avgIncome = if (byMonth.isNotEmpty()) {
            MoneyUtils.round2(
                byMonth.map { (_, list) ->
                    list.filter { classifyTransaction(it) == TransactionKind.INCOME }.sumOf { it.amount }
                }.average()
            )
        } else 0.0

        val recurringNames = recurring.map { it.name.trim().lowercase(Locale.US) }.toSet()
        val avgVariableSpend = if (byMonth.isNotEmpty()) {
            MoneyUtils.round2(
                byMonth.map { (_, list) ->
                    list.filter { tx ->
                        isSpendingCategoryTransaction(tx) &&
                            tx.note.trim().lowercase(Locale.US) !in recurringNames
                    }.sumOf { it.amount }
                }.average()
            )
        } else 0.0

        val baseMonthlyEmi = loans.filter { it.outstanding > 0.01 && it.emi > 0.0 }
            .fold(0.0) { acc, l -> MoneyUtils.addMoney(acc, l.emi) }
        val baseMonthlyRecurring = recurring.fold(0.0) { acc, r -> MoneyUtils.addMoney(acc, max(0.0, r.amount)) }
        val cardMinDueOnce = cards.filter { it.outstanding > 0.01 }
            .fold(0.0) { acc, c -> MoneyUtils.addMoney(acc, if (c.statementBalance > 0.0) c.statementBalance else c.outstanding) }

        val cal = Calendar.getInstance().apply { set(baseYear, baseMonth, 1) }
        var runningBalance = startBalance
        val projections = mutableListOf<CashFlowForecastMonth>()

        for (step in 1..horizonMonths.coerceIn(1, 6)) {
            cal.add(Calendar.MONTH, 1)
            val y = cal.get(Calendar.YEAR)
            val m = cal.get(Calendar.MONTH)
            val ymKey = MoneyUtils.yearMonthKey(y, m)
            val insInMonth = insurances.filter { ins ->
                ins.nextDueDate.trim().take(10).startsWith(ymKey)
            }.fold(0.0) { acc, ins -> MoneyUtils.addMoney(acc, max(0.0, ins.premiumAmount)) }

            val commitments = MoneyUtils.addMoney(
                MoneyUtils.addMoney(baseMonthlyEmi, baseMonthlyRecurring),
                MoneyUtils.addMoney(insInMonth, if (step == 1) cardMinDueOnce else 0.0)
            )
            val totalEstOut = MoneyUtils.addMoney(commitments, avgVariableSpend)
            val estNet = MoneyUtils.subMoney(avgIncome, totalEstOut)
            runningBalance = MoneyUtils.addMoney(runningBalance, estNet)
            projections.add(
                CashFlowForecastMonth(
                    year = y,
                    month = m,
                    monthLabel = MoneyUtils.monthShortLabel(y, m),
                    estimatedIncome = avgIncome,
                    scheduledCommitments = commitments,
                    estimatedOtherSpend = avgVariableSpend,
                    estimatedNetCashFlow = estNet,
                    projectedClosingLiquidBalance = runningBalance,
                    isEstimate = true
                )
            )
        }

        val basis = when {
            byMonth.isNotEmpty() ->
                "Estimated from ${byMonth.size} recorded ledger month(s) + active EMIs, recurring bills & renewals"
            else ->
                "Estimated from scheduled EMIs, recurring bills & renewals only (no ledger history yet)"
        }

        return CashFlowForecastReport(
            startingLiquidBalance = startBalance,
            historicalMonthsUsed = byMonth.size,
            averageMonthlyIncome = avgIncome,
            averageMonthlyVariableSpend = avgVariableSpend,
            months = projections,
            basisSummary = basis
        )
    }

    /**
     * Phase 9 (#8): Financial Health Dashboard derived strictly from existing ledger,
     * accounts, loans, cards, insurances, and data-quality status.
     */
    fun computeFinancialHealthDashboard(
        summary: PeriodFinancialSummary,
        accounts: List<AccountEntity>,
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        insurances: List<InsuranceEntity>,
        transactions: List<TransactionEntity>,
        dataQuality: DataQualityReport,
        recurring: List<RecurringEntity> = emptyList(),
        skippedRecurringKeys: Set<String> = emptySet(),
        year: Int = Calendar.getInstance().get(Calendar.YEAR),
        monthZeroBased: Int = Calendar.getInstance().get(Calendar.MONTH),
        todayYmd: String = MoneyUtils.todayYmd(),
        currency: String = "₹"
    ): FinancialHealthDashboard {
        val uniqueTxs = transactions.distinctBy { it.id }
        val hasEnoughData = uniqueTxs.isNotEmpty() || accounts.isNotEmpty() || loans.isNotEmpty() || cards.isNotEmpty()
        val emergency = computeEmergencyFundStatus(accounts, uniqueTxs, targetMonths = 6)

        val monthlyEmi = MoneyUtils.round2(loans.filter { it.outstanding > 0.01 }.sumOf { max(0.0, it.emi) })
        val emiToIncome = if (summary.totalIncome > 0.01) {
            MoneyUtils.round2((monthlyEmi / summary.totalIncome) * 100.0)
        } else null

        val totalLimit = cards.filter { it.creditLimit > 0.0 }.sumOf { it.creditLimit }
        val totalCardOut = cards.filter { it.creditLimit > 0.0 }.sumOf { max(0.0, it.outstanding) }
        val cardUtil = if (totalLimit > 0.01) {
            MoneyUtils.round2((totalCardOut / totalLimit) * 100.0)
        } else null

        // On-Time Payments calculation from current period calendar events + settled card bills
        val ymIndex = year * 12 + monthZeroBased
        val ymPrefix = MoneyUtils.yearMonthKey(year, monthZeroBased)
        val calEvents = computeFinancialCalendarEvents(
            loans = loans,
            cards = cards,
            recurring = recurring,
            insurances = insurances,
            transactions = uniqueTxs,
            year = year,
            month = monthZeroBased
        ).filterNot { ev ->
            ev.id.startsWith("rec_") && "${ev.id.removePrefix("rec_")}:$ymIndex" in skippedRecurringKeys
        }
        val settledCardIds = uniqueTxs
            .filter { it.date.startsWith(ymPrefix) && MoneyUtils.isCardBillPayment(it) }
            .mapNotNull { MoneyUtils.extractCardIdFromTags(it.tags) }
            .toSet()
        val extraPaidCards = settledCardIds.count { cid -> calEvents.none { it.id == "card_$cid" } }
        val dueEventsSoFar = calEvents.filter { it.dateYmd <= todayYmd || it.isPaid }
        val totalDueCommitments = dueEventsSoFar.size + extraPaidCards
        val paidOnTimeCount = dueEventsSoFar.count { it.isPaid } + extraPaidCards
        val overdueCount = dueEventsSoFar.count { !it.isPaid && it.dateYmd < todayYmd }
        val onTimePct = if (totalDueCommitments > 0) {
            MoneyUtils.round2((paidOnTimeCount.toDouble() / totalDueCommitments) * 100.0)
        } else null

        val observations = mutableListOf<String>()
        var score = 0

        if (!hasEnoughData) {
            observations.add("Add accounts or record transactions to compute your live financial health indicators.")
            val emptyMeasures = listOf(
                FinancialHealthMeasure(
                    key = "savings_rate",
                    title = "Savings Rate",
                    valueLabel = "No data yet",
                    statusLabel = "Needs data",
                    light = HealthTrafficLight.AMBER,
                    whatThisMeans = "Shows how much of your monthly income remains after real living expenses, loan interest, and insurance.",
                    whatToDo = "Log your income and expenses for this month to see your savings rate."
                ),
                FinancialHealthMeasure(
                    key = "dti",
                    title = "Debt-to-Income Ratio",
                    valueLabel = "No data yet",
                    statusLabel = "Needs data",
                    light = HealthTrafficLight.AMBER,
                    whatThisMeans = "Measures how much of your monthly income goes toward scheduled loan EMIs.",
                    whatToDo = "Add your active loans and income to check whether debt repayments fit comfortably."
                ),
                FinancialHealthMeasure(
                    key = "emergency_fund",
                    title = "Emergency Fund Months",
                    valueLabel = "0.0 months",
                    statusLabel = "Needs data",
                    light = HealthTrafficLight.AMBER,
                    whatThisMeans = "Estimates how many months of essential living expenses your liquid cash and bank balances can cover.",
                    whatToDo = "Add your bank and cash accounts so we can track your safety buffer."
                ),
                FinancialHealthMeasure(
                    key = "card_utilisation",
                    title = "Credit Card Utilisation",
                    valueLabel = "No cards",
                    statusLabel = "Neutral",
                    light = HealthTrafficLight.GREEN,
                    whatThisMeans = "Compares your current credit card balance against your total credit limit.",
                    whatToDo = "Add credit cards if you use them; keeping usage below 30% protects your credit score."
                ),
                FinancialHealthMeasure(
                    key = "on_time_payments",
                    title = "On-Time Payments",
                    valueLabel = "No dues yet",
                    statusLabel = "Neutral",
                    light = HealthTrafficLight.GREEN,
                    whatThisMeans = "Tracks whether recurring bills, EMIs, card dues, and insurance renewals due so far are paid on time.",
                    whatToDo = "Add recurring bills or EMIs to monitor on-time consistency."
                )
            )
            return FinancialHealthDashboard(
                overallScore = 0,
                ratingLabel = "No Data Yet",
                hasEnoughData = false,
                savingsRatePercent = null,
                emergencyMonthsCovered = 0.0,
                monthlyIncome = 0.0,
                monthlyEmiBurden = 0.0,
                emiToIncomePercent = null,
                creditCardUtilizationPercent = null,
                activeInsuranceCount = insurances.size,
                dataQualityIssues = dataQuality.totalIssues,
                observations = observations,
                onTimePaymentsPercent = null,
                measures = emptyMeasures
            )
        }

        // 1. Savings Rate (up to 30 pts)
        val sr = summary.savingsRatePercent
        val savingsTrust = formatSavingsRateTrust(summary)
        when {
            sr == null -> {
                score += 10
                observations.add("Record monthly income to measure your savings rate.")
            }
            sr >= 25.0 -> {
                score += 30
                observations.add(
                    if (savingsTrust.isAmberWarning) {
                        "Savings rate is up to ${sr.roundToInt()}% (${summary.missingInterestEmiCount} EMI missing interest)."
                    } else {
                        "Strong savings rate (${sr.roundToInt()}%) this period."
                    }
                )
            }
            sr >= 10.0 -> {
                score += 20
                observations.add("Moderate savings rate (${sr.roundToInt()}%); aim for 20%+.")
            }
            sr >= 0.0 -> {
                score += 10
                observations.add("Tight surplus (${sr.roundToInt()}% savings rate).")
            }
            else -> {
                observations.add("Outflow exceeded income this period (${sr.roundToInt()}% savings rate).")
            }
        }

        // 2. Emergency Fund (up to 25 pts)
        when {
            emergency.averageMonthlyEssentialBurn <= 0.01 -> score += 12
            emergency.monthsCovered >= 6.0 -> {
                score += 25
                observations.add("Emergency reserve covers ${String.format(Locale.US, "%.1f", emergency.monthsCovered)} months of essentials.")
            }
            emergency.monthsCovered >= 3.0 -> {
                score += 16
                observations.add("Emergency fund covers ${String.format(Locale.US, "%.1f", emergency.monthsCovered)} months; target 6 months.")
            }
            else -> {
                score += 6
                observations.add("Low liquid buffer (${String.format(Locale.US, "%.1f", emergency.monthsCovered)} months covered).")
            }
        }

        // 3. Debt / EMI Burden (up to 20 pts)
        when {
            monthlyEmi <= 0.01 -> score += 20
            emiToIncome == null -> score += 10
            emiToIncome <= 25.0 -> score += 20
            emiToIncome <= 40.0 -> {
                score += 12
                observations.add("EMI load is ${emiToIncome.roundToInt()}% of period income.")
            }
            else -> {
                score += 4
                observations.add("High EMI burden (${emiToIncome.roundToInt()}% of income).")
            }
        }

        // 4. Credit Card Utilization (up to 15 pts)
        when {
            cardUtil == null || cardUtil <= 10.0 -> score += 15
            cardUtil <= 30.0 -> score += 12
            cardUtil <= 60.0 -> {
                score += 6
                observations.add("Credit card utilization is ${cardUtil.roundToInt()}%; try keeping below 30%.")
            }
            else -> {
                score += 2
                observations.add("High credit card utilization (${cardUtil.roundToInt()}%).")
            }
        }

        // 5. On-Time Consistency & Hygiene (up to 10 pts)
        if (onTimePct == null || onTimePct >= 99.9) score += 5
        else if (onTimePct >= 75.0) score += 3
        else observations.add("$overdueCount overdue commitment(s) need payment.")
        if (dataQuality.totalIssues == 0) score += 5
        else observations.add("${dataQuality.totalIssues} data quality item(s) waiting for review.")

        val clampedScore = score.coerceIn(0, 100)
        val rating = when {
            clampedScore >= 80 -> "Strong"
            clampedScore >= 60 -> "Healthy"
            clampedScore >= 40 -> "Fair"
            else -> "Needs Attention"
        }

        val savingsMeasure = run {
            val light = when {
                sr == null -> HealthTrafficLight.AMBER
                sr < 0.0 -> HealthTrafficLight.RED
                savingsTrust.isAmberWarning -> HealthTrafficLight.AMBER
                sr >= 20.0 -> HealthTrafficLight.GREEN
                else -> HealthTrafficLight.AMBER
            }
            val valueLbl = when {
                sr == null -> "No income"
                savingsTrust.isAmberWarning -> "up to ${sr.roundToInt()}%"
                else -> "${sr.roundToInt()}%"
            }
            val statusLbl = when {
                sr == null -> "Income needed"
                sr < 0.0 -> "Overspent"
                savingsTrust.isAmberWarning -> "Verify EMI interest"
                sr >= 20.0 -> "Healthy (20%+ target)"
                else -> "Moderate (<20%)"
            }
            val means = when {
                sr == null -> "No income was recorded for this period, so your true savings share cannot be computed."
                savingsTrust.isAmberWarning ->
                    "${summary.missingInterestEmiCount} EMI payment(s) in this period have no stored interest split yet. Because loan interest hasn't been subtracted, ${sr.roundToInt()}% is only an upper bound."
                sr < 0.0 ->
                    "Your real expenses exceeded earned income this period by ${MoneyUtils.formatMoney(abs(summary.savingsAmount), currency)}."
                else ->
                    "You kept ${sr.roundToInt()}% (${MoneyUtils.formatMoney(summary.savingsAmount, currency)}) of your income after living expenses, loan interest, and insurance."
            }
            val todo = when {
                savingsTrust.isAmberWarning -> "Open any unsplit Loan EMI and tap 'Enter interest' or 'Estimate from loan' for an exact rate."
                sr == null -> "Record salary or income credits for this month."
                sr < 20.0 -> "Trim top discretionary spending categories or boost income to reach a 20%+ monthly savings rate."
                else -> "Keep directing surplus into emergency reserves, investments, or high-interest debt prepayments."
            }
            FinancialHealthMeasure(
                key = "savings_rate",
                title = "Savings Rate",
                valueLabel = valueLbl,
                statusLabel = statusLbl,
                light = light,
                whatThisMeans = means,
                whatToDo = todo
            )
        }

        val dtiMeasure = run {
            val light = when {
                monthlyEmi <= 0.01 -> HealthTrafficLight.GREEN
                emiToIncome == null -> HealthTrafficLight.AMBER
                emiToIncome <= 25.0 -> HealthTrafficLight.GREEN
                emiToIncome <= 40.0 -> HealthTrafficLight.AMBER
                else -> HealthTrafficLight.RED
            }
            val valueLbl = when {
                monthlyEmi <= 0.01 -> "0%"
                emiToIncome == null -> "${MoneyUtils.formatMoney(monthlyEmi, currency)}/mo"
                else -> "${emiToIncome.roundToInt()}%"
            }
            val statusLbl = when {
                monthlyEmi <= 0.01 -> "Debt-free"
                emiToIncome == null -> "Income needed"
                emiToIncome <= 25.0 -> "Comfortable (≤25%)"
                emiToIncome <= 40.0 -> "Moderate (26–40%)"
                else -> "Heavy (>40%)"
            }
            val means = when {
                monthlyEmi <= 0.01 -> "You have zero active monthly loan EMI obligations."
                emiToIncome == null -> "You have ${MoneyUtils.formatMoney(monthlyEmi, currency)} in monthly EMIs, but no income is logged this period."
                else -> "${emiToIncome.roundToInt()}% of this period's income goes toward scheduled EMIs (${MoneyUtils.formatMoney(monthlyEmi, currency)}/mo)."
            }
            val todo = when {
                monthlyEmi <= 0.01 -> "Maintain your zero-debt freedom and keep building investments."
                emiToIncome != null && emiToIncome > 25.0 -> "Avoid new EMIs and use Debt Tools -> Prepay Next to clear your highest-interest loan faster."
                else -> "EMI load is healthy; keep paying on time and prepay extra when surplus allows."
            }
            FinancialHealthMeasure(
                key = "dti",
                title = "Debt-to-Income Ratio",
                valueLabel = valueLbl,
                statusLabel = statusLbl,
                light = light,
                whatThisMeans = means,
                whatToDo = todo
            )
        }

        val emergencyMeasure = run {
            val light = when {
                emergency.averageMonthlyEssentialBurn <= 0.01 && emergency.liquidCash > 0.0 -> HealthTrafficLight.GREEN
                emergency.monthsCovered >= 6.0 -> HealthTrafficLight.GREEN
                emergency.monthsCovered >= 3.0 -> HealthTrafficLight.AMBER
                else -> HealthTrafficLight.RED
            }
            val valueLbl = String.format(Locale.US, "%.1f mo", emergency.monthsCovered)
            val statusLbl = when (light) {
                HealthTrafficLight.GREEN -> if (emergency.averageMonthlyEssentialBurn <= 0.01) "Cash ready" else "Strong (6+ mo)"
                HealthTrafficLight.AMBER -> "Building (3–6 mo)"
                HealthTrafficLight.RED -> "Low (<3 mo)"
            }
            val means = if (emergency.averageMonthlyEssentialBurn > 0.01) {
                "Your ${MoneyUtils.formatMoney(emergency.liquidCash, currency)} in liquid cash & bank accounts covers ${String.format(Locale.US, "%.1f", emergency.monthsCovered)} months of essentials (~${MoneyUtils.formatMoney(emergency.averageMonthlyEssentialBurn, currency)}/mo)."
            } else {
                "Your liquid cash & bank balances total ${MoneyUtils.formatMoney(emergency.liquidCash, currency)}. Log monthly essentials to measure months covered."
            }
            val todo = when (light) {
                HealthTrafficLight.GREEN -> "Your safety cushion meets the 6-month target. Keep it in instant-access savings."
                HealthTrafficLight.AMBER -> "Save ${MoneyUtils.formatMoney(emergency.shortfall, currency)} more in liquid accounts to reach 6 months of safety."
                HealthTrafficLight.RED -> "Prioritize building at least 3–6 months (${MoneyUtils.formatMoney(emergency.targetAmount, currency)}) in bank/liquid cash."
            }
            FinancialHealthMeasure(
                key = "emergency_fund",
                title = "Emergency Fund Months",
                valueLabel = valueLbl,
                statusLabel = statusLbl,
                light = light,
                whatThisMeans = means,
                whatToDo = todo
            )
        }

        val cardMeasure = run {
            val light = when {
                cardUtil == null || cardUtil <= 30.0 -> HealthTrafficLight.GREEN
                cardUtil <= 60.0 -> HealthTrafficLight.AMBER
                else -> HealthTrafficLight.RED
            }
            val valueLbl = cardUtil?.let { "${it.roundToInt()}%" } ?: "No cards"
            val statusLbl = when {
                cardUtil == null -> "No card debt"
                cardUtil <= 30.0 -> "Healthy (≤30%)"
                cardUtil <= 60.0 -> "Watch (31–60%)"
                else -> "High (>60%)"
            }
            val means = if (cardUtil == null) {
                "No credit cards with credit limits are carrying balances."
            } else {
                "You are using ${cardUtil.roundToInt()}% (${MoneyUtils.formatMoney(totalCardOut, currency)}) of your ${MoneyUtils.formatMoney(totalLimit, currency)} total credit limit."
            }
            val todo = when (light) {
                HealthTrafficLight.GREEN -> "Keeping utilisation under 30% preserves credit health and keeps interest zero if paid in full."
                HealthTrafficLight.AMBER -> "Pay down card balances mid-cycle before statement generation to drop below 30%."
                HealthTrafficLight.RED -> "Pay off high-APR card balances immediately and pause discretionary card charges."
            }
            FinancialHealthMeasure(
                key = "card_utilisation",
                title = "Credit Card Utilisation",
                valueLabel = valueLbl,
                statusLabel = statusLbl,
                light = light,
                whatThisMeans = means,
                whatToDo = todo
            )
        }

        val onTimeMeasure = run {
            val light = when {
                onTimePct == null || (overdueCount == 0 && onTimePct >= 99.9) -> HealthTrafficLight.GREEN
                onTimePct >= 75.0 -> HealthTrafficLight.AMBER
                else -> HealthTrafficLight.RED
            }
            val valueLbl = onTimePct?.let { "${it.roundToInt()}% ($paidOnTimeCount/$totalDueCommitments)" } ?: "All clear"
            val statusLbl = when {
                onTimePct == null -> "No dues so far"
                overdueCount == 0 && onTimePct >= 99.9 -> "On track"
                overdueCount > 0 -> "$overdueCount overdue"
                else -> "Due today"
            }
            val means = if (totalDueCommitments == 0) {
                "No EMIs, credit card dues, recurring bills, or renewals have fallen due so far this period."
            } else {
                "$paidOnTimeCount of $totalDueCommitments due commitment(s) this period are marked paid ($overdueCount past due)."
            }
            val todo = when {
                overdueCount > 0 -> "Review Accounts or Commitments on Home to pay and record the $overdueCount overdue item(s)."
                totalDueCommitments > paidOnTimeCount -> "Complete today's due payments and check Reminders Health to stay alerted."
                else -> "Every due bill and EMI so far is paid on time — great consistency."
            }
            FinancialHealthMeasure(
                key = "on_time_payments",
                title = "On-Time Payments",
                valueLabel = valueLbl,
                statusLabel = statusLbl,
                light = light,
                whatThisMeans = means,
                whatToDo = todo
            )
        }

        return FinancialHealthDashboard(
            overallScore = clampedScore,
            ratingLabel = rating,
            hasEnoughData = true,
            savingsRatePercent = sr,
            emergencyMonthsCovered = emergency.monthsCovered,
            monthlyIncome = summary.totalIncome,
            monthlyEmiBurden = monthlyEmi,
            emiToIncomePercent = emiToIncome,
            creditCardUtilizationPercent = cardUtil,
            activeInsuranceCount = insurances.size,
            dataQualityIssues = dataQuality.totalIssues,
            observations = observations,
            onTimePaymentsPercent = onTimePct,
            measures = listOf(savingsMeasure, dtiMeasure, emergencyMeasure, cardMeasure, onTimeMeasure)
        )
    }

    /**
     * Builds worked, live-number explanations for the five core metrics shown across Home, Accounts, and Reports:
     * Spent, Debt repaid, Saved, Cash out, and Net worth.
     */
    fun computeHowNumbersAreCalculatedExamples(
        summary: PeriodFinancialSummary,
        netWorthBreakdown: NetWorthBreakdown,
        currency: String = "₹",
        hideBalances: Boolean = false
    ): List<NumberCalculationGuide> {
        fun fmt(v: Double) = MoneyUtils.displayMoney(v, currency, hideBalances)
        val positiveNwAssets = netWorthBreakdown.totalAssets
        val totalLiab = netWorthBreakdown.totalLiabilities
        val realExpensesPlusSavingsNote = if (summary.missingInterestEmiCount > 0) {
            " (${summary.missingInterestEmiCount} EMI missing interest)"
        } else ""

        return listOf(
            NumberCalculationGuide(
                key = "spent",
                title = "Spent (Real Expenses)",
                formula = "Consumption + Loan Interest & Charges + Insurance − Refunds",
                liveResult = fmt(summary.totalRealExpenses),
                liveWorkedExample = "${fmt(summary.consumptionExpenses)} consumption + ${fmt(summary.loanInterestPaid + summary.loanChargesPaid)} loan interest/fees + ${fmt(summary.insurancePremiums)} insurance = ${fmt(summary.totalRealExpenses)}$realExpensesPlusSavingsNote",
                plainExplanation = "Counts what you actually consumed or paid as financing cost. Loan principal, credit card bill payments, transfers, and investments are excluded so nothing is counted twice."
            ),
            NumberCalculationGuide(
                key = "debt_repaid",
                title = "Debt Repaid",
                formula = "Loan Principal Paid + Credit Card Bill Payments",
                liveResult = fmt(MoneyUtils.addMoney(summary.loanPrincipalPaid, summary.creditCardPayments)),
                liveWorkedExample = "${fmt(summary.loanPrincipalPaid)} loan principal (from ${fmt(summary.totalLoanRepayments)} total EMIs) + ${fmt(summary.creditCardPayments)} card bills = ${fmt(MoneyUtils.addMoney(summary.loanPrincipalPaid, summary.creditCardPayments))}",
                plainExplanation = "Paying down loan principal or a credit card bill shrinks what you owe instead of creating new spending — your card purchases were already counted when you swiped."
            ),
            NumberCalculationGuide(
                key = "saved",
                title = "Saved (Monthly Surplus)",
                formula = "Earned Income − Real Expenses",
                liveResult = fmt(summary.savingsAmount),
                liveWorkedExample = "${fmt(summary.totalIncome)} income − ${fmt(summary.totalRealExpenses)} real expenses = ${fmt(summary.savingsAmount)} (${fmt(summary.investmentContributions)} moved into investments)",
                plainExplanation = "Investments and loan principal payments are part of what you kept or used to build wealth — only true consumption, interest, fees, and insurance reduce Saved."
            ),
            NumberCalculationGuide(
                key = "cash_out",
                title = "Cash Out (Bank & Cash Outflow)",
                formula = "Cash/Bank Consumption + Total EMIs + Card Bills + Investments + Insurance − Cash Refunds",
                liveResult = fmt(summary.totalCashOutflow),
                liveWorkedExample = "${fmt(summary.totalIncome)} cash in − ${fmt(summary.totalCashOutflow)} cash out = ${fmt(summary.netCashFlow)} net cash movement",
                plainExplanation = "Tracks actual money leaving your bank accounts and cash wallet. Swiping a credit card is excluded from Cash Out until you pay the card bill."
            ),
            NumberCalculationGuide(
                key = "net_worth",
                title = "Net Worth",
                formula = "(Bank & Cash + Assets + Goals + Money to Receive) − (Loans + Cards + Money to Pay)",
                liveResult = fmt(netWorthBreakdown.netWorth),
                liveWorkedExample = "(${fmt(netWorthBreakdown.liquidAssets)} cash + ${fmt(netWorthBreakdown.recordedAssets)} assets + ${fmt(netWorthBreakdown.goalsAssets)} goals + ${fmt(netWorthBreakdown.receivables)} to receive = ${fmt(positiveNwAssets)}) − ${fmt(totalLiab)} liabilities = ${fmt(netWorthBreakdown.netWorth)}",
                plainExplanation = "Everything you own and are owed minus everything you owe. Transferring between your own accounts or repaying loan principal keeps Net Worth unchanged."
            )
        )
    }

    data class TransactionCountingBreakdown(
        val classificationLabel: String,
        val isAutoSuggested: Boolean,
        val affectsIncome: Double,
        val affectsSpending: Double,
        val affectsDebtRepaid: Double,
        val affectsInterest: Double,
        val affectsSavingsInvestments: Double,
        val affectsInsurance: Double,
        val affectsCashOutflow: Double,
        val affectsNetWorth: Double,
        val explanationLines: List<String>
    )

    /**
     * Explains in exact rupee amounts how a single transaction is treated across every report
     * and KPI ("Spent", "Debt repaid", "Saved", "Cash out", "Net worth").
     */
    fun explainTransactionCounting(
        tx: TransactionEntity,
        loans: List<LoanEntity> = emptyList(),
        cards: List<CreditCardEntity> = emptyList()
    ): TransactionCountingBreakdown {
        val info = inspectClassification(tx, loans, cards)
        val kind = info.kind
        val onCard = isCreditCardMode(tx.paymentMode)
        val noBalance = BalanceLedgerCalculator.hasNoBalanceTag(tx.tags)
        val amt = MoneyUtils.round2(tx.amount)

        var income = 0.0
        var spending = 0.0
        var debtRepaid = 0.0
        var interest = 0.0
        var investments = 0.0
        var insurance = 0.0
        var cashOut = 0.0
        var netWorth = 0.0
        val lines = mutableListOf<String>()

        when (kind) {
            TransactionKind.INCOME -> {
                income = amt
                if (!noBalance) {
                    netWorth = amt
                    lines.add("Counted in Monthly Income and adds to your account balance & Net Worth.")
                } else {
                    lines.add("Counted in Monthly Income (marked no-bal, so opening balance was not shifted).")
                }
            }
            TransactionKind.CONSUMPTION_EXPENSE -> {
                spending = amt
                if (onCard) {
                    lines.add("Counted immediately in Consumption Spending & Category budgets.")
                    lines.add("Paid by credit card: increases Card Outstanding now; Cash Outflow happens only when you pay the card bill.")
                    if (!noBalance) netWorth = -amt
                } else {
                    if (!noBalance) {
                        cashOut = amt
                        netWorth = -amt
                    }
                    lines.add("Counted once in Consumption Spending, Category budgets, and Cash Outflow.")
                }
            }
            TransactionKind.LOAN_EMI_REPAYMENT -> {
                val hasSplit = hasStoredEmiSplit(tx)
                if (hasSplit) {
                    debtRepaid = MoneyUtils.round2(tx.principalPart)
                    interest = MoneyUtils.round2(tx.interestPart + tx.chargesPart)
                    if (!noBalance) {
                        cashOut = amt
                        // Repaying principal reduces both bank cash and loan liability (net zero on principal; interest + charges reduce net worth)
                        netWorth = -interest
                    }
                    lines.add("Excluded from Consumption Spending so you are not double-charged for items bought on loan.")
                    lines.add("Split: ${MoneyUtils.round2(tx.principalPart)} Principal reduces Loan Outstanding (Debt Repaid); ${MoneyUtils.round2(tx.interestPart)} Interest is financing cost.")
                } else {
                    debtRepaid = amt
                    if (!noBalance) cashOut = amt
                    lines.add("Excluded from Consumption Spending and counted as Debt Repaid.")
                    lines.add("No stored principal/interest split yet: savings rate shows 'up to' caution until you add or estimate the interest.")
                }
            }
            TransactionKind.CREDIT_CARD_PAYMENT -> {
                debtRepaid = amt
                if (!onCard && !noBalance) cashOut = amt
                lines.add("Excluded from Consumption Spending to prevent double-counting purchases already logged on the card.")
                lines.add("Counts toward Cash Outflow & Debt Repaid; shifts cash to lower your credit card liability (Net Worth neutral except overpayments).")
            }
            TransactionKind.INVESTMENT_CONTRIBUTION -> {
                investments = amt
                if (!onCard && !noBalance) cashOut = amt
                lines.add("Excluded from Consumption Spending: moves money into wealth/investments rather than spending it.")
                lines.add("Tracked separately under Investment Contributions and Financial Savings.")
            }
            TransactionKind.INSURANCE_PREMIUM -> {
                insurance = amt
                if (!onCard && !noBalance) {
                    cashOut = amt
                    netWorth = -amt
                }
                lines.add("Tracked under Insurance Premiums & Financial Commitments rather than discretionary shopping.")
            }
            TransactionKind.INTERNAL_TRANSFER -> {
                lines.add("Excluded from Income, Consumption Spending, and Cash Outflow.")
                lines.add("Moves funds between your own accounts with zero impact on Net Worth.")
            }
            TransactionKind.REFUND -> {
                spending = -amt
                if (!onCard && !noBalance) {
                    cashOut = -amt
                    netWorth = amt
                } else if (onCard && !noBalance) {
                    netWorth = amt
                }
                lines.add("Reduces Consumption Spending and offsets Cash Outflow / Card Outstanding instead of inflating Income.")
            }
            TransactionKind.REIMBURSEMENT -> {
                spending = -amt
                if (!onCard && !noBalance) {
                    cashOut = -amt
                    netWorth = amt
                } else if (onCard && !noBalance) {
                    netWorth = amt
                }
                lines.add("Offsets shared Consumption Spending so your personal spend report reflects only your share.")
            }
        }

        if (info.isAutoSuggested) {
            lines.add("Auto-detected from keywords; tap Confirm below to lock this classification.")
        }

        return TransactionCountingBreakdown(
            classificationLabel = info.kind.label,
            isAutoSuggested = info.isAutoSuggested,
            affectsIncome = income,
            affectsSpending = spending,
            affectsDebtRepaid = debtRepaid,
            affectsInterest = interest,
            affectsSavingsInvestments = investments,
            affectsInsurance = insurance,
            affectsCashOutflow = cashOut,
            affectsNetWorth = netWorth,
            explanationLines = lines
        )
    }
}

