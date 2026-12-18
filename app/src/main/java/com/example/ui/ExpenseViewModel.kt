package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.*
import com.example.domain.AppUpdateInfo
import com.example.domain.AppUpdateManager
import com.example.domain.DataHealthAuditReport
import com.example.domain.DataHealthEngine
import com.example.domain.DataHealthFinding
import com.example.domain.DataHealthUndoRecord
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.GoogleDriveSyncManager
import com.example.domain.InsuranceUtils
import com.example.domain.MoneyUtils
import com.example.domain.NetWorthBreakdown
import com.example.domain.PeriodFinancialSummary
import com.example.domain.RecurringReminderManager
import com.example.domain.SecurityUtils
import com.example.domain.TransactionKind
import com.example.domain.UpdateCheckResult
import com.example.domain.UpdateInstallReceiver
import com.example.vault.data.VaultAsset
import com.example.vault.data.VaultBankAccount
import com.example.vault.data.VaultInvestment
import com.example.vault.data.VaultLiability
import com.example.vault.data.VaultRepository
import com.example.widget.TodaySpendWidgetProvider
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState
    data class Downloading(val progressPct: Int) : UpdateInstallState
    data object Verifying : UpdateInstallState
    data object Installing : UpdateInstallState
    data class NeedsInstallPermission(val apkPath: String) : UpdateInstallState
    data class SignatureMismatch(
        val installedKey: String,
        val apkKey: String,
        val apkPath: String
    ) : UpdateInstallState
    data class Failed(
        val title: String,
        val message: String,
        val rawReason: String = "",
        val apkPath: String? = null
    ) : UpdateInstallState
    data object Succeeded : UpdateInstallState
}

enum class MainTab(val title: String) {
    SPEND("Home"),
    TRANSACTIONS("Activity"),
    DEBTS("Accounts"),
    INSIGHTS("Reports"),
    MORE("More")
}

data class AlertBannerItem(
    val message: String,
    val isUrgent: Boolean // red vs amber
)

data class AccountOption(
    val key: String, // "a:<id>" or "c:<id>"
    val label: String,
    val subtitle: String = "",
    val isCard: Boolean = false
)

enum class TxTypeFilter(val label: String) {
    ALL("All"),
    EXPENSES("Expenses"),
    INCOME("Income"),
    CARDS("Cards")
}

enum class RecurringItemSource(val label: String) {
    MANUAL("Recurring"),
    LOAN_EMI("Loan EMI"),
    CREDIT_CARD("Card Due"),
    INSURANCE("Insurance")
}

data class RecurringItemStatus(
    val key: String,
    val source: RecurringItemSource,
    val name: String,
    val amount: Double,
    val category: String,
    val dayOfMonth: Int,
    val subtitle: String,
    val entity: RecurringEntity? = null,
    val loan: LoanEntity? = null,
    val card: CreditCardEntity? = null,
    val insurance: InsuranceEntity? = null,
    val dueDateYmd: String = "",
    val isPostedForMonth: Boolean,
    val isSkippedForMonth: Boolean,
    val isPendingConfirmation: Boolean,
    val dueLabel: String,
    val isDueSoon: Boolean
)

data class RecurringMonthSummary(
    val items: List<RecurringItemStatus>,
    val totalRecurring: Double,
    val manualRecurringTotal: Double,
    val loanEmiTotal: Double,
    val cardOutstandingTotal: Double,
    val insuranceDueTotal: Double = 0.0,
    val postedCount: Int,
    val pendingCount: Int,
    val skippedCount: Int,
    val postedAmount: Double,
    val upcomingAmount: Double,
    val nonRecurringSpent: Double,
    val monthIncome: Double,
    val monthlyBudget: Double,
    val liquidInHand: Double,
    val recurringDeductedFromAccounts: Double,
    val unspentAfterRecurring: Double,
    val unspentBaseLabel: String,
    val unspentBaseAmount: Double,
    val hasMonthlyBase: Boolean,
    val inHandAfterRecurring: Double,
    val inHandRecurringDeduction: Double,
    val remainingDaysInMonth: Int
)

