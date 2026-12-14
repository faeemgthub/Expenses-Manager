package com.example.domain

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class TransactionKind(val label: String) {
    INCOME("Income"),
    CONSUMPTION_EXPENSE("Expense"),
    LOAN_EMI_REPAYMENT("Loan EMI"),
    INVESTMENT_CONTRIBUTION("Investment"),
    INSURANCE_PREMIUM("Insurance"),
    CREDIT_CARD_PAYMENT("Card Bill"),
    INTERNAL_TRANSFER("Transfer")
}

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
    val totalCount: Int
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

/**
 * Single source of truth for transaction classification, period P&L / Cash-Flow reconciliation,
 * account opening/closing balance reconstruction, duplicate detection, data quality scanning,
 * emergency fund tracking, Avalanche vs Snowball debt payoff modeling, and multi-period comparisons.
 */
object FinancialAnalyticsEngine {

    private val INVESTMENT_KEYWORDS = listOf(
        "ppf", "sip", "mutual fund", "mf ", "nps", "epf", "vpf", "elss", "fd ", "fixed deposit",
        "rd ", "recurring deposit", "sukanya", "ssy", "stocks", "equity", "zerodha", "groww",
        "kuvera", "coin ", "demat", "sgb", "sovereign gold", "gold etf", "etf", "index fund",
        "nifty", "sensex", "investment", "savings goal", "goal:"
    )

    private val INSURANCE_KEYWORDS = listOf(
        "insurance", "lic", "term plan", "term life", "health policy", "mediclaim",
        "premium", "star health", "hdfc ergo", "icici lombard", "max bupa", "niva bupa",
        "care health", "policybazaar"
    )

    private val LOAN_EMI_KEYWORDS = listOf(
        "emi", "home loan", "car loan", "personal loan", "education loan", "loan repayment",
        "prepayment", "mortgage"
    )

    fun classifyTransaction(tx: TransactionEntity): TransactionKind {
        // 1. Honor explicit user reclassification override first
        val explicit = tx.txKind.trim()
        if (explicit.isNotEmpty()) {
            TransactionKind.entries.firstOrNull { it.name.equals(explicit, ignoreCase = true) }?.let {
                return it
            }
        }

        // 2. Income always classifies as INCOME
        if (tx.isIncome) return TransactionKind.INCOME

        val tagsLower = tx.tags.lowercase(Locale.US)
        val noteLower = tx.note.lowercase(Locale.US)
        val catLower = tx.category.lowercase(Locale.US)
        val combined = "$catLower $noteLower $tagsLower"

        // 3. Explicit tags & system-generated records
        if (MoneyUtils.isCardBillPayment(tx) || tagsLower.contains("card-payment")) {
            return TransactionKind.CREDIT_CARD_PAYMENT
        }
        if (tagsLower.contains("transfer") || catLower == "transfer") {
            return TransactionKind.INTERNAL_TRANSFER
        }
        if (tagsLower.contains("emi") || tagsLower.contains("loan:") || tagsLower.contains("prepayment") ||
            catLower == "emi" || catLower == "loan" || catLower == "loans"
        ) {
            return TransactionKind.LOAN_EMI_REPAYMENT
        }
        if (tagsLower.contains("insurance") || tagsLower.contains("ins:") || catLower == "insurance") {
            return TransactionKind.INSURANCE_PREMIUM
        }
        if (tagsLower.contains("investment") || tagsLower.contains("goal") ||
            catLower == "investment" || catLower == "investments" || catLower == "savings"
        ) {
            return TransactionKind.INVESTMENT_CONTRIBUTION
        }

        // 4. Keyword heuristics (conservative to avoid false positives)
        if (LOAN_EMI_KEYWORDS.any { combined.contains(it) }) {
            return TransactionKind.LOAN_EMI_REPAYMENT
        }
        if (INVESTMENT_KEYWORDS.any { combined.contains(it) }) {
            return TransactionKind.INVESTMENT_CONTRIBUTION
        }
        if (INSURANCE_KEYWORDS.any { combined.contains(it) }) {
            return TransactionKind.INSURANCE_PREMIUM
        }

        return TransactionKind.CONSUMPTION_EXPENSE
    }

    fun looksLikeMisclassifiedInvestment(tx: TransactionEntity): Boolean {
        if (tx.isIncome) return false
        val explicit = tx.txKind.trim()
        if (explicit.equals(TransactionKind.INVESTMENT_CONTRIBUTION.name, ignoreCase = true)) return false
        if (explicit.equals(TransactionKind.CONSUMPTION_EXPENSE.name, ignoreCase = true)) return false
        val catLower = tx.category.lowercase(Locale.US)
        val noteLower = tx.note.lowercase(Locale.US)
        val isGenericCat = catLower !in setOf("investment", "investments", "savings")
        val matchesInv = INVESTMENT_KEYWORDS.any { noteLower.contains(it) }
        return isGenericCat && matchesInv
    }

