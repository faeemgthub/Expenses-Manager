package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.*
import com.example.domain.AppUpdateInfo
import com.example.domain.AppUpdateManager
import com.example.domain.GoogleDriveSyncManager
import com.example.domain.MoneyUtils
import com.example.domain.RecurringReminderManager
import com.example.domain.SecurityUtils
import com.example.domain.TransactionAutoProcessor
import com.example.domain.UpdateCheckResult
import com.example.domain.UpdateInstallReceiver
import com.example.widget.TodaySpendWidgetProvider
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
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
    CREDIT_CARD("Card Due")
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
    val isScanningSms: Boolean = false,
    val pendingScannedSms: List<TransactionAutoProcessor.ScannedSmsCandidate> = emptyList()
) {
    val currency: String get() = prefs.currency
    val hideBalances: Boolean get() = prefs.hideBalances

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
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        if (q.startsWith("#")) {
            val prefix = q.drop(1)
            val tags = tx.tags.lowercase().split(Regex("""\s*,\s*"""))
            return tags.any { it.startsWith(prefix) }
        }
        val haystack = "${tx.note} ${tx.category} ${paymentModeName(tx.paymentMode)} ${tx.tags}".lowercase()
        return haystack.contains(q)
    }

    fun transactionsForMonth(year: Int = viewYear, month: Int = viewMonth): List<TransactionEntity> {
        val pre = MoneyUtils.yearMonthKey(year, month)
        return transactions.filter { it.date.startsWith(pre) }
            .sortedWith(compareByDescending<TransactionEntity> { it.date }.thenByDescending { it.id })
    }

    fun transactionsForPrevMonth(year: Int = viewYear, month: Int = viewMonth): List<TransactionEntity> {
        val (py, pm) = MoneyUtils.prevYearMonth(year, month)
        return transactionsForMonth(py, pm)
    }

    fun alerts(): List<AlertBannerItem> {
        val (cy, cm) = MoneyUtils.currentYearMonth()
        val key = MoneyUtils.yearMonthKey(cy, cm)
        val byCat = mutableMapOf<String, Double>()
        var tot = 0.0
        for (tx in transactions) {
            if (!tx.isIncome && tx.date.startsWith(key)) {
                byCat[tx.category] = (byCat[tx.category] ?: 0.0) + tx.amount
                tot += tx.amount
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
            checkLimit("Monthly budget", tot, prefs.monthlyBudget)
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
        val monthIncome = monthItems.filter { it.isIncome }.sumOf { it.amount }

        // 1. Manual recurring bills, SIPs & subscriptions
        val manualStatuses = recurring.map { r ->
            val matchedTx = postedRecurringTxs.any { it.note.equals(r.name, ignoreCase = true) }
            val postedForMonth = matchedTx || (viewYm <= curYm && (r.lastPostedYearMonth ?: -1) >= viewYm)
            val skippedForMonth = !postedForMonth && ("${r.id}:$viewYm" in prefs.skippedRecurringKeys)
            val clampedDue = min(r.dayOfMonth.coerceAtLeast(1), maxDayInView)
            val isDueOrOverdueNow = viewYm == curYm && clampedDue <= todayDay
            val pendingConfirmation = isDueOrOverdueNow && !postedForMonth && !skippedForMonth

            val (dueLabel, dueSoon) = when {
                postedForMonth -> "Done" to false
                skippedForMonth -> "Skipped" to false
                pendingConfirmation -> (if (clampedDue == todayDay) "Due today · Confirm?" else "Due day $clampedDue · Confirm?") to true
                viewYm == curYm -> {
                    val info = MoneyUtils.dueInfo(r.dayOfMonth)
                    info.label to (info.daysUntil <= 3)
                }
                else -> "Day ${r.dayOfMonth}" to false
            }
            RecurringItemStatus(
                key = "rec_${r.id}",
                source = RecurringItemSource.MANUAL,
                name = r.name,
                amount = r.amount,
                category = r.category,
                dayOfMonth = r.dayOfMonth,
                subtitle = "${r.category} · Day ${r.dayOfMonth}",
                entity = r,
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
            val isDueOrOverdueNow = viewYm == curYm && clampedDue <= todayDay
            val pendingConfirmation = isDueOrOverdueNow && !emiPaidThisMonth && loan.outstanding > 0.0

            val (dueLabel, dueSoon) = when {
                emiPaidThisMonth -> "Paid" to false
                pendingConfirmation -> (if (clampedDue == todayDay) "Due today · Pay?" else "Due day $clampedDue · Pay?") to true
                viewYm == curYm -> {
                    val info = MoneyUtils.dueInfo(dueDay)
                    info.label to (info.daysUntil <= 3)
                }
                else -> "Day $dueDay" to false
            }
            RecurringItemStatus(
                key = "loan_${loan.id}",
                source = RecurringItemSource.LOAN_EMI,
                name = "${loan.name} EMI",
                amount = emiAmount,
                category = "Bills",
                dayOfMonth = dueDay,
                subtitle = "Loan EMI · Day $dueDay",
                loan = loan,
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
            val isDueOrOverdueNow = viewYm == curYm && clampedDue <= todayDay
            val pendingConfirmation = isDueOrOverdueNow && !isFullyPaid && remainingDue > 0.01

            val (dueLabel, dueSoon) = when {
                isFullyPaid -> "Paid" to false
                pendingConfirmation -> (if (clampedDue == todayDay) "Due today · Pay?" else "Due day $clampedDue · Pay?") to true
                viewYm == curYm -> {
                    val info = MoneyUtils.dueInfo(dueDay)
                    info.label to (info.daysUntil <= 3)
                }
                else -> "Day $dueDay" to false
            }
            val last4Suffix = if (card.last4.isNotBlank()) " ••${card.last4}" else ""
            RecurringItemStatus(
                key = "card_${card.id}",
                source = RecurringItemSource.CREDIT_CARD,
                name = "${card.name}$last4Suffix Bill",
                amount = displayAmount,
                category = "Bills",
                dayOfMonth = dueDay,
                subtitle = "Card Outstanding · Day $dueDay",
                card = card,
                isPostedForMonth = isFullyPaid,
                isSkippedForMonth = false,
                isPendingConfirmation = pendingConfirmation,
                dueLabel = dueLabel,
                isDueSoon = dueSoon
            )
        }

        val statuses = (manualStatuses + loanStatuses + cardStatuses)
            .sortedWith(compareBy<RecurringItemStatus> { it.dayOfMonth }.thenBy { it.source.ordinal })

        // Non-recurring expenses: exclude items already accounted for inside recurring, EMI, or credit card outstandings
        val activeCardKeys = cardStatuses.mapNotNull { it.card?.id }.map { "c:$it" }.toSet()
        val nonRecurringSpent = monthItems.filter { tx ->
            !tx.isIncome &&
                !hasTag(tx, "recurring") &&
                !hasTag(tx, "emi") &&
                !hasTag(tx, "card-payment") &&
                tx.paymentMode !in activeCardKeys
        }.sumOf { it.amount }

        val activeStatuses = statuses.filter { !it.isSkippedForMonth }
        val manualRecurringTotal = activeStatuses
            .filter { it.source == RecurringItemSource.MANUAL }
            .sumOf { it.amount }
        val loanEmiTotal = activeStatuses
            .filter { it.source == RecurringItemSource.LOAN_EMI }
            .sumOf { it.amount }
        val cardOutstandingTotal = activeStatuses
            .filter { it.source == RecurringItemSource.CREDIT_CARD }
            .sumOf { it.amount }
        val totalRecurring = manualRecurringTotal + loanEmiTotal + cardOutstandingTotal

        val postedCount = statuses.count { it.isPostedForMonth }
        val pendingCount = statuses.count { it.isPendingConfirmation }
        val skippedCount = statuses.count { it.isSkippedForMonth }
        val postedAmount = statuses.filter { it.isPostedForMonth }.sumOf { it.amount }
        val upcomingAmount = (totalRecurring - postedAmount).coerceAtLeast(0.0)
        val liquidInHand = accounts.sumOf { it.balance }
        val recurringDeductedFromAccounts = postedAmount
        val inHandDeduction = upcomingAmount
        val inHandAfterRecurring = liquidInHand - inHandDeduction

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
    private val repo = ExpenseRepository(db.expenseDao(), prefsRepo)

    private val _selectedTab = MutableStateFlow(MainTab.SPEND)
    private val _viewYearMonth = MutableStateFlow(MoneyUtils.currentYearMonth())
    private val _searchQuery = MutableStateFlow("")
    private val _filterCategory = MutableStateFlow("")
    private val _tagFilterState = MutableStateFlow(Triple("", "", ""))
    private val _isLocked = MutableStateFlow(false)
    private val _pinError = MutableStateFlow("")
    private val _isInitialized = MutableStateFlow(false)

    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    private val _isCheckingUpdate = MutableStateFlow(false)
    private val _updateStatusMsg = MutableStateFlow("")
    private val _updateBannerDismissed = MutableStateFlow(false)
    private val _isSyncingDrive = MutableStateFlow(false)
    private val _pendingEncryptedDrivePayload = MutableStateFlow<String?>(null)
    private val _isScanningSms = MutableStateFlow(false)
    private val _pendingScannedSms = MutableStateFlow<List<TransactionAutoProcessor.ScannedSmsCandidate>>(emptyList())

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
        val rules: List<CategoryRuleEntity>
    )

    private val dbBundleFlow: Flow<DbBundle> = combine(
        combine(repo.transactions, repo.categories, repo.accounts, repo.loans, repo.cards) { tx, cat, acc, ln, crd ->
            arrayOf(tx, cat, acc, ln, crd)
        },
        combine(repo.transfers, repo.ious, repo.goals, repo.recurring, repo.rules) { tr, iou, gl, rec, rl ->
            arrayOf(tr, iou, gl, rec, rl)
        }
    ) { first, second ->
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
            rules = second[4] as List<CategoryRuleEntity>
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
        val pendingEncryptedDrivePayload: String?,
        val isScanningSms: Boolean,
        val pendingScannedSms: List<TransactionAutoProcessor.ScannedSmsCandidate>
    )

    private val syncUpdateFlow: Flow<SyncUpdateBundle> = combine(
        combine(_updateInfo, _isCheckingUpdate, _updateStatusMsg, _pendingScannedSms) { u, c, m, sms ->
            arrayOf(u, c, m, sms)
        },
        combine(_updateBannerDismissed, _isSyncingDrive, _pendingEncryptedDrivePayload, _isScanningSms) { d, s, p, sc ->
            SyncUpdateBundle(null, false, "", d, s, p, sc, emptyList())
        }
    ) { a, b ->
        @Suppress("UNCHECKED_CAST")
        b.copy(
            updateInfo = a[0] as AppUpdateInfo?,
            isCheckingUpdate = a[1] as Boolean,
            updateStatusMsg = a[2] as String,
            pendingScannedSms = a[3] as List<TransactionAutoProcessor.ScannedSmsCandidate>
        )
    }

    val uiState: StateFlow<ExpenseUiState> = combine(
        dbBundleFlow,
        repo.preferences,
        uiLocalFlow,
        syncUpdateFlow
    ) { db, prefs, local, su ->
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
            isScanningSms = su.isScanningSms,
            pendingScannedSms = su.pendingScannedSms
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
                RecurringReminderManager.scheduleNextDailyCheck(getApplication(), prefs.recurringReminderHour)
                RecurringReminderManager.checkAndNotifyDueRecurring(getApplication())
            }
        }
        startAutoDriveSyncObserver()
        startWidgetRefreshObserver()
        observeInstallEvents()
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
            combine(repo.transactions, repo.preferences.map { it.hideBalances to it.currency }) { txs, p ->
                txs to p
            }
                .drop(1)
                .debounce(400L)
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
        val expected = uiState.value.prefs.pinHash ?: return
        if (SecurityUtils.hashPin(pin) == expected) {
            _isLocked.value = false
            _pinError.value = ""
        } else {
            _pinError.value = "Wrong PIN"
        }
    }

    fun unlockWithBiometric() {
        _isLocked.value = false
        _pinError.value = ""
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setBiometricEnabled(enabled)
            showToast(if (enabled) "Biometric unlock enabled" else "Biometric unlock disabled")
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
                id = System.currentTimeMillis(),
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
                id = System.currentTimeMillis(),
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
            val baseId = System.currentTimeMillis()
            val today = MoneyUtils.todayYmd()
            txs.forEachIndexed { idx, tx ->
                val copy = tx.copy(id = baseId + idx, date = today)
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

    fun importSmsText(rawText: String): String? {
        val parsed = MoneyUtils.parseBankSms(rawText, uiState.value.rules)
        if (parsed.isEmpty()) return "No debit or credit message found."
        viewModelScope.launch {
            val count = repo.addImportedTransactions(parsed)
            showToast("Added $count transactions")
        }
        return null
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

    // Budget & Appearance
    fun saveBudgetAndCurrency(budget: Double, currency: String) {
        viewModelScope.launch { repo.setBudgetAndCurrency(budget, currency) }
    }

    fun setPalette(key: String) {
        viewModelScope.launch { repo.setPalette(key) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { repo.setThemeMode(mode) }
    }

    fun toggleHideBalances() {
        viewModelScope.launch { repo.setHideBalances(!uiState.value.prefs.hideBalances) }
    }

    // Accounts & Transfers
    fun saveAccount(existingId: Long?, name: String, balance: Double) {
        viewModelScope.launch {
            repo.saveAccount(AccountEntity(existingId ?: System.currentTimeMillis(), name, balance))
        }
    }

    fun updateAccountBalances(updatedAccounts: List<AccountEntity>) {
        viewModelScope.launch {
            repo.saveAccounts(updatedAccounts)
            showToast("Current balances updated")
        }
    }

    fun recordTransfer(fromKey: String, toKey: String, amount: Double, date: String) {
        viewModelScope.launch {
            repo.recordTransfer(fromKey, toKey, amount, date)
            showToast("Transfer recorded")
        }
    }

    fun deleteTransfer(transfer: TransferEntity) {
        viewModelScope.launch { repo.deleteTransfer(transfer) }
    }

    // Loans & Credit Cards
    fun saveLoan(loan: LoanEntity) {
        viewModelScope.launch { repo.saveLoan(loan) }
    }

    fun deleteLoan(id: Long) {
        viewModelScope.launch { repo.deleteLoan(id) }
    }

    fun payLoanEmi(loan: LoanEntity, emiAmount: Double, extraPrepayment: Double, date: String) {
        viewModelScope.launch {
            repo.payLoanEmi(loan, emiAmount, extraPrepayment, date)
            showToast("EMI recorded")
        }
    }

    fun saveCard(card: CreditCardEntity) {
        viewModelScope.launch { repo.saveCard(card) }
    }

    fun deleteCard(id: Long) {
        viewModelScope.launch { repo.deleteCard(id) }
    }

    fun payCardBill(card: CreditCardEntity, amount: Double, logInLedger: Boolean, paidFromAccountKey: String = "") {
        viewModelScope.launch {
            repo.payCardBill(card, amount, logInLedger, paidFromAccountKey)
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
                    id = System.currentTimeMillis(),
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
                sortOrder = existing?.sortOrder ?: current.size
            )
            repo.saveCategory(oldName, entity)
            if (oldName != null && _filterCategory.value == oldName) {
                _filterCategory.value = name
            }
        }
    }

    fun setCategoryBudget(name: String, limit: Double) {
        viewModelScope.launch { repo.setCategoryBudget(name, limit) }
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
                RecurringReminderManager.scheduleNextDailyCheck(getApplication(), prefs.recurringReminderHour)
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
            val prefs = prefsRepo.getSnapshot()
            if (enabled) {
                RecurringReminderManager.scheduleNextDailyCheck(getApplication(), prefs.recurringReminderHour)
                RecurringReminderManager.checkAndNotifyDueRecurring(getApplication())
                showToast("Recurring due-date reminders enabled")
            } else {
                RecurringReminderManager.cancelScheduledCheck(getApplication())
                showToast("Recurring reminders paused")
            }
        }
    }

    fun setRecurringReminderHour(hour: Int) {
        viewModelScope.launch {
            repo.setRecurringReminderHour(hour)
            if (prefsRepo.getSnapshot().recurringRemindersEnabled) {
                RecurringReminderManager.scheduleNextDailyCheck(getApplication(), hour)
            }
            val label = if (hour == 12) "12:00 PM" else if (hour > 12) "${hour - 12}:00 PM" else "$hour:00 AM"
            showToast("Daily reminder time set to $label")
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
                showToast("Sent reminder notification ($count)")
            } else if (!RecurringReminderManager.hasNotificationPermission(getApplication())) {
                showToast("Allow notification permission first")
            } else {
                showToast("Add at least one recurring entry first")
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

    fun restoreBackup(payload: String, passphrase: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            try {
                repo.restoreEncryptedBackup(payload, passphrase)
                showToast("Backup restored")
                onSuccess()
            } catch (_: Exception) {
                showToast("Wrong passphrase or damaged backup")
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
        val normalized = AppUpdateManager.normalizeRepoSlug(trimmed)
        if (normalized == null) {
            onError("Enter a valid GitHub repo like username/expense-manager.")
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
     * Downloads the GitHub Release APK directly inside the app, verifies its signing key and
     * versionCode BEFORE invoking PackageInstaller, and installs in-place (bypassing Chrome).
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

            verifyAndTriggerInstall(apkFile)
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
            verifyAndTriggerInstall(file)
        }
    }

    fun openDownloadedApkWithSystemInstaller(apkPath: String) {
        val file = File(apkPath)
        if (!file.exists()) {
            showToast("APK not found; download again")
            return
        }
        if (!AppUpdateManager.openApkWithSystemInstaller(getApplication(), file)) {
            showToast("Could not launch system installer")
        }
    }

    private suspend fun verifyAndTriggerInstall(apkFile: File) {
        val app = getApplication<Application>()
        _updateInstallState.value = UpdateInstallState.Verifying
        val inspection = AppUpdateManager.inspectDownloadedApk(app, apkFile)
        if (inspection != null) {
            if (!inspection.packageMatches) {
                _updateInstallState.value = UpdateInstallState.Failed(
                    title = "Package ID mismatch",
                    message = "This APK has package '${inspection.packageName}' instead of '${app.packageName}'.",
                    apkPath = apkFile.absolutePath
                )
                return
            }
            if (!inspection.signatureMatches) {
                _updateInstallState.value = UpdateInstallState.SignatureMismatch(
                    installedKey = AppUpdateManager.shortFingerprint(inspection.installedSha256),
                    apkKey = AppUpdateManager.shortFingerprint(inspection.apkSha256),
                    apkPath = apkFile.absolutePath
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
                    showToast("Restored from Google Drive")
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

    // Auto-Detection (SMS & Notifications) + Inbox Scan
    fun setAutoSmsDetect(enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoSmsDetect(enabled)
            showToast(if (enabled) "Auto SMS detection enabled" else "Auto SMS detection paused")
        }
    }

    fun setAutoNotifDetect(enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoNotifDetect(enabled)
            showToast(if (enabled) "Notification auto-detection enabled" else "Notification auto-detection paused")
        }
    }

    fun scanRecentSmsInbox(daysBack: Int = 7) {
        if (_isScanningSms.value) return
        viewModelScope.launch {
            _isScanningSms.value = true
            try {
                val found = TransactionAutoProcessor.findRecentSmsCandidates(getApplication(), daysBack)
                if (found.isNotEmpty()) {
                    _pendingScannedSms.value = found
                } else {
                    showToast("No new bank/UPI SMS found in the last $daysBack days")
                }
            } catch (_: Exception) {
                showToast("Could not scan SMS inbox")
            } finally {
                _isScanningSms.value = false
            }
        }
    }

    fun confirmScannedSmsItem(
        candidateId: Long,
        txToSave: TransactionEntity,
        adjustBalance: Boolean
    ) {
        viewModelScope.launch {
            repo.saveTransaction(txToSave, null, adjustBalance = adjustBalance)
            repo.incrementAutoDetectedCount(1)
            _pendingScannedSms.update { list -> list.filterNot { it.id == candidateId } }
            TodaySpendWidgetProvider.updateAllWidgets(getApplication())
            showToast(
                if (adjustBalance) "Added ${txToSave.note.ifBlank { txToSave.category }}"
                else "Added ${txToSave.note.ifBlank { txToSave.category }} (balance unchanged)"
            )
        }
    }

    fun confirmAllScannedSms(
        items: List<Pair<Long, TransactionEntity>>,
        adjustBalance: Boolean
    ) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var seq = 0L
            items.forEach { (_, tx) ->
                repo.saveTransaction(
                    tx.copy(id = System.currentTimeMillis() + (seq++)),
                    null,
                    adjustBalance = adjustBalance
                )
            }
            repo.incrementAutoDetectedCount(items.size)
            val confirmedIds = items.map { it.first }.toSet()
            _pendingScannedSms.update { list -> list.filterNot { it.id in confirmedIds } }
            TodaySpendWidgetProvider.updateAllWidgets(getApplication())
            showToast(
                if (adjustBalance) "Confirmed ${items.size} SMS ${if (items.size == 1) "entry" else "entries"}"
                else "Logged ${items.size} SMS ${if (items.size == 1) "entry" else "entries"} (balance unchanged)"
            )
        }
    }

    fun skipScannedSmsItem(candidateId: Long) {
        _pendingScannedSms.update { list -> list.filterNot { it.id == candidateId } }
    }

    fun dismissAllScannedSms() {
        _pendingScannedSms.value = emptyList()
    }
}
