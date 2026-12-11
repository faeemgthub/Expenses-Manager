package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.domain.MoneyUtils
import com.example.domain.SecurityUtils
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class MainTab(val title: String) {
    SPEND("Home"),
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
    val isInitialized: Boolean = false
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

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _deletedTxForUndo = MutableSharedFlow<TransactionEntity>(extraBufferCapacity = 4)
    val deletedTxForUndo: SharedFlow<TransactionEntity> = _deletedTxForUndo.asSharedFlow()

    private var initialPinChecked = false
    private var backgroundedAtMs: Long = 0L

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

    val uiState: StateFlow<ExpenseUiState> = combine(
        dbBundleFlow,
        repo.preferences,
        uiLocalFlow
    ) { db, prefs, local ->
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
            isInitialized = local.initialized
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
    fun addRecurring(name: String, amount: Double, category: String, dayOfMonth: Int) {
        viewModelScope.launch {
            repo.addRecurring(name, amount, category, dayOfMonth)
            showToast("Will post automatically each month")
        }
    }

    fun deleteRecurring(id: Long) {
        viewModelScope.launch { repo.deleteRecurring(id) }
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
}