    fun summarizePeriod(
        transactions: List<TransactionEntity>,
        transfers: List<TransferEntity>,
        accounts: List<AccountEntity>,
        startYmd: String,
        endYmd: String,
        allTransactionsForBalance: List<TransactionEntity>? = null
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
        var txTransfers = 0.0
        var incomeCount = 0
        var expenseCount = 0

        for (tx in periodTxs) {
            val amt = MoneyUtils.round2(tx.amount)
            when (classifyTransaction(tx)) {
                TransactionKind.INCOME -> {
                    income = MoneyUtils.addMoney(income, amt)
                    incomeCount++
                }
                TransactionKind.CONSUMPTION_EXPENSE -> {
                    consumption = MoneyUtils.addMoney(consumption, amt)
                    expenseCount++
                }
                TransactionKind.LOAN_EMI_REPAYMENT -> {
                    totalLoans = MoneyUtils.addMoney(totalLoans, amt)
                    if (tx.principalPart > 0.0 || tx.interestPart > 0.0 || tx.chargesPart > 0.0) {
                        loanPrincipal = MoneyUtils.addMoney(loanPrincipal, tx.principalPart)
                        loanInterest = MoneyUtils.addMoney(loanInterest, tx.interestPart)
                        loanCharges = MoneyUtils.addMoney(loanCharges, tx.chargesPart)
                    } else {
                        // Legacy EMI without stored split: attribute safely to principal so principal+interest+charges == totalLoans
                        loanPrincipal = MoneyUtils.addMoney(loanPrincipal, amt)
                    }
                    expenseCount++
                }
                TransactionKind.INVESTMENT_CONTRIBUTION -> {
                    investments = MoneyUtils.addMoney(investments, amt)
                    expenseCount++
                }
                TransactionKind.INSURANCE_PREMIUM -> {
                    insurance = MoneyUtils.addMoney(insurance, amt)
                    expenseCount++
                }
                TransactionKind.CREDIT_CARD_PAYMENT -> {
                    cardPayments = MoneyUtils.addMoney(cardPayments, amt)
                }
                TransactionKind.INTERNAL_TRANSFER -> {
                    txTransfers = MoneyUtils.addMoney(txTransfers, amt)
                }
            }
        }

        val periodTransfers = transfers
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= startYmd && d <= endYmd
            }
            .sumOf { it.amount }
        val internalTransfers = MoneyUtils.addMoney(txTransfers, periodTransfers)

        // Total cash outflow = all non-transfer debits (consumption + loan EMIs + investments + insurance + card bill payments)
        val totalOutflow = MoneyUtils.round2(
            consumption + totalLoans + investments + insurance + cardPayments
        )
        val netCashFlow = MoneyUtils.subMoney(income, totalOutflow)

        // Zero-income & deficit-safe savings rate
        val savingsRate: Double? = if (income > 0.005) {
            MoneyUtils.round2(((income - totalOutflow) / income) * 100.0)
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
        val openingBal = MoneyUtils.round2(acctRows.sumOf { it.openingBalance })
        val closingBal = MoneyUtils.round2(acctRows.sumOf { it.closingBalance })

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
            totalCount = periodTxs.size
        )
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
     * Detects potential duplicate entries: same date, same amount (within 0.01),
     * same direction (income vs expense), and same payment mode / category.
     */
    fun findPotentialDuplicates(transactions: List<TransactionEntity>): List<DuplicateTransactionGroup> {
        return transactions
            .distinctBy { it.id }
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
            .sortedByDescending { it.date }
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
        accounts: List<AccountEntity>
    ): DataQualityReport {
        val uniqueTxs = transactions.distinctBy { it.id }
        val dups = findPotentialDuplicates(uniqueTxs)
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
            var cardPay = 0.0

            for (tx in mTxs) {
                when (classifyTransaction(tx)) {
                    TransactionKind.INCOME -> inc = MoneyUtils.addMoney(inc, tx.amount)
                    TransactionKind.CONSUMPTION_EXPENSE -> cons = MoneyUtils.addMoney(cons, tx.amount)
                    TransactionKind.LOAN_EMI_REPAYMENT -> loans = MoneyUtils.addMoney(loans, tx.amount)
                    TransactionKind.INVESTMENT_CONTRIBUTION -> inv = MoneyUtils.addMoney(inv, tx.amount)
                    TransactionKind.INSURANCE_PREMIUM -> ins = MoneyUtils.addMoney(ins, tx.amount)
                    TransactionKind.CREDIT_CARD_PAYMENT -> cardPay = MoneyUtils.addMoney(cardPay, tx.amount)
                    TransactionKind.INTERNAL_TRANSFER -> Unit
                }
            }
            val totalOut = MoneyUtils.round2(cons + loans + inv + ins + cardPay)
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
}