data class ExpenseUiState(
    val selectedTab: MainTab = MainTab.SPEND,
    val viewYear: Int = MoneyUtils.currentYearMonth().first,
    val viewMonth: Int = MoneyUtils.currentYearMonth().second,
    val searchQuery: String = "",
    val filterCategory: String = "",
    val tagFilter: String = "",
    val tagFromDate: String = "",
    val tagToDate: String = "",
    val transactions: List<TransactionEntity> = emptyList(),
    val categories: List<CategoryEntity> = MoneyUtils.DEFAULT_CATEGORIES,
    val accounts: List<AccountEntity> = emptyList(),
    val loans: List<LoanEntity> = emptyList(),
    val cards: List<CreditCardEntity> = emptyList(),
    val transfers: List<TransferEntity> = emptyList(),
    val ious: List<IouEntity> = emptyList(),
    val goals: List<SavingsGoalEntity> = emptyList(),
    val recurring: List<RecurringEntity> = emptyList(),
    val rules: List<CategoryRuleEntity> = emptyList(),
    val insurances: List<InsuranceEntity> = emptyList(),
    val reconciliations: List<AccountReconciliationEntity> = emptyList(),
    val netWorthSnapshots: List<NetWorthSnapshotEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val loanRateChanges: List<LoanRateChangeEntity> = emptyList(),
    val splitGroups: List<SplitGroupEntity> = emptyList(),
    val splitExpenses: List<SplitExpenseEntity> = emptyList(),
    val splitShares: List<SplitShareEntity> = emptyList(),
    val importProfiles: List<ImportProfileEntity> = emptyList(),
    val importBatches: List<ImportBatchEntity> = emptyList(),
    val prefs: AppPreferences = AppPreferences(),
    val isLocked: Boolean = false,
    val pinError: String = "",
    val isInitialized: Boolean = false,
    val updateInfo: AppUpdateInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val updateStatusMsg: String = "",
    val updateBannerDismissed: Boolean = false,
    val isSyncingDrive: Boolean = false,
    val pendingEncryptedDrivePayload: String? = null,
    val vaultBanks: List<VaultBankAccount> = emptyList(),
    val vaultInvestments: List<VaultInvestment> = emptyList(),
    val vaultAssets: List<VaultAsset> = emptyList(),
    val vaultLiabilities: List<VaultLiability> = emptyList(),
    val netWorthBreakdown: NetWorthBreakdown = NetWorthBreakdown.EMPTY,
    val dismissedDuplicateKeys: Set<String> = emptySet(),
    val dataHealthUndoStack: List<DataHealthUndoRecord> = emptyList()
) {
    val currency: String get() = prefs.currency
    val hideBalances: Boolean get() = prefs.hideBalances

    fun dataHealthAudit(nowMs: Long = System.currentTimeMillis()): DataHealthAuditReport {
        val lastChecked = prefs.lastDataHealthCheckAtMs
        val effectiveTime = if (lastChecked > 0L) lastChecked else nowMs
        return DataHealthEngine.auditLedgerHealth(
            transactions = transactions,
            accounts = accounts,
            loans = loans,
            cards = cards,
            dismissedKeys = prefs.dismissedHealthKeys + dismissedDuplicateKeys,
            triggerReason = prefs.lastDataHealthTrigger.ifBlank { "Live check" },
            nowMs = effectiveTime,
            currency = currency
        )
    }

    /** Single shared period summary used by Home, Activity, Reports, and PDF. */
    fun periodSummary(year: Int = viewYear, month: Int = viewMonth): PeriodFinancialSummary {
        val cal = Calendar.getInstance().apply { set(year, month, 1) }
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val startYmd = MoneyUtils.formatYmd(year, month, 1)
        val endYmd = MoneyUtils.formatYmd(year, month, maxDay)
        return FinancialAnalyticsEngine.summarizePeriod(
            transactions = transactions,
            transfers = transfers,
            accounts = accounts,
            startYmd = startYmd,
            endYmd = endYmd,
            allTransactionsForBalance = transactions,
            loans = loans
        )
    }

    fun categoryInfo(name: String): CategoryEntity {
        if (name == "Income") return CategoryEntity("Income", "💰", "#16A34A")
        return categories.firstOrNull { it.name == name } ?: CategoryEntity("Other", "📦", "#64748B")
    }

    fun paymentModeName(key: String): String {
        if (key.isBlank()) return ""
        if (key.startsWith("a:")) {
            val id = key.removePrefix("a:").toLongOrNull()
            return accounts.firstOrNull { it.id == id }?.name ?: "Account"
        }
        if (key.startsWith("c:")) {
            val id = key.removePrefix("c:").toLongOrNull()
            return cards.firstOrNull { it.id == id }?.name ?: "Card"
        }
        return key
    }

    fun accountOptions(): List<AccountOption> {
        val accs = accounts.map {
            AccountOption(
                key = "a:${it.id}",
                label = it.name,
                subtitle = MoneyUtils.formatMoney(it.balance, currency),
                isCard = false
            )
        }
        val crds = cards.map {
            val suffix = if (it.last4.isNotBlank()) " ••${it.last4}" else ""
            AccountOption(
                key = "c:${it.id}",
                label = "${it.name}$suffix",
                subtitle = "Due ${MoneyUtils.formatMoney(it.outstanding, currency)}",
                isCard = true
            )
        }
        return accs + crds
    }

    fun bankAccountOptionsOnly(): List<AccountOption> =
        accountOptions().filter { !it.isCard }

    fun transactionsForCard(cardId: Long): List<TransactionEntity> {
        val pmKey = "c:$cardId"
        val tagKey = "card:$cardId"
        val cardName = cards.firstOrNull { it.id == cardId }?.name
        return transactions.filter { tx ->
            tx.paymentMode == pmKey ||
                tx.tags.contains(tagKey) ||
                (cardName != null && tx.tags.contains("card-payment") && tx.note.contains(cardName, ignoreCase = true))
        }.sortedWith(compareByDescending<TransactionEntity> { it.date }.thenByDescending { it.id })
    }

    fun matchesSearch(tx: TransactionEntity, query: String = searchQuery): Boolean {
        return com.example.domain.SearchAndInsightsEngine.matchesEnhancedSearch(
            tx = tx,
            query = query,
            accounts = accounts,
            cards = cards,
            currency = currency
        )
    }

    fun transactionsForMonth(year: Int = viewYear, month: Int = viewMonth): List<TransactionEntity> {
        val pre = MoneyUtils.yearMonthKey(year, month)
        return transactions
            .distinctBy { it.id }
            .filter { it.date.trim().startsWith(pre) }
            .sortedWith(compareByDescending<TransactionEntity> { it.date.trim().take(10) }.thenByDescending { it.id })
    }

    fun transactionsForPrevMonth(year: Int = viewYear, month: Int = viewMonth): List<TransactionEntity> {
        val (py, pm) = MoneyUtils.prevYearMonth(year, month)
        return transactionsForMonth(py, pm)
    }

    fun alerts(): List<AlertBannerItem> {
        val (cy, cm) = MoneyUtils.currentYearMonth()
        val key = MoneyUtils.yearMonthKey(cy, cm)
        val monthSummary = periodSummary(cy, cm)
        val byCat = mutableMapOf<String, Double>()
        for (tx in transactions.distinctBy { it.id }) {
            if (FinancialAnalyticsEngine.isSpendingCategoryTransaction(tx) && tx.date.trim().startsWith(key)) {
                byCat[tx.category] = MoneyUtils.addMoney(byCat[tx.category] ?: 0.0, tx.amount)
            }
        }
        val result = mutableListOf<AlertBannerItem>()
        fun checkLimit(label: String, spent: Double, limit: Double) {
            val ratio = spent / limit
            if (ratio >= 1.0) {
                result.add(
                    AlertBannerItem(
                        "$label is over its limit (${MoneyUtils.formatMoney(spent, currency)} of ${MoneyUtils.formatMoney(limit, currency)})",
                        isUrgent = true
                    )
                )
            } else if (ratio >= 0.8) {
                result.add(
                    AlertBannerItem(
                        "$label has reached ${(ratio * 100).toInt()}% of its limit",
                        isUrgent = false
                    )
                )
            }
        }
        if (prefs.monthlyBudget > 0) {
            checkLimit("Monthly budget", monthSummary.totalRealExpenses, prefs.monthlyBudget)
        }
        for (cat in categories) {
            val spent = byCat[cat.name] ?: 0.0
            if (cat.budgetLimit > 0 && spent > 0) {
                checkLimit(cat.name, spent, cat.budgetLimit)
            }
        }
        for (loan in loans) {
            if (loan.outstanding > 0) {
                val due = MoneyUtils.dueInfo(loan.dueDay)
                if (due.daysUntil <= 3) {
                    result.add(AlertBannerItem("EMI for ${loan.name}: ${due.label.lowercase()}", isUrgent = true))
                }
            }
        }
        for (card in cards) {
            if (card.outstanding > 0) {
                val due = MoneyUtils.dueInfo(card.dueDay)
                if (due.daysUntil <= 3) {
                    result.add(
                        AlertBannerItem(
                            "${card.name} bill of ${MoneyUtils.formatMoney(card.outstanding, currency)}: ${due.label.lowercase()}",
                            isUrgent = true
                        )
                    )
                }
            }
        }
        return result
    }

    fun recurringMonthSummary(year: Int = viewYear, month: Int = viewMonth): RecurringMonthSummary {
        val monthItems = transactionsForMonth(year, month)
        val viewYm = year * 12 + month
        val now = Calendar.getInstance()
        val curY = now.get(Calendar.YEAR)
        val curM = now.get(Calendar.MONTH)
        val curYm = curY * 12 + curM
        val todayDay = now.get(Calendar.DAY_OF_MONTH)
        val maxDayInView = MoneyUtils.daysInMonth(year, month)

        fun hasTag(tx: TransactionEntity, tag: String): Boolean =
            tx.tags.split(Regex("""\s*,\s*""")).any { it.trim().equals(tag, ignoreCase = true) }

        val postedRecurringTxs = monthItems.filter { !it.isIncome && hasTag(it, "recurring") }
        val postedEmiTxs = monthItems.filter { !it.isIncome && hasTag(it, "emi") }
        val postedCardPayTxs = monthItems.filter { !it.isIncome && hasTag(it, "card-payment") }
        val postedInsuranceTxs = monthItems.filter { !it.isIncome && (hasTag(it, "insurance") || it.txKind == "INSURANCE_PREMIUM") }
        val monthIncome = monthItems
            .filter { FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.INCOME }
            .fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
        val viewYmPrefix = String.format(Locale.US, "%04d-%02d", year, month + 1)

        // 1. Manual recurring bills, SIPs & subscriptions
        val manualStatuses = recurring.map { r ->
            val matchedTx = postedRecurringTxs.any { it.note.equals(r.name, ignoreCase = true) }
            val postedForMonth = matchedTx || (viewYm <= curYm && (r.lastPostedYearMonth ?: -1) >= viewYm)
            val skippedForMonth = !postedForMonth && ("${r.id}:$viewYm" in prefs.skippedRecurringKeys)
            val clampedDue = min(r.dayOfMonth.coerceAtLeast(1), maxDayInView)
            val dueYmd = MoneyUtils.formatYmd(year, month, clampedDue)
            val dueDateStr = MoneyUtils.formatDueShortDate(dueYmd)
            val isDueOrOverdueNow = viewYm == curYm && clampedDue <= todayDay
            val pendingConfirmation = isDueOrOverdueNow && !postedForMonth && !skippedForMonth

            val (dueLabel, dueSoon) = when {
                postedForMonth -> "Paid · $dueDateStr" to false
                skippedForMonth -> "Skipped · $dueDateStr" to false
                pendingConfirmation -> (if (clampedDue == todayDay) "Due today · $dueDateStr" else "Overdue · $dueDateStr") to true
                viewYm == curYm -> {
                    val info = MoneyUtils.dueInfo(r.dayOfMonth)
                    "${info.label} · $dueDateStr" to (info.daysUntil <= 3)
                }
                else -> "Due $dueDateStr" to false
            }
            RecurringItemStatus(
                key = "rec_${r.id}",
                source = RecurringItemSource.MANUAL,
                name = r.name,
                amount = r.amount,
                category = r.category,
                dayOfMonth = r.dayOfMonth,
                subtitle = "${r.category} · $dueDateStr",
                entity = r,
                dueDateYmd = dueYmd,
                isPostedForMonth = postedForMonth,
                isSkippedForMonth = skippedForMonth,
                isPendingConfirmation = pendingConfirmation,
                dueLabel = dueLabel,
                isDueSoon = dueSoon
            )
        }

        // 2. Automatically included active Loan EMIs
        val loanStatuses = loans.mapNotNull { loan ->
            val paidTx = postedEmiTxs.firstOrNull { it.note.contains(loan.name, ignoreCase = true) }
            val emiPaidThisMonth = paidTx != null
            if (loan.emi <= 0.0 || (loan.outstanding <= 0.0 && !emiPaidThisMonth)) return@mapNotNull null

            val emiAmount = when {
                emiPaidThisMonth -> paidTx!!.amount
                loan.outstanding < loan.emi -> loan.outstanding
                else -> loan.emi
            }
            val dueDay = loan.dueDay.coerceIn(1, 31)
            val clampedDue = min(dueDay, maxDayInView)
            val dueYmd = MoneyUtils.formatYmd(year, month, clampedDue)
            val dueDateStr = MoneyUtils.formatDueShortDate(dueYmd)
            val isDueOrOverdueNow = viewYm == curYm && clampedDue <= todayDay
            val pendingConfirmation = isDueOrOverdueNow && !emiPaidThisMonth && loan.outstanding > 0.0

            val (dueLabel, dueSoon) = when {
                emiPaidThisMonth -> "Paid · $dueDateStr" to false
                pendingConfirmation -> (if (clampedDue == todayDay) "Due today · $dueDateStr" else "Overdue · $dueDateStr") to true
                viewYm == curYm -> {
                    val info = MoneyUtils.dueInfo(dueDay)
                    "${info.label} · $dueDateStr" to (info.daysUntil <= 3)
                }
                else -> "Due $dueDateStr" to false
            }
            RecurringItemStatus(
                key = "loan_${loan.id}",
                source = RecurringItemSource.LOAN_EMI,
                name = "${loan.name} EMI",
                amount = emiAmount,
                category = "Bills",
                dayOfMonth = dueDay,
                subtitle = "Loan EMI · $dueDateStr",
                loan = loan,
                dueDateYmd = dueYmd,
                isPostedForMonth = emiPaidThisMonth,
                isSkippedForMonth = false,
                isPendingConfirmation = pendingConfirmation,
                dueLabel = dueLabel,
                isDueSoon = dueSoon
            )
        }

        // 3. Automatically included Credit Card Outstanding dues
        val cardStatuses = cards.mapNotNull { card ->
            val paidCardAmount = postedCardPayTxs
                .filter { it.note.contains(card.name, ignoreCase = true) || it.tags.contains("card:${card.id}") }
                .sumOf { it.amount }
            val remainingDue = card.outstanding.coerceAtLeast(0.0)
            if (remainingDue <= 0.01 && paidCardAmount <= 0.01) return@mapNotNull null

            val isFullyPaid = remainingDue <= 0.01 && paidCardAmount > 0.01
            val displayAmount = if (isFullyPaid) paidCardAmount else remainingDue
            val dueDay = card.dueDay.coerceIn(1, 31)
            val clampedDue = min(dueDay, maxDayInView)
            val dueYmd = MoneyUtils.formatYmd(year, month, clampedDue)
            val dueDateStr = MoneyUtils.formatDueShortDate(dueYmd)
            val isDueOrOverdueNow = viewYm == curYm && clampedDue <= todayDay
            val pendingConfirmation = isDueOrOverdueNow && !isFullyPaid && remainingDue > 0.01

            val (dueLabel, dueSoon) = when {
                isFullyPaid -> "Paid · $dueDateStr" to false
                pendingConfirmation -> (if (clampedDue == todayDay) "Due today · $dueDateStr" else "Overdue · $dueDateStr") to true
                viewYm == curYm -> {
                    val info = MoneyUtils.dueInfo(dueDay)
                    "${info.label} · $dueDateStr" to (info.daysUntil <= 3)
                }
                else -> "Due $dueDateStr" to false
            }
            val last4Suffix = if (card.last4.isNotBlank()) " ••${card.last4}" else ""
            RecurringItemStatus(
                key = "card_${card.id}",
                source = RecurringItemSource.CREDIT_CARD,
                name = "${card.name}$last4Suffix Bill",
                amount = displayAmount,
                category = "Bills",
                dayOfMonth = dueDay,
                subtitle = "Card Due · $dueDateStr",
                card = card,
                dueDateYmd = dueYmd,
                isPostedForMonth = isFullyPaid,
                isSkippedForMonth = false,
                isPendingConfirmation = pendingConfirmation,
                dueLabel = dueLabel,
                isDueSoon = dueSoon
            )
        }

        // 4. Automatically included Insurance renewals due in the viewed month (or overdue / within 30 days on current month)
        val insuranceStatuses = insurances.mapNotNull { ins ->
            if (ins.premiumAmount <= 0.0 || ins.frequency.equals("One-Time", ignoreCase = true)) return@mapNotNull null
            val dueYmdRaw = ins.nextDueDate.trim().take(10)
            val paidInsTx = postedInsuranceTxs.firstOrNull {
                it.note.contains(ins.name, ignoreCase = true) || hasTag(it, "ins:${ins.id}")
            }
            val paidThisMonth = paidInsTx != null
            val daysUntil = InsuranceUtils.dueInfo(dueYmdRaw, ins.frequency).daysUntil
            val inViewedMonth = dueYmdRaw.startsWith(viewYmPrefix)
            val dueSoonOnCurrent = viewYm == curYm && daysUntil != null && daysUntil <= 30
            if (!inViewedMonth && !dueSoonOnCurrent && !paidThisMonth) return@mapNotNull null

            val effectiveDueYmd = if (dueYmdRaw.length == 10) dueYmdRaw else (paidInsTx?.date?.trim()?.take(10) ?: MoneyUtils.formatYmd(year, month, 1))
            val dueDateStr = MoneyUtils.formatDueShortDate(effectiveDueYmd)
            val dueDayNum = effectiveDueYmd.takeLast(2).toIntOrNull()?.coerceIn(1, 31) ?: 1
            val isOverdueOrToday = !paidThisMonth && daysUntil != null && daysUntil <= 0
            val (dueLabel, dueSoon) = when {
                paidThisMonth -> "Paid · $dueDateStr" to false
                isOverdueOrToday -> (if (daysUntil == 0) "Due today · $dueDateStr" else "Overdue · $dueDateStr") to true
                daysUntil != null -> "In ${daysUntil}d · $dueDateStr" to (daysUntil <= 15)
                else -> "Due $dueDateStr" to false
            }
            RecurringItemStatus(
                key = "ins_${ins.id}",
                source = RecurringItemSource.INSURANCE,
                name = "${ins.name} Renewal",
                amount = if (paidThisMonth) paidInsTx!!.amount else ins.premiumAmount,
                category = "Bills",
                dayOfMonth = dueDayNum,
                subtitle = "${ins.type} Insurance · $dueDateStr",
                insurance = ins,
                dueDateYmd = effectiveDueYmd,
                isPostedForMonth = paidThisMonth,
                isSkippedForMonth = false,
                isPendingConfirmation = isOverdueOrToday,
                dueLabel = dueLabel,
                isDueSoon = dueSoon
            )
        }

        // Unpaid items ALWAYS first (soonest/overdue due date first), then Paid, then Skipped
        val statuses = (manualStatuses + loanStatuses + cardStatuses + insuranceStatuses)
            .sortedWith(
                compareBy<RecurringItemStatus> {
                    when {
                        !it.isPostedForMonth && !it.isSkippedForMonth -> 0
                        it.isPostedForMonth -> 1
                        else -> 2
                    }
                }
                    .thenBy { it.dueDateYmd.ifBlank { "9999-99-99" } }
                    .thenBy { it.dayOfMonth }
                    .thenBy { it.source.ordinal }
            )

        // Non-recurring expenses: exclude items already accounted for inside recurring, EMI, insurance, transfers, or credit card outstandings
        val activeCardKeys = cardStatuses.mapNotNull { it.card?.id }.map { "c:$it" }.toSet()
        val nonRecurringSpent = monthItems.filter { tx ->
            val kind = FinancialAnalyticsEngine.classifyTransaction(tx)
            !tx.isIncome &&
                !hasTag(tx, "recurring") &&
                !hasTag(tx, "emi") &&
                !hasTag(tx, "card-payment") &&
                !hasTag(tx, "insurance") &&
                kind != TransactionKind.LOAN_EMI_REPAYMENT &&
                kind != TransactionKind.CREDIT_CARD_PAYMENT &&
                kind != TransactionKind.INSURANCE_PREMIUM &&
                kind != TransactionKind.INTERNAL_TRANSFER &&
                tx.paymentMode !in activeCardKeys
        }.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }

        val activeStatuses = statuses.filter { !it.isSkippedForMonth }
        val manualRecurringTotal = activeStatuses
            .filter { it.source == RecurringItemSource.MANUAL }
            .fold(0.0) { acc, s -> MoneyUtils.addMoney(acc, s.amount) }
        val loanEmiTotal = activeStatuses
            .filter { it.source == RecurringItemSource.LOAN_EMI }
            .fold(0.0) { acc, s -> MoneyUtils.addMoney(acc, s.amount) }
        val cardOutstandingTotal = activeStatuses
            .filter { it.source == RecurringItemSource.CREDIT_CARD }
            .fold(0.0) { acc, s -> MoneyUtils.addMoney(acc, s.amount) }
        val insuranceDueTotal = activeStatuses
            .filter { it.source == RecurringItemSource.INSURANCE }
            .fold(0.0) { acc, s -> MoneyUtils.addMoney(acc, s.amount) }
        val totalRecurring = MoneyUtils.addMoney(
            MoneyUtils.addMoney(manualRecurringTotal, loanEmiTotal),
            MoneyUtils.addMoney(cardOutstandingTotal, insuranceDueTotal)
        )

        val postedCount = statuses.count { it.isPostedForMonth }
        val pendingCount = statuses.count { it.isPendingConfirmation }
        val skippedCount = statuses.count { it.isSkippedForMonth }
        val postedAmount = statuses.filter { it.isPostedForMonth }.fold(0.0) { acc, s -> MoneyUtils.addMoney(acc, s.amount) }
        val upcomingAmount = MoneyUtils.subMoney(totalRecurring, postedAmount).coerceAtLeast(0.0)
        val liquidInHand = accounts.fold(0.0) { acc, a -> MoneyUtils.addMoney(acc, a.balance) }
        val recurringDeductedFromAccounts = postedAmount
        val inHandDeduction = upcomingAmount
        val inHandAfterRecurring = MoneyUtils.subMoney(liquidInHand, inHandDeduction)

        val hasMonthlyBase: Boolean
        val unspentBaseLabel: String
        val unspentBaseAmount: Double
        val unspentAfterRecurring: Double
        when {
            monthIncome > 0.0 -> {
                hasMonthlyBase = true
                unspentBaseLabel = "Month income"
                unspentBaseAmount = monthIncome
                unspentAfterRecurring = monthIncome - nonRecurringSpent - totalRecurring
            }
            prefs.monthlyBudget > 0.0 -> {
                hasMonthlyBase = true
                unspentBaseLabel = "Monthly budget"
                unspentBaseAmount = prefs.monthlyBudget
                unspentAfterRecurring = prefs.monthlyBudget - nonRecurringSpent - totalRecurring
            }
            else -> {
                hasMonthlyBase = false
                unspentBaseLabel = "In-hand balance"
                unspentBaseAmount = liquidInHand
                unspentAfterRecurring = inHandAfterRecurring
            }
        }

        val totalDays = maxDayInView
        val remainingDays = if (viewYm == curYm) {
            (totalDays - todayDay + 1).coerceAtLeast(1)
        } else {
            totalDays
        }

        return RecurringMonthSummary(
            items = statuses,
            totalRecurring = totalRecurring,
            manualRecurringTotal = manualRecurringTotal,
            loanEmiTotal = loanEmiTotal,
            cardOutstandingTotal = cardOutstandingTotal,
            insuranceDueTotal = insuranceDueTotal,
            postedCount = postedCount,
            pendingCount = pendingCount,
            skippedCount = skippedCount,
            postedAmount = postedAmount,
            upcomingAmount = upcomingAmount,
            nonRecurringSpent = nonRecurringSpent,
            monthIncome = monthIncome,
            monthlyBudget = prefs.monthlyBudget,
            liquidInHand = liquidInHand,
            recurringDeductedFromAccounts = recurringDeductedFromAccounts,
            unspentAfterRecurring = unspentAfterRecurring,
            unspentBaseLabel = unspentBaseLabel,
            unspentBaseAmount = unspentBaseAmount,
            hasMonthlyBase = hasMonthlyBase,
            inHandAfterRecurring = inHandAfterRecurring,
            inHandRecurringDeduction = inHandDeduction,
            remainingDaysInMonth = remainingDays
        )
    }
}

class ExpenseViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ExpenseDatabase.getInstance(application)
    private val prefsRepo = PreferencesRepository(application)
    private val repo = ExpenseRepository(db.expenseDao(), prefsRepo, db)
    private val vaultRepo = VaultRepository(db.vaultDao(), db)

    private val _selectedTab = MutableStateFlow(MainTab.SPEND)
    private val _viewYearMonth = MutableStateFlow(MoneyUtils.currentYearMonth())
    private val _searchQuery = MutableStateFlow("")
    private val _filterCategory = MutableStateFlow("")
    private val _tagFilterState = MutableStateFlow(Triple("", "", ""))
    private val _isLocked = MutableStateFlow(false)
    private val _pinError = MutableStateFlow("")
    private val _isInitialized = MutableStateFlow(false)
    private val _dismissedDuplicateKeys = MutableStateFlow<Set<String>>(emptySet())
    private val _dataHealthUndoStack = MutableStateFlow<List<DataHealthUndoRecord>>(emptyList())

    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    private val _isCheckingUpdate = MutableStateFlow(false)
    private val _updateStatusMsg = MutableStateFlow("")
    private val _updateBannerDismissed = MutableStateFlow(false)
    private val _isSyncingDrive = MutableStateFlow(false)
    private val _pendingEncryptedDrivePayload = MutableStateFlow<String?>(null)

    private val _updateInstallState = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
    val updateInstallState: StateFlow<UpdateInstallState> = _updateInstallState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _deletedTxForUndo = MutableSharedFlow<TransactionEntity>(extraBufferCapacity = 4)
    val deletedTxForUndo: SharedFlow<TransactionEntity> = _deletedTxForUndo.asSharedFlow()

    private val _deletedBatchForUndo = MutableSharedFlow<List<TransactionEntity>>(extraBufferCapacity = 4)
    val deletedBatchForUndo: SharedFlow<List<TransactionEntity>> = _deletedBatchForUndo.asSharedFlow()

    private var initialPinChecked = false
    private var backgroundedAtMs: Long = 0L
    @Volatile
    private var suppressNextAutoSync = false

    private data class DbBundle(
        val transactions: List<TransactionEntity>,
        val categories: List<CategoryEntity>,
        val accounts: List<AccountEntity>,
        val loans: List<LoanEntity>,
        val cards: List<CreditCardEntity>,
        val transfers: List<TransferEntity>,
        val ious: List<IouEntity>,
        val goals: List<SavingsGoalEntity>,
        val recurring: List<RecurringEntity>,
        val rules: List<CategoryRuleEntity>,
        val insurances: List<InsuranceEntity>,
        val reconciliations: List<AccountReconciliationEntity>,
        val netWorthSnapshots: List<NetWorthSnapshotEntity>,
        val assets: List<AssetEntity>,
        val loanRateChanges: List<LoanRateChangeEntity>,
        val splitGroups: List<SplitGroupEntity>,
        val splitExpenses: List<SplitExpenseEntity>,
        val splitShares: List<SplitShareEntity>,
        val importProfiles: List<ImportProfileEntity>,
        val importBatches: List<ImportBatchEntity>
    )

    private val extraBundleFlow: Flow<Array<Any>> = combine(
        repo.splitGroups, repo.splitExpenses, repo.splitShares, repo.importProfiles, repo.importBatches
    ) { sg, se, ss, ip, ib ->
        arrayOf(sg, se, ss, ip, ib)
    }

    private val dbBundleFlow: Flow<DbBundle> = combine(
        combine(repo.transactions, repo.categories, repo.accounts, repo.loans, repo.cards) { tx, cat, acc, ln, crd ->
            arrayOf(tx, cat, acc, ln, crd)
        },
        combine(repo.transfers, repo.ious, repo.goals, repo.recurring, repo.rules) { tr, iou, gl, rec, rl ->
            arrayOf(tr, iou, gl, rec, rl)
        },
        combine(repo.insurances, repo.reconciliations, repo.netWorthSnapshots, repo.assets, repo.loanRateChanges) { ins, recon, nw, ast, lrc ->
            arrayOf(ins, recon, nw, ast, lrc)
        },
        extraBundleFlow
    ) { first, second, third, extra ->
        @Suppress("UNCHECKED_CAST")
        DbBundle(
            transactions = first[0] as List<TransactionEntity>,
            categories = first[1] as List<CategoryEntity>,
            accounts = first[2] as List<AccountEntity>,
            loans = first[3] as List<LoanEntity>,
            cards = first[4] as List<CreditCardEntity>,
            transfers = second[0] as List<TransferEntity>,
            ious = second[1] as List<IouEntity>,
            goals = second[2] as List<SavingsGoalEntity>,
            recurring = second[3] as List<RecurringEntity>,
            rules = second[4] as List<CategoryRuleEntity>,
            insurances = third[0] as List<InsuranceEntity>,
            reconciliations = third[1] as List<AccountReconciliationEntity>,
            netWorthSnapshots = third[2] as List<NetWorthSnapshotEntity>,
            assets = third[3] as List<AssetEntity>,
            loanRateChanges = third[4] as List<LoanRateChangeEntity>,
            splitGroups = extra[0] as List<SplitGroupEntity>,
            splitExpenses = extra[1] as List<SplitExpenseEntity>,
            splitShares = extra[2] as List<SplitShareEntity>,
            importProfiles = extra[3] as List<ImportProfileEntity>,
            importBatches = extra[4] as List<ImportBatchEntity>
        )
    }

    private data class UiLocalBundle(
        val tab: MainTab,
        val ym: Pair<Int, Int>,
        val query: String,
        val filterCat: String,
        val tagTriple: Triple<String, String, String>,
        val locked: Boolean,
        val pinErr: String,
        val initialized: Boolean
    )

    private val uiLocalFlow: Flow<UiLocalBundle> = combine(
        combine(_selectedTab, _viewYearMonth, _searchQuery, _filterCategory) { t, ym, q, fc ->
            arrayOf(t, ym, q, fc)
        },
        combine(_tagFilterState, _isLocked, _pinError, _isInitialized) { tf, lk, pe, init ->
            arrayOf(tf, lk, pe, init)
        }
    ) { a, b ->
        @Suppress("UNCHECKED_CAST")
        UiLocalBundle(
            tab = a[0] as MainTab,
            ym = a[1] as Pair<Int, Int>,
            query = a[2] as String,
            filterCat = a[3] as String,
            tagTriple = b[0] as Triple<String, String, String>,
            locked = b[1] as Boolean,
            pinErr = b[2] as String,
            initialized = b[3] as Boolean
        )
    }

    private data class SyncUpdateBundle(
        val updateInfo: AppUpdateInfo?,
        val isCheckingUpdate: Boolean,
        val updateStatusMsg: String,
        val updateBannerDismissed: Boolean,
        val isSyncingDrive: Boolean,
        val pendingEncryptedDrivePayload: String?
    )

    private val syncUpdateFlow: Flow<SyncUpdateBundle> = combine(
        combine(_updateInfo, _isCheckingUpdate, _updateStatusMsg) { u, c, m ->
            Triple(u, c, m)
        },
        combine(_updateBannerDismissed, _isSyncingDrive, _pendingEncryptedDrivePayload) { d, s, p ->
            SyncUpdateBundle(null, false, "", d, s, p)
        }
    ) { a, b ->
        b.copy(
            updateInfo = a.first,
            isCheckingUpdate = a.second,
            updateStatusMsg = a.third
        )
    }

    private data class VaultNetWorthBundle(
        val banks: List<VaultBankAccount>,
        val investments: List<VaultInvestment>,
        val assets: List<VaultAsset>,
        val liabilities: List<VaultLiability>,
        val dismissedDupKeys: Set<String>,
        val undoStack: List<DataHealthUndoRecord>
    )

    private val vaultNetWorthFlow: Flow<VaultNetWorthBundle> = combine(
        vaultRepo.bankAccountsFlow,
        vaultRepo.investmentsFlow,
        vaultRepo.assetsFlow,
        vaultRepo.liabilitiesFlow,
        combine(_dismissedDuplicateKeys, _dataHealthUndoStack) { dd, undo -> dd to undo }
    ) { vb, vi, va, vl, healthPair ->
        VaultNetWorthBundle(vb, vi, va, vl, healthPair.first, healthPair.second)
    }

    val uiState: StateFlow<ExpenseUiState> = combine(
        dbBundleFlow,
        repo.preferences,
        uiLocalFlow,
        syncUpdateFlow,
        vaultNetWorthFlow
    ) { db, prefs, local, su, vn ->
        val nwBreakdown = FinancialAnalyticsEngine.computeNetWorth(
            accounts = db.accounts,
            goals = db.goals,
            ious = db.ious,
            loans = db.loans,
            cards = db.cards,
            vaultBanks = vn.banks,
            vaultInvestments = vn.investments,
            vaultAssets = vn.assets,
            vaultLiabilities = vn.liabilities,
            assets = db.assets
        )
        ExpenseUiState(
            selectedTab = local.tab,
            viewYear = local.ym.first,
            viewMonth = local.ym.second,
            searchQuery = local.query,
            filterCategory = local.filterCat,
            tagFilter = local.tagTriple.first,
            tagFromDate = local.tagTriple.second,
            tagToDate = local.tagTriple.third,
            transactions = db.transactions,
            categories = db.categories.ifEmpty { MoneyUtils.DEFAULT_CATEGORIES },
            accounts = db.accounts,
            loans = db.loans,
            cards = db.cards,
            transfers = db.transfers,
            ious = db.ious,
            goals = db.goals,
            recurring = db.recurring,
            rules = db.rules,
            insurances = db.insurances,
            reconciliations = db.reconciliations,
            netWorthSnapshots = db.netWorthSnapshots,
            assets = db.assets,
            loanRateChanges = db.loanRateChanges,
            splitGroups = db.splitGroups,
            splitExpenses = db.splitExpenses,
            splitShares = db.splitShares,
            importProfiles = db.importProfiles,
            importBatches = db.importBatches,
            prefs = prefs,
            isLocked = local.locked,
            pinError = local.pinErr,
            isInitialized = local.initialized,
            updateInfo = su.updateInfo,
            isCheckingUpdate = su.isCheckingUpdate,
            updateStatusMsg = su.updateStatusMsg,
            updateBannerDismissed = su.updateBannerDismissed,
            isSyncingDrive = su.isSyncingDrive,
            pendingEncryptedDrivePayload = su.pendingEncryptedDrivePayload,
            vaultBanks = vn.banks,
            vaultInvestments = vn.investments,
            vaultAssets = vn.assets,
            vaultLiabilities = vn.liabilities,
            netWorthBreakdown = nwBreakdown,
            dismissedDuplicateKeys = vn.dismissedDupKeys,
            dataHealthUndoStack = vn.undoStack
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ExpenseUiState()
    )

    init {
        viewModelScope.launch {
            repo.initializeAndRunRecurring()
            val prefs = prefsRepo.getSnapshot()
            if (!initialPinChecked) {
                initialPinChecked = true
                if (!prefs.pinHash.isNullOrEmpty()) {
                    _isLocked.value = true
                }
            }
            _isInitialized.value = true
            TodaySpendWidgetProvider.updateAllWidgets(getApplication())
            if (prefs.recurringRemindersEnabled) {
                RecurringReminderManager.scheduleNextDailyCheck(
                    getApplication(),
                    prefs.recurringReminderHour,
                    prefs.exactAlarmPreferred
                )
                RecurringReminderManager.checkAndNotifyDueRecurring(getApplication())
            }
            val autoTrigger = DataHealthEngine.shouldRunAutoHealthCheck(
                lastCheckedAtMs = prefs.lastDataHealthCheckAtMs,
                lastDbVersion = prefs.lastDataHealthDbVersion,
                currentDbVersion = ExpenseDatabase.SCHEMA_VERSION
            )
            if (autoTrigger != null) {
                runCatching { repo.runDataHealthAudit(autoTrigger) }
            }
        }
        startAutoDriveSyncObserver()
        startWidgetRefreshObserver()
        startMonthlyNetWorthSnapshotObserver()
        observeInstallEvents()
    }

    @OptIn(FlowPreview::class)
    private fun startMonthlyNetWorthSnapshotObserver() {
        viewModelScope.launch {
            uiState
                .filter { it.isInitialized }
                .map { it.netWorthBreakdown }
                .distinctUntilChanged()
                .debounce(1500L)
                .collect {
                    val s = uiState.value
                    if (s.accounts.isNotEmpty() || s.assets.isNotEmpty() || s.loans.isNotEmpty() || s.cards.isNotEmpty() || s.vaultAssets.isNotEmpty()) {
                        runCatching {
                            repo.recordNetWorthSnapshot(
                                dateYmd = MoneyUtils.todayYmd(),
                                vaultBanks = s.vaultBanks,
                                vaultInvestments = s.vaultInvestments,
                                vaultAssets = s.vaultAssets,
                                vaultLiabilities = s.vaultLiabilities
                            )
                        }
                    }
                }
        }
    }

    private fun observeInstallEvents() {
        viewModelScope.launch {
            UpdateInstallReceiver.installEvents.collect { evt ->
                if (evt.status == android.content.pm.PackageInstaller.STATUS_SUCCESS) {
                    _updateInstallState.value = UpdateInstallState.Succeeded
                    showToast("Update installed!")
                } else {
                    val lastApkPath = when (val cur = _updateInstallState.value) {
                        is UpdateInstallState.NeedsInstallPermission -> cur.apkPath
                        is UpdateInstallState.Failed -> cur.apkPath
                        else -> File(getApplication<Application>().cacheDir, "updates")
                            .listFiles()
                            ?.maxByOrNull { it.lastModified() }
                            ?.absolutePath
                    }
                    _updateInstallState.value = UpdateInstallState.Failed(
                        title = evt.statusName,
                        message = evt.friendlyMessage,
                        rawReason = evt.rawMessage,
                        apkPath = lastApkPath
                    )
                }
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun startWidgetRefreshObserver() {
        viewModelScope.launch {
            combine(
                dbBundleFlow,
                repo.preferences.map {
                    listOf(it.hideBalances, it.currency, it.monthlyBudget, it.skippedRecurringKeys)
                }
            ) { db, p ->
                db to p
            }
                .drop(1)
                .debounce(150L)
                .collect {
                    TodaySpendWidgetProvider.updateAllWidgets(getApplication())
                }
        }
    }

    @OptIn(FlowPreview::class)
    private fun startAutoDriveSyncObserver() {
        viewModelScope.launch {
            dbBundleFlow
                .drop(1)
                .debounce(2500L)
                .collect {
                    if (!_isInitialized.value) return@collect
                    if (suppressNextAutoSync) {
                        suppressNextAutoSync = false
                        return@collect
                    }
                    val snap = prefsRepo.getSnapshot()
                    if (snap.dbEncryptionEnabled) {
                        runCatching {
                            val json = repo.exportBackupJson()
                            val status = com.example.domain.DatabaseEncryptionManager.sealLedgerSnapshot(getApplication(), json)
                            prefsRepo.setDbEncryptionState(true, status.lastSealedAtMs)
                        }
                    }
                    if (snap.autoDriveSync && snap.driveSyncUri.isNotBlank()) {
                        syncToDriveNow(silent = true)
                    }
                }
        }
    }

    fun showToast(message: String) {
        _toastEvents.tryEmit(message)
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun prevMonth() {
        val (y, m) = _viewYearMonth.value
        _viewYearMonth.value = if (m == 0) (y - 1) to 11 else y to (m - 1)
    }

    fun nextMonth() {
        val (y, m) = _viewYearMonth.value
        _viewYearMonth.value = if (m == 11) (y + 1) to 0 else y to (m + 1)
    }

    fun setMonth(year: Int, monthZeroBased: Int) {
        _viewYearMonth.value = year to monthZeroBased
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleCategoryFilter(category: String) {
        _filterCategory.value = if (_filterCategory.value == category) "" else category
    }

    fun clearCategoryFilter() {
        _filterCategory.value = ""
    }

    fun setTagFilter(tag: String, fromDate: String, toDate: String) {
        _tagFilterState.value = Triple(tag, fromDate, toDate)
    }

    // Lifecycle PIN auto-lock (60s in background)
    fun onAppBackgrounded() {
        backgroundedAtMs = System.currentTimeMillis()
    }

    fun onAppForegrounded() {
        val pinHash = uiState.value.prefs.pinHash
        if (!pinHash.isNullOrEmpty() && backgroundedAtMs > 0 && System.currentTimeMillis() - backgroundedAtMs > 60_000L) {
            _isLocked.value = true
            _pinError.value = ""
        }
    }

    fun verifyPin(pin: String) {
        val prefs = uiState.value.prefs
        val expected = prefs.pinHash ?: return
        val now = System.currentTimeMillis()
        if (prefs.pinLockoutUntilMs > now) {
            val remainingSec = ((prefs.pinLockoutUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
            _pinError.value = "Too many attempts. Try again in ${remainingSec}s."
            return
        }
        val result = SecurityUtils.verifyPin(pin, expected)
        if (result.matched) {
            _isLocked.value = false
            _pinError.value = ""
            viewModelScope.launch {
                if (result.needsMigration) {
                    // Transparently migrate legacy SHA-256 hash to salted PBKDF2-HMAC-SHA256
                    repo.setPinHash(SecurityUtils.hashPin(pin))
                } else if (prefs.pinFailedAttempts > 0 || prefs.pinLockoutUntilMs > 0L) {
                    repo.setPinLockoutState(0, 0L)
                }
            }
        } else {
            val nextFailures = prefs.pinFailedAttempts + 1
            val lockoutMs = SecurityUtils.computePinLockoutDurationMs(nextFailures)
            val lockoutUntil = if (lockoutMs > 0L) now + lockoutMs else 0L
            _pinError.value = if (lockoutMs > 0L) {
                val secs = lockoutMs / 1000L
                "Wrong PIN. Locked for ${secs}s after $nextFailures failed attempts."
            } else {
                val left = (5 - nextFailures).coerceAtLeast(1)
                "Wrong PIN ($left attempt${if (left == 1) "" else "s"} before temporary cooldown)"
            }
            viewModelScope.launch {
                repo.setPinLockoutState(nextFailures, lockoutUntil)
            }
        }
    }

    fun unlockWithBiometric() {
        _isLocked.value = false
        _pinError.value = ""
        viewModelScope.launch {
            repo.setPinLockoutState(0, 0L)
        }
    }

    /**
     * Safe PIN recovery workflow so a user who forgets their app PIN is never permanently locked out
     * of their financial records. Clears the app PIN without deleting any transactions or vault data.
     */
    fun resetPinFromRecovery() {
        viewModelScope.launch {
            repo.setPinHash(null)
            _isLocked.value = false
            _pinError.value = ""
            showToast("App PIN reset. You can set a new PIN anytime in More → Security.")
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setBiometricEnabled(enabled)
            showToast(if (enabled) "Biometric unlock enabled" else "Biometric unlock disabled")
        }
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setFlagSecureEnabled(enabled)
            showToast(
                if (enabled) "Screen capture protection enabled"
                else "Screen capture protection disabled"
            )
        }
    }

    fun setDbEncryptionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val res = runCatching {
                repo.setDbEncryptionEnabledWithRollback(getApplication(), enabled)
            }
            res.onSuccess {
                showToast(
                    if (enabled) "Database sealed at rest with AES-256 Keystore"
                    else "At-rest ledger seal removed safely"
                )
            }.onFailure { err ->
                showToast(err.message ?: "Could not toggle database encryption")
            }
        }
    }

    fun updatePin(newPin: String) {
        viewModelScope.launch {
            if (newPin.isBlank()) {
                repo.setPinHash(null)
                _isLocked.value = false
                showToast("PIN removed")
            } else {
                repo.setPinHash(SecurityUtils.hashPin(newPin))
                showToast("PIN set")
            }
        }
    }

    // Transactions
    fun saveTransaction(tx: TransactionEntity, existing: TransactionEntity?) {
        viewModelScope.launch {
            repo.saveTransaction(tx, existing)
            val parts = tx.date.split("-")
            if (parts.size == 3) {
                val y = parts[0].toIntOrNull()
                val m = parts[1].toIntOrNull()?.minus(1)
                if (y != null && m != null && m in 0..11) {
                    _viewYearMonth.value = y to m
                }
            }
        }
    }

    fun quickRepeatTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            val copy = tx.copy(
                id = com.example.domain.IdGenerator.nextId(),
                date = MoneyUtils.todayYmd()
            )
            repo.saveTransaction(copy, null)
            showToast("Added ${tx.note}")
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            repo.deleteTransaction(tx)
            _deletedTxForUndo.tryEmit(tx)
        }
    }

    fun undoDeleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            repo.restoreTransaction(tx)
            showToast("Restored ${tx.note.ifBlank { tx.category }}")
        }
    }

    fun duplicateTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            val copy = tx.copy(
                id = com.example.domain.IdGenerator.nextId(),
                date = MoneyUtils.todayYmd()
            )
            repo.saveTransaction(copy, null)
            showToast("Duplicated ${tx.note.ifBlank { tx.category }}")
        }
    }

    fun deleteTransactionsBatch(txs: List<TransactionEntity>) {
        if (txs.isEmpty()) return
        viewModelScope.launch {
            repo.deleteTransactionsBatch(txs)
            _deletedBatchForUndo.tryEmit(txs)
        }
    }

    fun undoDeleteTransactionsBatch(txs: List<TransactionEntity>) {
        if (txs.isEmpty()) return
        viewModelScope.launch {
            repo.restoreTransactionsBatch(txs)
            showToast("Restored ${txs.size} transactions")
        }
    }

    fun duplicateTransactionsBatch(txs: List<TransactionEntity>) {
        if (txs.isEmpty()) return
        viewModelScope.launch {
            val today = MoneyUtils.todayYmd()
            txs.forEach { tx ->
                val copy = tx.copy(id = com.example.domain.IdGenerator.nextId(), date = today)
                repo.saveTransaction(copy, null)
            }
            showToast("Duplicated ${txs.size} ${if (txs.size == 1) "transaction" else "transactions"}")
        }
    }

    fun saveSplit(note: String, date: String, paymentMode: String, parts: List<Pair<String, Double>>) {
        viewModelScope.launch {
            repo.recordSplit(note, date, paymentMode, parts)
            showToast("Split into ${parts.size} entries")
        }
    }

    fun importCsvText(csvContent: String) {
        val (parsed, error) = MoneyUtils.parseCsv(csvContent, uiState.value.rules)
        if (error != null) {
            showToast(error)
            return
        }
        viewModelScope.launch {
            val count = repo.addImportedTransactions(parsed)
            showToast("Imported $count of ${parsed.size} rows")
        }
    }

    fun saveImportProfile(profile: ImportProfileEntity) {
        viewModelScope.launch {
            repo.saveImportProfile(profile)
            showToast("Saved import profile: ${profile.name}")
        }
    }

    fun deleteImportProfile(id: Long) {
        viewModelScope.launch {
            repo.deleteImportProfile(id)
            showToast("Import profile removed")
        }
    }

    fun commitStatementImportBatch(
        candidates: List<com.example.domain.StatementRowCandidate>,
        accountKey: String,
        profileName: String,
        sourceType: String,
        fileName: String,
        applyToAccountBalance: Boolean,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val batch = repo.commitImportBatch(
                candidates = candidates,
                accountKey = accountKey,
                profileName = profileName,
                sourceType = sourceType,
                fileName = fileName,
                applyToAccountBalance = applyToAccountBalance
            )
            if (batch != null) {
                showToast("Imported ${batch.rowCount} transaction(s)")
                onDone()
            } else {
                showToast("Select at least one row to import")
            }
        }
    }

    fun undoImportBatch(batchId: Long) {
        viewModelScope.launch {
            val count = repo.undoImportBatch(batchId)
            showToast("Undid import ($count transaction(s) removed)")
        }
    }

    // Budget & Appearance
    fun saveBudgetAndCurrency(budget: Double, currency: String) {
        viewModelScope.launch { repo.setBudgetAndCurrency(budget, currency) }
    }

    fun setPalette(key: String) {
        viewModelScope.launch {
            if (key == "oled" && uiState.value.prefs.themeMode == "light") {
                showToast("Midnight OLED is available in Dark or System mode")
                return@launch
            }
            repo.setPalette(key)
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            if (mode == "light" && uiState.value.prefs.paletteKey == "oled") {
                repo.setPalette("espresso")
            }
            repo.setThemeMode(mode)
        }
    }

    fun toggleHideBalances() {
        viewModelScope.launch { repo.setHideBalances(!uiState.value.prefs.hideBalances) }
    }

    // Accounts & Transfers
    fun saveAccount(existingId: Long?, name: String, balance: Double) {
        viewModelScope.launch {
            repo.saveAccount(AccountEntity(existingId ?: com.example.domain.IdGenerator.nextId(), name, balance))
        }
    }

    fun updateAccountBalances(updatedAccounts: List<AccountEntity>) {
        viewModelScope.launch {
            val currentMap = uiState.value.accounts.associateBy { it.id }
            val reconEntries = updatedAccounts.map { updated ->
                val old = currentMap[updated.id] ?: updated
                Triple(old, updated.balance, "Quick balance reconciliation")
            }
            repo.reconcileAccountsBatch(reconEntries)
            showToast("Balances reconciled & logged")
        }
    }

    fun reclassifyTransaction(
        tx: TransactionEntity,
        newKind: TransactionKind,
        newCategory: String? = null
    ) {
        viewModelScope.launch {
            repo.reclassifyTransaction(tx, newKind, newCategory)
            showToast("Updated as ${newKind.label}")
        }
    }

    fun confirmAutoClassification(tx: TransactionEntity, detectedKind: TransactionKind) {
        viewModelScope.launch {
            repo.reclassifyTransaction(tx, detectedKind, null)
            showToast("Confirmed as ${detectedKind.label}")
        }
    }

    fun linkTransactionToLoan(tx: TransactionEntity, loan: LoanEntity, adjustLoanBalance: Boolean) {
        viewModelScope.launch {
            repo.linkTransactionToLoan(tx, loan, adjustLoanBalance)
            showToast("Linked to ${loan.name}")
        }
    }

    fun linkTransactionToCard(tx: TransactionEntity, card: CreditCardEntity, adjustCardBalance: Boolean) {
        viewModelScope.launch {
            repo.linkTransactionToCard(tx, card, adjustCardBalance)
            showToast("Linked to ${card.name}")
        }
    }

    fun enterEmiStatementInterest(tx: TransactionEntity, statementInterest: Double) {
        val netAmt = kotlin.math.max(0.0, MoneyUtils.subMoney(tx.amount, tx.chargesPart))
        val safeInterest = MoneyUtils.round2(statementInterest)
        if (safeInterest < 0.0 || safeInterest > netAmt) {
            showToast("Interest must be between 0 and EMI amount")
            return
        }
        val principal = MoneyUtils.subMoney(netAmt, safeInterest)
        val matchedLoan = uiState.value.loans.firstOrNull {
            FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags) == it.id
        } ?: FinancialAnalyticsEngine.findBestMatchingLoan(tx, uiState.value.loans)
        viewModelScope.launch {
            repo.updateTransactionEmiSplit(
                tx = tx,
                interestPart = safeInterest,
                principalPart = principal,
                isEstimated = false,
                matchedLoan = matchedLoan
            )
            showToast("EMI split saved from statement")
        }
    }

    fun estimateEmiInterestFromLoan(tx: TransactionEntity, explicitLoan: LoanEntity? = null) {
        val loans = uiState.value.loans
        val loanIdFromTag = FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags)
        val loan = explicitLoan
            ?: loans.firstOrNull { loanIdFromTag != null && it.id == loanIdFromTag }
            ?: FinancialAnalyticsEngine.findBestMatchingLoan(tx, loans)
            ?: if (loans.size == 1) loans.first() else null
        if (loan == null) {
            showToast("Add or select a loan first to estimate from its rate")
            return
        }
        val est = FinancialAnalyticsEngine.estimateLoanEmiSplitAtDate(
            tx = tx,
            loan = loan,
            allTransactions = uiState.value.transactions
        )
        viewModelScope.launch {
            repo.updateTransactionEmiSplit(
                tx = tx,
                interestPart = est.interest,
                principalPart = est.principal,
                isEstimated = true,
                matchedLoan = loan,
                balBefore = est.outstandingBefore,
                balAfter = est.outstandingAfter,
                rate = loan.interestRate
            )
            showToast("Estimated from ${loan.name} (${loan.interestRate}% p.a.)")
        }
    }

    fun clearEmiInterestSplit(tx: TransactionEntity) {
        viewModelScope.launch {
            repo.clearTransactionEmiSplit(tx)
            showToast("EMI split cleared")
        }
    }

    fun dismissDuplicateGroup(groupKey: String) {
        _dismissedDuplicateKeys.value = _dismissedDuplicateKeys.value + groupKey
        viewModelScope.launch {
            prefsRepo.dismissDataHealthKey("dup_$groupKey")
        }
        showToast("Marked entries as intentional — kept both")
    }

    fun runDataHealthCheckNow() {
        viewModelScope.launch {
            val report = repo.runDataHealthAudit("Manual check")
            showToast(
                if (report.isHealthy) "Data Health clean (${report.invariantsPassed}/${report.invariantsChecked} checks passed)"
                else "Data Health found ${report.issueCount} item(s) to review"
            )
        }
    }

    fun applyDataHealthFix(finding: DataHealthFinding) {
        viewModelScope.launch {
            val undoRecord = repo.applyDataHealthFix(finding)
            if (undoRecord != null) {
                _dataHealthUndoStack.value = (_dataHealthUndoStack.value + undoRecord).takeLast(10)
                repo.runDataHealthAudit("Post-fix verification")
                showToast("Applied: ${undoRecord.description} (Undo available)")
            } else {
                showToast("No changes applied")
            }
        }
    }

    fun undoLastDataHealthFix() {
        val stack = _dataHealthUndoStack.value
        val latest = stack.lastOrNull() ?: return
        viewModelScope.launch {
            val ok = repo.undoDataHealthFix(latest)
            if (ok) {
                _dataHealthUndoStack.value = stack.dropLast(1)
                repo.runDataHealthAudit("Undo fix")
                showToast("Undid: ${latest.description}")
            } else {
                showToast("Could not undo fix")
            }
        }
    }

    fun dismissDataHealthFinding(findingId: String) {
        viewModelScope.launch {
            prefsRepo.dismissDataHealthKey(findingId)
            showToast("Dismissed finding")
        }
    }

    fun recordNetWorthSnapshot() {
        viewModelScope.launch {
            val s = uiState.value
            repo.recordNetWorthSnapshot(
                dateYmd = MoneyUtils.todayYmd(),
                vaultBanks = s.vaultBanks,
                vaultInvestments = s.vaultInvestments,
                vaultAssets = s.vaultAssets,
                vaultLiabilities = s.vaultLiabilities
            )
            showToast("Net worth snapshot saved")
        }
    }

    fun verifyEncryptedBackup(
        payload: String,
        passphrase: String,
        onResult: (Result<BackupPreviewSummary>) -> Unit
    ) {
        viewModelScope.launch {
            val res = runCatching { repo.verifyEncryptedBackup(payload, passphrase) }
            onResult(res)
        }
    }

    fun recordTransfer(fromKey: String, toKey: String, amount: Double, date: String) {
        if (amount <= 0.0 || fromKey.isBlank() || toKey.isBlank() || fromKey == toKey) {
            showToast("Choose two different accounts and a positive amount")
            return
        }
        viewModelScope.launch {
            repo.recordTransfer(fromKey, toKey, amount, date)
            showToast("Transfer recorded")
        }
    }

    fun editTransfer(existing: TransferEntity, fromKey: String, toKey: String, amount: Double, date: String) {
        if (amount <= 0.0 || fromKey.isBlank() || toKey.isBlank() || fromKey == toKey) {
            showToast("Choose two different accounts and a positive amount")
            return
        }
        viewModelScope.launch {
            repo.editTransfer(existing, fromKey, toKey, amount, date)
            showToast("Transfer updated")
        }
    }

    fun deleteTransfer(transfer: TransferEntity) {
        viewModelScope.launch { repo.deleteTransfer(transfer) }
    }

    // Assets
    fun saveAsset(asset: AssetEntity) {
        viewModelScope.launch {
            repo.saveAsset(asset)
            showToast("Asset saved")
        }
    }

    fun deleteAsset(id: Long) {
        viewModelScope.launch {
            repo.deleteAsset(id)
            showToast("Asset removed")
        }
    }

    // Loans & Credit Cards
    fun saveLoan(loan: LoanEntity) {
        viewModelScope.launch { repo.saveLoan(loan) }
    }

    fun deleteLoan(id: Long) {
        viewModelScope.launch { repo.deleteLoan(id) }
    }

    fun saveLoanRateChange(loanId: Long, effectiveDateYmd: String, newRatePct: Double, note: String = "") {
        if (newRatePct < 0.0) {
            showToast("Interest rate cannot be negative")
            return
        }
        viewModelScope.launch {
            repo.saveLoanRateChange(
                LoanRateChangeEntity(
                    id = com.example.domain.IdGenerator.nextId(),
                    loanId = loanId,
                    effectiveDateYmd = effectiveDateYmd,
                    newAnnualRatePct = newRatePct,
                    note = note
                )
            )
            showToast("Floating rate change saved; future schedule updated")
        }
    }

    fun deleteLoanRateChange(id: Long) {
        viewModelScope.launch {
            repo.deleteLoanRateChange(id)
            showToast("Rate change removed")
        }
    }

    fun payLoanEmi(
        loan: LoanEntity,
        emiAmount: Double,
        extraPrepayment: Double,
        date: String,
        paidFromAccountKey: String = ""
    ) {
        payLoanEmiDetailed(
            loan = loan,
            emiAmount = emiAmount,
            extraPrepayment = extraPrepayment,
            date = date,
            paidFromAccountKey = paidFromAccountKey,
            otherCharges = 0.0,
            insurancePremium = 0.0,
            manualInterestAmount = null
        )
    }

    fun payLoanEmiDetailed(
        loan: LoanEntity,
        emiAmount: Double,
        extraPrepayment: Double,
        date: String,
        paidFromAccountKey: String = "",
        otherCharges: Double = 0.0,
        insurancePremium: Double = 0.0,
        manualInterestAmount: Double? = null
    ) {
        viewModelScope.launch {
            val posted = repo.payLoanEmi(
                loan = loan,
                emiAmount = emiAmount,
                extraPrepayment = extraPrepayment,
                date = date,
                paidFromAccountKey = paidFromAccountKey,
                otherCharges = otherCharges,
                insurancePremium = insurancePremium,
                manualInterestAmount = manualInterestAmount
            )
            if (posted) {
                val msg = if (manualInterestAmount != null) {
                    "EMI recorded with lender statement interest"
                } else {
                    "EMI recorded"
                }
                showToast(msg)
            } else {
                val dateLbl = MoneyUtils.formatDisplayDate(date.ifBlank { MoneyUtils.todayYmd() })
                showToast("Duplicate blocked: ${loan.name} EMI for $dateLbl is already recorded")
            }
        }
    }

    // Insurances
    fun saveInsurance(insurance: InsuranceEntity) {
        viewModelScope.launch {
            repo.saveInsurance(insurance)
            showToast("Insurance saved")
        }
    }

    fun deleteInsurance(id: Long) {
        viewModelScope.launch {
            repo.deleteInsurance(id)
            showToast("Insurance removed")
        }
    }

    fun payInsurancePremium(insurance: InsuranceEntity, amount: Double, dateYmd: String, paymentMode: String) {
        viewModelScope.launch {
            repo.payInsurancePremium(insurance, amount, dateYmd, paymentMode)
            showToast("Premium recorded for ${insurance.name}")
        }
    }

    fun saveCard(card: CreditCardEntity) {
        viewModelScope.launch { repo.saveCard(card) }
    }

    fun deleteCard(id: Long) {
        viewModelScope.launch { repo.deleteCard(id) }
    }

    fun payCardBill(
        card: CreditCardEntity,
        amount: Double,
        logInLedger: Boolean,
        paidFromAccountKey: String = "",
        dateYmd: String = MoneyUtils.todayYmd()
    ) {
        viewModelScope.launch {
            repo.payCardBill(card, amount, logInLedger, paidFromAccountKey, dateYmd)
            showToast("Payment recorded")
        }
    }

    fun addCardOutstanding(
        card: CreditCardEntity,
        amount: Double,
        note: String,
        category: String,
        date: String,
        recordAsTransaction: Boolean
    ) {
        viewModelScope.launch {
            repo.addCardOutstanding(card, amount, note, category, date, recordAsTransaction)
            showToast(if (recordAsTransaction) "Card expense added" else "Outstanding updated")
        }
    }

    // IOUs
    fun addIou(person: String, amount: Double, isLent: Boolean, note: String, date: String, accountKey: String) {
        viewModelScope.launch {
            repo.addIou(
                IouEntity(
                    id = com.example.domain.IdGenerator.nextId(),
                    person = person,
                    amount = amount,
                    isLent = isLent,
                    note = note,
                    date = date,
                    accountKey = accountKey,
                    isSettled = false
                )
            )
        }
    }

    fun settleIou(iou: IouEntity, accountKey: String) {
        viewModelScope.launch {
            repo.settleIou(iou, accountKey)
            showToast("Settled")
        }
    }

    fun deleteIou(iou: IouEntity) {
        viewModelScope.launch { repo.deleteIou(iou) }
    }

    // Trip & Household Splits
    fun saveSplitGroup(id: Long?, name: String, groupType: String, members: List<String>, onCreated: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            val savedId = repo.saveSplitGroup(id = id, name = name, groupType = groupType, members = members)
            showToast(if (id == null) "Split group created" else "Split group updated")
            onCreated?.invoke(savedId)
        }
    }

    fun deleteSplitGroup(groupId: Long) {
        viewModelScope.launch {
            repo.deleteSplitGroup(groupId)
            showToast("Split group deleted")
        }
    }

    fun addSplitExpense(
        group: SplitGroupEntity,
        title: String,
        totalAmount: Double,
        category: String,
        dateYmd: String,
        paidByMember: String,
        splitMode: com.example.domain.SplitMode,
        shares: List<com.example.domain.ComputedSplitShare>,
        accountKey: String
    ) {
        viewModelScope.launch {
            repo.addSplitExpense(
                group = group,
                title = title,
                totalAmount = totalAmount,
                category = category,
                dateYmd = dateYmd,
                paidByMember = paidByMember,
                splitMode = splitMode,
                shares = shares,
                accountKey = accountKey
            )
            showToast("Added split: $title")
        }
    }

    fun recordSplitSettlement(
        group: SplitGroupEntity,
        fromMember: String,
        toMember: String,
        amount: Double,
        dateYmd: String,
        accountKey: String
    ) {
        viewModelScope.launch {
            repo.recordSplitSettlement(
                group = group,
                fromMember = fromMember,
                toMember = toMember,
                amount = amount,
                dateYmd = dateYmd,
                accountKey = accountKey
            )
            showToast("Recorded settlement: $fromMember -> $toMember")
        }
    }

    fun deleteSplitExpense(expense: SplitExpenseEntity) {
        viewModelScope.launch {
            repo.deleteSplitExpense(expense)
            showToast("Removed split entry")
        }
    }

    // Savings Goals
    fun createGoal(name: String, target: Double, targetDate: String) {
        viewModelScope.launch { repo.createGoal(name, target, targetDate) }
    }

    fun addFundsToGoal(goal: SavingsGoalEntity, amount: Double, fromAccountKey: String) {
        viewModelScope.launch { repo.addFundsToGoal(goal, amount, fromAccountKey) }
    }

    fun deleteGoal(goal: SavingsGoalEntity, returnAccountKey: String) {
        viewModelScope.launch { repo.deleteGoal(goal, returnAccountKey) }
    }

    // Categories
    fun saveCategory(oldName: String?, name: String, emoji: String, colorHex: String) {
        viewModelScope.launch {
            val current = uiState.value.categories
            val existing = current.firstOrNull { it.name == oldName }
            val entity = CategoryEntity(
                name = name,
                emoji = emoji.ifBlank { "🏷️" },
                colorHex = colorHex,
                budgetLimit = existing?.budgetLimit ?: 0.0,
                sortOrder = existing?.sortOrder ?: current.size,
                rolloverEnabled = existing?.rolloverEnabled ?: false,
                budgetPeriod = existing?.budgetPeriod ?: "MONTHLY"
            )
            repo.saveCategory(oldName, entity)
            if (oldName != null && _filterCategory.value == oldName) {
                _filterCategory.value = name
            }
        }
    }

    fun setCategoryBudget(
        name: String,
        limit: Double,
        rolloverEnabled: Boolean? = null,
        budgetPeriod: String? = null
    ) {
        viewModelScope.launch {
            repo.setCategoryBudget(name, limit, rolloverEnabled, budgetPeriod)
            showToast(if (limit > 0.0) "Budget updated for $name" else "Budget cleared for $name")
        }
    }

    fun applyStarter503020Budgets(suggestion: com.example.domain.StarterBudget503020Suggestion) {
        if (!suggestion.hasIncome || suggestion.categorySuggestions.isEmpty()) return
        viewModelScope.launch {
            repo.applyStarter503020Budgets(suggestion.categorySuggestions)
            showToast("Applied 50/30/20 starter category limits")
        }
    }

    fun deleteCategory(name: String) {
        viewModelScope.launch {
            repo.deleteCategory(name)
            if (_filterCategory.value == name) _filterCategory.value = ""
            showToast("Category deleted")
        }
    }

    // Recurring
    fun addRecurring(
        name: String,
        amount: Double,
        category: String,
        dayOfMonth: Int,
        alreadyPaidThisMonth: Boolean = false,
        logHistoryWithoutBalanceChange: Boolean = false
    ) {
        saveRecurring(
            existing = null,
            name = name,
            amount = amount,
            category = category,
            dayOfMonth = dayOfMonth,
            alreadyPaidThisMonth = alreadyPaidThisMonth,
            logHistoryWithoutBalanceChange = logHistoryWithoutBalanceChange
        )
    }

    fun saveRecurring(
        existing: RecurringEntity?,
        name: String,
        amount: Double,
        category: String,
        dayOfMonth: Int,
        alreadyPaidThisMonth: Boolean? = null,
        logHistoryWithoutBalanceChange: Boolean = false
    ) {
        viewModelScope.launch {
            repo.saveRecurring(
                existing = existing,
                name = name,
                amount = amount,
                category = category,
                dayOfMonth = dayOfMonth,
                alreadyPaidThisMonth = alreadyPaidThisMonth,
                logHistoryWithoutBalanceChange = logHistoryWithoutBalanceChange
            )
            val prefs = prefsRepo.getSnapshot()
            if (prefs.recurringRemindersEnabled) {
                RecurringReminderManager.scheduleNextDailyCheck(
                    getApplication(),
                    prefs.recurringReminderHour,
                    prefs.exactAlarmPreferred
                )
                RecurringReminderManager.checkAndNotifyDueRecurring(getApplication())
            }
            val toastMsg = when {
                existing != null -> "Recurring entry updated"
                alreadyPaidThisMonth == true -> "Saved as already paid this month (balance unchanged)"
                else -> "Reminder set for day $dayOfMonth each month"
            }
            showToast(toastMsg)
        }
    }

    fun confirmRecurringDone(
        rec: RecurringEntity,
        actualAmount: Double = rec.amount,
        paymentMode: String = "",
        dateYmd: String = MoneyUtils.todayYmd(),
        adjustBalance: Boolean = true
    ) {
        viewModelScope.launch {
            val (y, m) = _viewYearMonth.value
            repo.confirmRecurringDone(
                rec = rec,
                year = y,
                monthZeroBased = m,
                actualAmount = actualAmount,
                paymentMode = paymentMode,
                dateYmd = dateYmd,
                adjustBalance = adjustBalance
            )
            RecurringReminderManager.cancelNotificationFor(getApplication(), rec.id)
            showToast(
                if (adjustBalance) "Marked ${rec.name} as done"
                else "Marked ${rec.name} as done (balance unchanged)"
            )
        }
    }

    fun skipRecurringForMonth(recId: Long) {
        viewModelScope.launch {
            val (y, m) = _viewYearMonth.value
            repo.skipRecurringForMonth(recId, y, m)
            RecurringReminderManager.cancelNotificationFor(getApplication(), recId)
            showToast("Skipped for this month")
        }
    }

    fun unskipRecurringForMonth(recId: Long) {
        viewModelScope.launch {
            val (y, m) = _viewYearMonth.value
            repo.unskipRecurringForMonth(recId, y, m)
            showToast("Restored for this month")
        }
    }

    fun setRecurringRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setRecurringRemindersEnabled(enabled)
            if (enabled) {
                RecurringReminderManager.rescheduleAllReminders(getApplication())
                RecurringReminderManager.checkAndNotifyDueRecurring(getApplication())
                showToast("Commitment & bill reminders enabled")
            } else {
                RecurringReminderManager.rescheduleAllReminders(getApplication())
                showToast("Due-soon bill reminders paused")
            }
        }
    }

    fun setRecurringReminderHour(hour: Int) {
        viewModelScope.launch {
            repo.setRecurringReminderHour(hour)
            RecurringReminderManager.rescheduleAllReminders(getApplication())
            val label = if (hour == 12) "12:00 PM" else if (hour > 12) "${hour - 12}:00 PM" else "$hour:00 AM"
            showToast("Default reminder time set to $label")
        }
    }

    fun saveItemReminderConfig(config: com.example.domain.ItemReminderConfig) {
        viewModelScope.launch {
            prefsRepo.setItemReminderConfig(config)
            RecurringReminderManager.rescheduleAllReminders(getApplication())
            showToast(if (config.enabled) "Reminder schedule updated" else "Item reminder muted")
        }
    }

    fun saveSearchPreset(preset: com.example.domain.SavedSearchPreset) {
        viewModelScope.launch {
            prefsRepo.saveSearchPreset(preset)
            showToast("Saved filter \"${preset.name}\"")
        }
    }

    fun deleteSearchPreset(presetId: String) {
        viewModelScope.launch {
            prefsRepo.deleteSearchPreset(presetId)
            showToast("Filter preset removed")
        }
    }

    fun setBudgetAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBudgetAlertsEnabled(enabled)
            if (enabled) {
                RecurringReminderManager.rescheduleAllReminders(getApplication())
                RecurringReminderManager.checkAndNotifyDueRecurring(getApplication())
            }
            showToast(if (enabled) "Budget alerts (80% & 100%) enabled" else "Budget alerts muted")
        }
    }

    fun setDailySummaryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setDailySummaryEnabled(enabled)
            RecurringReminderManager.rescheduleAllReminders(getApplication())
            showToast(if (enabled) "Daily summary notifications enabled" else "Daily summary paused")
        }
    }

    fun setDailySummaryHour(hour: Int) {
        viewModelScope.launch {
            prefsRepo.setDailySummaryHour(hour)
            RecurringReminderManager.rescheduleAllReminders(getApplication())
            val label = if (hour == 12) "12:00 PM" else if (hour > 12) "${hour - 12}:00 PM" else "$hour:00 AM"
            showToast("Daily summary time set to $label")
        }
    }

    fun rescheduleAllReminders() {
        viewModelScope.launch {
            val nextAt = RecurringReminderManager.rescheduleAllReminders(getApplication())
            if (nextAt > 0L) {
                val fmt = java.text.SimpleDateFormat("dd-MM, h:mm a", java.util.Locale.getDefault())
                showToast("Reminders rescheduled · next check ${fmt.format(java.util.Date(nextAt))}")
            } else {
                showToast("All notification reminders are currently paused")
            }
        }
    }

    fun setExactAlarmPreferred(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setExactAlarmPreferred(enabled)
            RecurringReminderManager.rescheduleAllReminders(getApplication())
            val granted = RecurringReminderManager.canScheduleExactAlarms(getApplication())
            val msg = when {
                enabled && granted -> "Exact-time reminder alarms active"
                enabled -> "Exact alarms opted in — allow Alarms & reminders in Settings"
                else -> "Using battery-friendly inexact reminder alarms"
            }
            showToast(msg)
        }
    }

    fun triggerTestRecurringReminder() {
        viewModelScope.launch {
            val count = RecurringReminderManager.checkAndNotifyDueRecurring(
                context = getApplication(),
                forceIncludeAlreadyNotifiedToday = true,
                sendSampleIfNoneDue = true
            )
            if (count > 0) {
                showToast("Sent notification ($count)")
            } else if (!RecurringReminderManager.hasNotificationPermission(getApplication())) {
                showToast("Allow notification permission first")
            } else {
                showToast("Add a recurring bill, loan, card, or insurance first")
            }
        }
    }

    fun deleteRecurring(id: Long) {
        viewModelScope.launch {
            RecurringReminderManager.cancelNotificationFor(getApplication(), id)
            repo.deleteRecurring(id)
        }
    }

    // Backup & Restore
    fun createBackup(passphrase: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val encrypted = repo.createEncryptedBackup(passphrase)
                onResult(encrypted)
            } catch (_: Exception) {
                showToast("Could not create backup")
            }
        }
    }

    fun restoreBackup(
        payload: String,
        passphrase: String,
        mode: com.example.data.BackupRestoreMode = com.example.data.BackupRestoreMode.REPLACE_ALL,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            try {
                repo.restoreEncryptedBackup(payload, passphrase, mode)
                val report = repo.runDataHealthAudit("Post-restore check")
                val modeLabel = if (mode == com.example.data.BackupRestoreMode.MERGE_NEWER) "merged" else "restored"
                showToast(
                    if (report.isHealthy) "Backup $modeLabel · Data Health OK"
                    else "Backup $modeLabel · ${report.issueCount} health item(s) flagged"
                )
                onSuccess()
            } catch (e: Exception) {
                showToast(e.message ?: "Wrong passphrase or damaged backup")
            }
        }
    }

    fun markBackupNow() {
        viewModelScope.launch { repo.markBackupNow() }
    }

    // In-App GitHub Update Checker & Notification
    fun checkForUpdates(manual: Boolean = false) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            val snap = prefsRepo.getSnapshot()
            val repoSlug = snap.githubRepo.trim()
            if (repoSlug.isBlank()) {
                if (manual) {
                    _updateStatusMsg.value = "Add your GitHub repo (username/repo) to check for updates."
                    showToast("Set your GitHub repository first")
                }
                return@launch
            }
            _isCheckingUpdate.value = true
            if (manual) _updateStatusMsg.value = "Checking GitHub..."
            when (val res = AppUpdateManager.checkForUpdate(repoSlug)) {
                is UpdateCheckResult.Success -> {
                    val info = res.info
                    _updateInfo.value = info
                    if (info.hasUpdate) {
                        _updateBannerDismissed.value = false
                        _updateStatusMsg.value = "New build v${info.versionName} available"
                        if (info.versionCode > snap.lastNotifiedUpdateCode || info.versionCode == 0 || manual) {
                            AppUpdateManager.postUpdateNotification(getApplication(), info)
                            if (info.versionCode > 0) {
                                repo.setLastNotifiedUpdateCode(info.versionCode)
                            }
                        }
                        if (manual) {
                            showToast("Update available: v${info.versionName}")
                        }
                    } else {
                        _updateStatusMsg.value = "Up to date (v${BuildConfig.VERSION_NAME})"
                        if (manual) showToast("You're on the latest version")
                    }
                }
                is UpdateCheckResult.Error -> {
                    if (manual) {
                        _updateStatusMsg.value = res.message
                        showToast(res.message)
                    }
                }
            }
            _isCheckingUpdate.value = false
        }
    }

    fun saveGitHubRepo(raw: String, onError: (String) -> Unit, onSaved: () -> Unit) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            viewModelScope.launch {
                repo.setGitHubRepo("")
                _updateInfo.value = null
                _updateStatusMsg.value = ""
                onSaved()
            }
            return
        }
        val allowedOwner = AppUpdateManager.allowedRepoOwner(uiState.value.prefs.githubRepo)
        val validated = AppUpdateManager.validateAllowedRepo(trimmed, allowedOwner)
        val normalized = validated.getOrElse { err ->
            onError(err.message ?: "Enter a valid GitHub repo like username/expense-manager.")
            return
        }
        viewModelScope.launch {
            repo.setGitHubRepo(normalized)
            _updateStatusMsg.value = ""
            onSaved()
            checkForUpdates(manual = true)
        }
    }

    fun dismissUpdateBanner() {
        _updateBannerDismissed.value = true
    }

    fun resetUpdateInstallState() {
        _updateInstallState.value = UpdateInstallState.Idle
    }

    /**
     * Downloads the GitHub Release APK directly inside the app, verifies its SHA-256 checksum,
     * signing key, and versionCode BEFORE invoking PackageInstaller, and installs in-place.
     */
    fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        if (_updateInstallState.value is UpdateInstallState.Downloading ||
            _updateInstallState.value is UpdateInstallState.Verifying ||
            _updateInstallState.value is UpdateInstallState.Installing
        ) return

        viewModelScope.launch {
            val app = getApplication<Application>()
            val snap = prefsRepo.getSnapshot()
            if (snap.driveSyncUri.isNotBlank()) {
                try {
                    val json = repo.exportBackupJson()
                    GoogleDriveSyncManager.writeBackupToUri(app, Uri.parse(snap.driveSyncUri), json)
                    repo.markDriveSyncNow()
                } catch (_: Exception) {
                    // Best-effort pre-update backup
                }
            }

            _updateInstallState.value = UpdateInstallState.Downloading(0)
            val dlResult = AppUpdateManager.downloadApkWithProgress(app, info) { pct ->
                _updateInstallState.value = UpdateInstallState.Downloading(pct)
            }
            val apkFile = dlResult.getOrElse { err ->
                _updateInstallState.value = UpdateInstallState.Failed(
                    title = "Download failed",
                    message = err.localizedMessage ?: "Could not download the APK from GitHub.",
                    apkPath = null
                )
                return@launch
            }

            verifyAndTriggerInstall(apkFile, info)
        }
    }

    fun retryInstallDownloadedApk(apkPath: String) {
        viewModelScope.launch {
            val file = File(apkPath)
            if (!file.exists()) {
                _updateInstallState.value = UpdateInstallState.Failed(
                    title = "APK missing",
                    message = "Downloaded APK was cleared. Tap Download & Update again."
                )
                return@launch
            }
            verifyAndTriggerInstall(file, _updateInfo.value)
        }
    }

    fun openDownloadedApkWithSystemInstaller(apkPath: String) {
        val file = File(apkPath)
        if (!file.exists()) {
            showToast("APK not found; download again")
            return
        }
        val inspection = AppUpdateManager.inspectDownloadedApk(getApplication(), file)
        if (inspection == null || !inspection.packageMatches || !inspection.signatureMatches) {
            showToast("Blocked: APK signature verification failed")
            return
        }
        if (!AppUpdateManager.openApkWithSystemInstaller(getApplication(), file)) {
            showToast("Could not launch system installer")
        }
    }

    private suspend fun verifyAndTriggerInstall(apkFile: File, expectedInfo: AppUpdateInfo? = null) {
        val app = getApplication<Application>()
        _updateInstallState.value = UpdateInstallState.Verifying

        // 1. Verify published APK SHA-256 file checksum if available in manifest / release asset / notes
        val expectedFileSha = expectedInfo?.apkSha256.orEmpty()
        if (expectedFileSha.isNotBlank() && !AppUpdateManager.verifyFileSha256(apkFile, expectedFileSha)) {
            apkFile.delete()
            _updateInstallState.value = UpdateInstallState.Failed(
                title = "Checksum verification failed",
                message = "The downloaded APK does not match the release SHA-256 checksum and was deleted for your safety.",
                apkPath = null
            )
            return
        }

        // 2. Fail closed if APK cannot be parsed or signing certificate cannot be verified
        val inspection = AppUpdateManager.inspectDownloadedApk(app, apkFile)
        if (inspection == null) {
            apkFile.delete()
            _updateInstallState.value = UpdateInstallState.Failed(
                title = "Invalid APK package",
                message = "Could not verify the downloaded APK package or signature. Installation blocked.",
                apkPath = null
            )
            return
        }

        if (!inspection.packageMatches) {
            apkFile.delete()
            _updateInstallState.value = UpdateInstallState.Failed(
                title = "Package ID mismatch",
                message = "This APK has package '${inspection.packageName}' instead of '${app.packageName}'.",
                apkPath = null
            )
            return
        }
        val expectedSigningSha = expectedInfo?.signingSha256.orEmpty()
        val manifestSigOk = expectedSigningSha.isBlank() ||
            inspection.apkSha256.equals(expectedSigningSha, ignoreCase = true)
        if (!inspection.signatureMatches || !manifestSigOk) {
            apkFile.delete()
            _updateInstallState.value = UpdateInstallState.SignatureMismatch(
                installedKey = AppUpdateManager.shortFingerprint(inspection.installedSha256),
                apkKey = AppUpdateManager.shortFingerprint(inspection.apkSha256),
                apkPath = ""
            )
            return
        }
        if (inspection.isDowngrade) {
            _updateInstallState.value = UpdateInstallState.Failed(
                title = "Version downgrade",
                message = "Installed build (${inspection.installedVersionCode}) is newer than this APK (${inspection.apkVersionCode}). Push a new commit to GitHub to build a higher version.",
                apkPath = apkFile.absolutePath
            )
            return
        }

        if (!AppUpdateManager.canRequestPackageInstalls(app)) {
            _updateInstallState.value = UpdateInstallState.NeedsInstallPermission(apkFile.absolutePath)
            return
        }

        _updateInstallState.value = UpdateInstallState.Installing
        val res = AppUpdateManager.installApkInApp(app, apkFile)
        if (res.isFailure) {
            _updateInstallState.value = UpdateInstallState.Failed(
                title = "Installer error",
                message = res.exceptionOrNull()?.localizedMessage ?: "Could not start in-app installer.",
                apkPath = apkFile.absolutePath
            )
        }
    }

    // Google Drive Sync, Backup & Restore (SAF Persistent URI)
    fun linkDriveSyncFile(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            GoogleDriveSyncManager.takePersistablePermission(app, uri)
            val fileName = GoogleDriveSyncManager.resolveDisplayName(app, uri)
            repo.setDriveSyncFile(uri.toString(), fileName)
            syncToDriveNow(silent = false)
        }
    }

    fun disconnectDriveSync() {
        viewModelScope.launch {
            repo.clearDriveSyncFile()
            showToast("Google Drive sync disconnected")
        }
    }

    fun setAutoDriveSync(enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoDriveSync(enabled)
        }
    }

    fun syncToDriveNow(silent: Boolean = false, onComplete: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val snap = prefsRepo.getSnapshot()
            if (snap.driveSyncUri.isBlank()) {
                if (!silent) showToast("Connect a Google Drive file first")
                onComplete?.invoke(false)
                return@launch
            }
            if (_isSyncingDrive.value) {
                onComplete?.invoke(false)
                return@launch
            }
            _isSyncingDrive.value = true
            try {
                val json = repo.exportBackupJson()
                val result = GoogleDriveSyncManager.writeBackupToUri(
                    getApplication(),
                    Uri.parse(snap.driveSyncUri),
                    json
                )
                if (result.isSuccess) {
                    repo.markDriveSyncNow()
                    if (!silent) showToast("Synced to Google Drive")
                    onComplete?.invoke(true)
                } else {
                    if (!silent) showToast("Drive sync failed. Reconnect your Drive file.")
                    onComplete?.invoke(false)
                }
            } catch (_: Exception) {
                if (!silent) showToast("Drive sync failed")
                onComplete?.invoke(false)
            } finally {
                _isSyncingDrive.value = false
            }
        }
    }

    fun restoreFromLinkedDrive() {
        viewModelScope.launch {
            val snap = prefsRepo.getSnapshot()
            if (snap.driveSyncUri.isBlank()) {
                showToast("Connect a Google Drive file first")
                return@launch
            }
            restoreFromDriveUri(Uri.parse(snap.driveSyncUri))
        }
    }

    fun restoreFromDriveUri(uri: Uri) {
        viewModelScope.launch {
            _isSyncingDrive.value = true
            try {
                val readResult = GoogleDriveSyncManager.readBackupFromUri(getApplication(), uri)
                val raw = readResult.getOrNull()?.trim()
                if (raw.isNullOrBlank()) {
                    showToast(readResult.exceptionOrNull()?.localizedMessage ?: "Selected file is empty or unreadable")
                    return@launch
                }
                if (raw.startsWith("XPM1")) {
                    _pendingEncryptedDrivePayload.value = raw
                } else if (raw.startsWith("{")) {
                    suppressNextAutoSync = true
                    repo.restoreBackupJson(raw)
                    val report = repo.runDataHealthAudit("Post-restore check")
                    showToast(
                        if (report.isHealthy) "Restored from Google Drive · Data Health OK"
                        else "Restored · ${report.issueCount} health item(s) flagged"
                    )
                    delay(3000L)
                    suppressNextAutoSync = false
                } else {
                    showToast("Not a valid Expense Manager backup file")
                }
            } catch (_: Exception) {
                suppressNextAutoSync = false
                showToast("Could not restore from Google Drive file")
            } finally {
                _isSyncingDrive.value = false
            }
        }
    }

    fun clearPendingEncryptedDrivePayload() {
        _pendingEncryptedDrivePayload.value = null
    }
}
