package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.AskDataAnswer
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.domain.SavedSearchPreset
import com.example.domain.SearchAndInsightsEngine
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class LedgerTab(val label: String) {
    ALL("All"),
    EXPENSES("Expenses"),
    INCOME("Income"),
    TRANSFERS("Transfers")
}

private enum class LedgerScope(val label: String) {
    TODAY("Today"),
    MONTH("Month"),
    ALL_TIME("All Time")
}

private enum class LedgerSort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    HIGHEST("Highest")
}

/**
 * Pure, testable grouping helper that prevents duplicate date sections or duplicate item rendering
 * by normalizing dates to YYYY-MM-DD, deduplicating by transaction id, and ordering deterministically.
 */
fun groupTransactionsByDate(
    transactions: List<TransactionEntity>
): List<Pair<String, List<TransactionEntity>>> {
    return transactions
        .distinctBy { it.id }
        .groupBy { it.date.trim().take(10) }
        .entries
        .sortedByDescending { it.key }
        .map { (dateKey, list) ->
            dateKey to list.sortedByDescending { it.id }
        }
}

fun groupTransfersByDate(
    transfers: List<TransferEntity>
): List<Pair<String, List<TransferEntity>>> {
    return transfers
        .distinctBy { it.id }
        .groupBy { it.date.trim().take(10) }
        .entries
        .sortedByDescending { it.key }
        .map { (dateKey, list) ->
            dateKey to list.sortedByDescending { it.id }
        }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TransactionsScreen(
    uiState: ExpenseUiState,
    listState: LazyListState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onDuplicateTransaction: (TransactionEntity) -> Unit,
    onDeleteTransactionsBatch: (List<TransactionEntity>) -> Unit,
    onDuplicateTransactionsBatch: (List<TransactionEntity>) -> Unit,
    onDeleteTransfer: (TransferEntity) -> Unit,
    onEditTransfer: (TransferEntity) -> Unit = {},
    onReclassifyTransaction: (TransactionEntity, TransactionKind) -> Unit = { _, _ -> },
    onConfirmAutoClassification: (TransactionEntity, TransactionKind) -> Unit = onReclassifyTransaction,
    onLinkTransactionToLoan: (TransactionEntity, LoanEntity, Boolean) -> Unit = { _, _, _ -> },
    onLinkTransactionToCard: (TransactionEntity, CreditCardEntity, Boolean) -> Unit = { _, _, _ -> },
    onEnterEmiInterest: (TransactionEntity, Double) -> Unit = { _, _ -> },
    onEstimateEmiInterest: (TransactionEntity, LoanEntity?) -> Unit = { _, _ -> },
    onClearEmiSplit: (TransactionEntity) -> Unit = {},
    onSaveSearchPreset: (SavedSearchPreset) -> Unit = {},
    onDeleteSearchPreset: (String) -> Unit = {},
    todayFilterTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val haptics = LocalHapticFeedback.current

    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(LedgerTab.ALL) }
    var scope by remember { mutableStateOf(LedgerScope.MONTH) }
    var sortBy by remember { mutableStateOf(LedgerSort.NEWEST) }
    var showAdvancedFilters by remember { mutableStateOf(false) }
    var fromDateFilter by remember { mutableStateOf("") }
    var toDateFilter by remember { mutableStateOf("") }
    var minAmtFilter by remember { mutableStateOf("") }
    var maxAmtFilter by remember { mutableStateOf("") }
    var activePreset by remember { mutableStateOf<SavedSearchPreset?>(null) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showAskDataPanel by remember { mutableStateOf(false) }
    var askQuestionText by remember { mutableStateOf("") }
    var askMatchedTxIds by remember { mutableStateOf<Set<Long>?>(null) }
    var detailTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingChangeTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingLinkLoanTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingLinkCardTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedAccountKey by remember { mutableStateOf<String?>(null) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val isMultiSelect = selectedIds.isNotEmpty()
    var visibleTxDayGroups by remember(
        scope, activeTab, query, selectedCategory, selectedAccountKey,
        sortBy, activePreset, askMatchedTxIds, fromDateFilter, toDateFilter, minAmtFilter, maxAmtFilter
    ) { mutableIntStateOf(40) }
    var visibleTransferDayGroups by remember(
        scope, query, selectedAccountKey, fromDateFilter, toDateFilter
    ) { mutableIntStateOf(40) }

    LaunchedEffect(todayFilterTrigger) {
        if (todayFilterTrigger > 0) {
            scope = LedgerScope.TODAY
            activeTab = LedgerTab.ALL
            query = ""
            selectedCategory = null
            selectedAccountKey = null
            activePreset = null
            askMatchedTxIds = null
        }
    }

    val allPresets = remember(uiState.prefs.savedSearchPresets) {
        SearchAndInsightsEngine.BUILT_IN_PRESETS + uiState.prefs.savedSearchPresets
    }

    val askAnswer: AskDataAnswer? = remember(
        showAskDataPanel,
        askQuestionText,
        uiState.transactions,
        uiState.transfers,
        uiState.accounts,
        uiState.loans,
        uiState.categories,
        uiState.recurring,
        uiState.cards,
        uiState.insurances,
        uiState.currency,
        uiState.hideBalances,
        uiState.viewYear,
        uiState.viewMonth
    ) {
        if (!showAskDataPanel || askQuestionText.isBlank()) null
        else SearchAndInsightsEngine.answerQuery(
            rawQuery = askQuestionText,
            transactions = uiState.transactions,
            transfers = uiState.transfers,
            accounts = uiState.accounts,
            loans = uiState.loans,
            categories = uiState.categories,
            recurring = uiState.recurring,
            cards = uiState.cards,
            insurances = uiState.insurances,
            currency = uiState.currency,
            hideBalances = uiState.hideBalances,
            referenceYear = uiState.viewYear,
            referenceMonth = uiState.viewMonth
        )
    }

    BackHandler(enabled = isMultiSelect) {
        selectedIds = emptySet()
    }

    val todayKey = MoneyUtils.todayYmd()
    val monthKey = MoneyUtils.yearMonthKey(uiState.viewYear, uiState.viewMonth)
    val monthLabel = MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)

    val scopedTransactions = remember(uiState.transactions, scope, monthKey, todayKey) {
        val unique = uiState.transactions.distinctBy { it.id }
        val base = when (scope) {
            LedgerScope.TODAY -> unique.filter { it.date.trim().take(10) == todayKey }
            LedgerScope.MONTH -> unique.filter { it.date.trim().startsWith(monthKey) }
            LedgerScope.ALL_TIME -> unique
        }
        base.sortedWith(compareByDescending<TransactionEntity> { it.date.trim().take(10) }.thenByDescending { it.id })
    }

    val filteredTransactions = remember(
        scopedTransactions,
        activeTab,
        query,
        selectedCategory,
        selectedAccountKey,
        fromDateFilter,
        toDateFilter,
        minAmtFilter,
        maxAmtFilter,
        sortBy,
        activePreset,
        askMatchedTxIds,
        uiState.accounts,
        uiState.cards,
        uiState.currency
    ) {
        if (activeTab == LedgerTab.TRANSFERS) emptyList()
        else {
            val minAmt = MoneyUtils.parseDecimalInput(minAmtFilter)
            val maxAmt = MoneyUtils.parseDecimalInput(maxAmtFilter)
            val presetRef = activePreset
            val askIds = askMatchedTxIds
            val filtered = scopedTransactions.filter { tx ->
                val tabOk = when (activeTab) {
                    LedgerTab.ALL -> true
                    LedgerTab.EXPENSES -> !tx.isIncome
                    LedgerTab.INCOME -> tx.isIncome
                    LedgerTab.TRANSFERS -> false
                }
                val catOk = selectedCategory == null || tx.category == selectedCategory
                val accOk = selectedAccountKey == null || tx.paymentMode == selectedAccountKey
                val txDate = tx.date.trim().take(10)
                val fromOk = fromDateFilter.isBlank() || txDate >= fromDateFilter
                val toOk = toDateFilter.isBlank() || txDate <= toDateFilter
                val minOk = minAmt == null || tx.amount >= minAmt
                val maxOk = maxAmt == null || tx.amount <= maxAmt
                val qOk = uiState.matchesSearch(tx, query)
                val presetOk = presetRef == null || SearchAndInsightsEngine.matchesPreset(
                    tx = tx,
                    preset = presetRef,
                    accounts = uiState.accounts,
                    cards = uiState.cards,
                    currency = uiState.currency
                )
                val askOk = askIds == null || tx.id in askIds
                tabOk && catOk && accOk && fromOk && toOk && minOk && maxOk && qOk && presetOk && askOk
            }
            when (sortBy) {
                LedgerSort.NEWEST -> filtered.sortedWith(compareByDescending<TransactionEntity> { it.date.trim().take(10) }.thenByDescending { it.id })
                LedgerSort.OLDEST -> filtered.sortedWith(compareBy<TransactionEntity> { it.date.trim().take(10) }.thenBy { it.id })
                LedgerSort.HIGHEST -> filtered.sortedWith(compareByDescending<TransactionEntity> { it.amount }.thenByDescending { it.date.trim().take(10) })
            }
        }
    }

    val filteredTransfers = remember(
        uiState.transfers,
        scope,
        monthKey,
        query,
        selectedAccountKey,
        fromDateFilter,
        toDateFilter,
        uiState.accounts,
        uiState.cards
    ) {
        val q = query.trim().lowercase()
        uiState.transfers
            .distinctBy { it.id }
            .filter { tr ->
                val scopeOk = when (scope) {
                    LedgerScope.TODAY -> tr.date.trim().take(10) == todayKey
                    LedgerScope.MONTH -> tr.date.trim().startsWith(monthKey)
                    LedgerScope.ALL_TIME -> true
                }
                val trDate = tr.date.trim().take(10)
                val fromOk = fromDateFilter.isBlank() || trDate >= fromDateFilter
                val toOk = toDateFilter.isBlank() || trDate <= toDateFilter
                val accOk = selectedAccountKey == null ||
                    tr.fromAccount == selectedAccountKey ||
                    tr.toAccount == selectedAccountKey
                val qOk = if (q.isEmpty()) true else {
                    val fromName = uiState.paymentModeName(tr.fromAccount).lowercase()
                    val toName = uiState.paymentModeName(tr.toAccount).lowercase()
                    fromName.contains(q) || toName.contains(q) || "transfer".contains(q)
                }
                scopeOk && fromOk && toOk && accOk && qOk
            }
    }

    var collapseRepeatedMerchants by remember { mutableStateOf(false) }

    val groupedTransactions = remember(filteredTransactions, sortBy) {
        val grouped = groupTransactionsByDate(filteredTransactions)
        when (sortBy) {
            LedgerSort.NEWEST -> grouped
            LedgerSort.OLDEST -> grouped.reversed().map { (d, items) -> d to items.reversed() }
            LedgerSort.HIGHEST -> listOf("HIGHEST" to filteredTransactions)
        }
    }
    val pagedGroupedTransactions = remember(groupedTransactions, visibleTxDayGroups) {
        groupedTransactions.take(visibleTxDayGroups)
    }
    val groupedTransfers = remember(filteredTransfers) {
        groupTransfersByDate(filteredTransfers)
    }
    val pagedGroupedTransfers = remember(groupedTransfers, visibleTransferDayGroups) {
        groupedTransfers.take(visibleTransferDayGroups)
    }

    val activitySummary = remember(filteredTransactions, filteredTransfers, uiState.accounts, uiState.loans) {
        FinancialAnalyticsEngine.summarizePeriod(
            transactions = filteredTransactions,
            transfers = filteredTransfers,
            accounts = uiState.accounts,
            startYmd = "0000-01-01",
            endYmd = "9999-12-31",
            allTransactionsForBalance = uiState.transactions,
            loans = uiState.loans
        )
    }
    val summaryIncome = activitySummary.totalIncome
    val summaryExpense = activitySummary.totalRealExpenses
    val summaryNet = activitySummary.savingsAmount
    val summaryTransfer = remember(filteredTransfers) {
        filteredTransfers.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
    }

    val selectedTxObjects = remember(selectedIds, filteredTransactions) {
        filteredTransactions.filter { it.id in selectedIds }
    }

    val needsReviewCount = remember(uiState.transactions, allPresets) {
        val reviewPreset = allPresets.firstOrNull { it.onlyNeedsReview } ?: return@remember 0
        uiState.transactions.count { tx ->
            SearchAndInsightsEngine.matchesPreset(
                tx = tx,
                preset = reviewPreset,
                accounts = uiState.accounts,
                cards = uiState.cards,
                currency = uiState.currency
            )
        }
    }
    val inspected = detailTx?.let { current ->
        uiState.transactions.firstOrNull { it.id == current.id } ?: current
    }
    var widePaneState by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWidePane = maxWidth >= 840.dp
        LaunchedEffect(isWidePane) { widePaneState = isWidePane }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(if (isWidePane) 16.dp else 0.dp)
        ) {
            Column(
                modifier = if (isWidePane) {
                    Modifier.weight(1.12f).fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }
            ) {
                // Contextual Multi-Select Bar
                AnimatedVisibility(visible = isMultiSelect) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Exit selection")
                        }
                        Column {
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            val sum = selectedTxObjects.sumOf { if (it.isIncome) it.amount else -it.amount }
                            Text(
                                text = "Net ${MoneyUtils.displayMoney(sum, uiState.currency, uiState.hideBalances)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = mc.mutedText
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedIds = if (selectedIds.size == filteredTransactions.size) {
                                    emptySet()
                                } else {
                                    filteredTransactions.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("tx_select_all_btn")
                        ) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDuplicateTransactionsBatch(selectedTxObjects)
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.testTag("tx_duplicate_batch_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate selected")
                        }
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDeleteTransactionsBatch(selectedTxObjects)
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.testTag("tx_delete_batch_btn")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete selected", tint = mc.danger)
                        }
                    }
                }
            }
        }

        val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("activity_list"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ============================================================
            // A. CLEAN HEADER (Activity + Month Selector + All Time toggle)
            // ============================================================
            item(key = "activity_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.activity_title),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = OutfitDisplay,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            letterSpacing = (-0.5).sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (scope == LedgerScope.MONTH) {
                            Surface(
                                shape = CircleShape,
                                color = mc.cardBackground,
                                border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.8f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    IconButton(
                                        onClick = onPrevMonth,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ChevronLeft,
                                            contentDescription = "Previous month",
                                            tint = mc.mutedText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = monthLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = onNextMonth,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = "Next month",
                                            tint = mc.mutedText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (scope == LedgerScope.TODAY) {
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { scope = LedgerScope.MONTH }
                                    .testTag("ledger_today_chip"),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Today",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Clear today filter",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    scope = when (scope) {
                                        LedgerScope.TODAY -> LedgerScope.MONTH
                                        LedgerScope.MONTH -> LedgerScope.ALL_TIME
                                        LedgerScope.ALL_TIME -> LedgerScope.MONTH
                                    }
                                }
                                .testTag("ledger_scope_toggle"),
                            shape = CircleShape,
                            color = if (scope == LedgerScope.ALL_TIME) MaterialTheme.colorScheme.primary else mc.cardBackground,
                            border = BorderStroke(
                                1.dp,
                                if (scope == LedgerScope.ALL_TIME) MaterialTheme.colorScheme.primary else mc.dividerLine.copy(alpha = 0.8f)
                            )
                        ) {
                            Text(
                                text = when (scope) {
                                    LedgerScope.TODAY -> "Month"
                                    LedgerScope.ALL_TIME -> "All Time"
                                    LedgerScope.MONTH -> "All"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (scope == LedgerScope.ALL_TIME) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // ============================================================
            // B. FULL-WIDTH SEARCH BAR + ASK YOUR DATA + FILTER PRESETS
            // ============================================================
            item(key = "activity_search") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = mc.cardBackground,
                            border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.8f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            TextField(
                                value = query,
                                onValueChange = {
                                    query = it
                                    if (askMatchedTxIds != null) askMatchedTxIds = null
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.activity_search_placeholder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = mc.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.activity_search_placeholder),
                                        tint = mc.mutedText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = if (query.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = mc.mutedText)
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ledger_search_input")
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showAskDataPanel = !showAskDataPanel }
                                .testTag("ask_data_toggle_btn"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (showAskDataPanel) MaterialTheme.colorScheme.primary else mc.cardBackground,
                            border = BorderStroke(
                                1.dp,
                                if (showAskDataPanel) MaterialTheme.colorScheme.primary else mc.dividerLine.copy(alpha = 0.8f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = stringResource(R.string.cd_ask_your_data),
                                    tint = if (showAskDataPanel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.ask_data_short),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (showAskDataPanel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Saved & Built-in Filter Presets strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        allPresets.forEach { preset ->
                            val selected = activePreset?.id == preset.id
                            val chipLabel = if (preset.onlyNeedsReview && needsReviewCount > 0) {
                                "${preset.name} ($needsReviewCount)"
                            } else {
                                preset.name
                            }
                            FilterPillChip(
                                label = chipLabel,
                                selected = selected,
                                onClick = {
                                    if (selected) {
                                        activePreset = null
                                    } else {
                                        activePreset = preset
                                        askMatchedTxIds = null
                                        scope = LedgerScope.ALL_TIME
                                        activeTab = when (preset.tab) {
                                            "EXPENSES" -> LedgerTab.EXPENSES
                                            "INCOME" -> LedgerTab.INCOME
                                            else -> LedgerTab.ALL
                                        }
                                        if (preset.query.isNotBlank()) query = preset.query
                                        selectedCategory = preset.category
                                        selectedAccountKey = preset.accountKey
                                        fromDateFilter = preset.fromDate
                                        toDateFilter = preset.toDate
                                        minAmtFilter = preset.minAmount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
                                        maxAmtFilter = preset.maxAmount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
                                    }
                                }
                            )
                        }
                        if (query.isNotBlank() || selectedCategory != null || selectedAccountKey != null ||
                            fromDateFilter.isNotBlank() || toDateFilter.isNotBlank() ||
                            minAmtFilter.isNotBlank() || maxAmtFilter.isNotBlank()
                        ) {
                            FilterPillChip(
                                label = "+ Save filter",
                                selected = false,
                                onClick = { showSavePresetDialog = true }
                            )
                        }
                    }

                    AnimatedVisibility(visible = showAskDataPanel) {
                        FintechCard(
                            contentPadding = 14.dp,
                            cornerRadius = 18.dp,
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            modifier = Modifier.testTag("ask_data_panel")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.ask_data_title_on_device),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (askMatchedTxIds != null) {
                                        TextButton(
                                            onClick = { askMatchedTxIds = null },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("Reset list filter", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = askQuestionText,
                                    onValueChange = { askQuestionText = it },
                                    placeholder = { Text(stringResource(R.string.ask_data_hint)) },
                                    singleLine = true,
                                    trailingIcon = if (askQuestionText.isNotBlank()) {
                                        {
                                            IconButton(onClick = {
                                                askQuestionText = ""
                                                askMatchedTxIds = null
                                            }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Clear question")
                                            }
                                        }
                                    } else null,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("ask_data_input")
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "how much on food last month",
                                        "total emi interest this year",
                                        "biggest expense this month",
                                        "savings rate last month",
                                        "subscriptions total"
                                    ).forEach { sample ->
                                        FilterPillChip(
                                            label = sample,
                                            selected = askQuestionText.equals(sample, ignoreCase = true),
                                            onClick = { askQuestionText = sample }
                                        )
                                    }
                                }
                                askAnswer?.let { ans ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = mc.surfacePill,
                                        modifier = Modifier.fillMaxWidth().testTag("ask_data_answer_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = ans.headline,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (ans.understood) MaterialTheme.colorScheme.primary else mc.warning
                                            )
                                            Text(
                                                text = ans.detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = mc.mutedText
                                            )
                                            ans.warningNote?.let { warn ->
                                                Text(
                                                    text = warn,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.warning
                                                )
                                            }
                                            if (ans.matchingTxIds.isNotEmpty()) {
                                                OutlinedButton(
                                                    onClick = {
                                                        askMatchedTxIds = ans.matchingTxIds.toSet()
                                                        scope = LedgerScope.ALL_TIME
                                                        activeTab = LedgerTab.ALL
                                                        activePreset = null
                                                    },
                                                    shape = CircleShape,
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("ask_data_view_matches_btn")
                                                ) {
                                                    Text("Filter list to ${ans.matchingTxIds.size} matching entries", style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ============================================================
            // C. TRANSACTION TYPE SEGMENTED SELECTOR
            // ============================================================
            item(key = "activity_tabs") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = mc.cardBackground,
                    border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.72f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LedgerTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        activeTab = tab
                                        selectedIds = emptySet()
                                        if (tab == LedgerTab.TRANSFERS || tab == LedgerTab.INCOME) {
                                            selectedCategory = null
                                        }
                                    }
                                    .testTag("ledger_tab_${tab.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ============================================================
            // D. COMPACT FILTER CHIPS (WITH RIGHT-EDGE SCROLL FADE)
            // ============================================================
            item(key = "activity_filter_chips") {
                val accOptions = uiState.accountOptions()
                val hasAdvanced = fromDateFilter.isNotBlank() || toDateFilter.isNotBlank() ||
                    minAmtFilter.isNotBlank() || maxAmtFilter.isNotBlank()
                val chipScroll = rememberScrollState()
                val screenBg = MaterialTheme.colorScheme.background
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(chipScroll)
                                .padding(end = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterPillChip(
                                label = "Sort: ${sortBy.label}",
                                selected = sortBy != LedgerSort.NEWEST,
                                onClick = {
                                    val nextOrd = (sortBy.ordinal + 1) % LedgerSort.entries.size
                                    sortBy = LedgerSort.entries[nextOrd]
                                }
                            )
                            FilterPillChip(
                                label = if (hasAdvanced) "Date/Amt •" else "Date & Amt",
                                selected = showAdvancedFilters || hasAdvanced,
                                onClick = { showAdvancedFilters = !showAdvancedFilters }
                            )
                            if (activeTab != LedgerTab.TRANSFERS) {
                                FilterPillChip(
                                    label = if (collapseRepeatedMerchants) "Grouped" else "Group repeats",
                                    selected = collapseRepeatedMerchants,
                                    onClick = { collapseRepeatedMerchants = !collapseRepeatedMerchants }
                                )
                            }
                            if (selectedCategory != null || selectedAccountKey != null || hasAdvanced || activePreset != null || askMatchedTxIds != null) {
                                FilterPillChip(
                                    label = "Clear all",
                                    selected = true,
                                    onClick = {
                                        selectedCategory = null
                                        selectedAccountKey = null
                                        fromDateFilter = ""
                                        toDateFilter = ""
                                        minAmtFilter = ""
                                        maxAmtFilter = ""
                                        activePreset = null
                                        askMatchedTxIds = null
                                    }
                                )
                            }
                            accOptions.forEach { acc ->
                                FilterPillChip(
                                    label = acc.label,
                                    selected = selectedAccountKey == acc.key,
                                    onClick = {
                                        selectedAccountKey = if (selectedAccountKey == acc.key) null else acc.key
                                    }
                                )
                            }
                            if (activeTab == LedgerTab.ALL || activeTab == LedgerTab.EXPENSES) {
                                uiState.categories.forEach { cat ->
                                    FilterPillChip(
                                        label = cat.name,
                                        selected = selectedCategory == cat.name,
                                        onClick = {
                                            selectedCategory = if (selectedCategory == cat.name) null else cat.name
                                        }
                                    )
                                }
                            }
                        }
                        if (chipScroll.maxValue > 0 && chipScroll.value < chipScroll.maxValue) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(34.dp)
                                    .height(44.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, screenBg)
                                        )
                                    )
                            )
                        }
                    }

                    AnimatedVisibility(visible = showAdvancedFilters) {
                        FintechCard(contentPadding = 12.dp, cornerRadius = 16.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DatePickerField(
                                        dateYmd = fromDateFilter,
                                        onDateSelected = { fromDateFilter = it; scope = LedgerScope.ALL_TIME },
                                        label = "From date",
                                        placeholder = "DD-MM-YYYY",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DatePickerField(
                                        dateYmd = toDateFilter,
                                        onDateSelected = { toDateFilter = it; scope = LedgerScope.ALL_TIME },
                                        label = "To date",
                                        placeholder = "DD-MM-YYYY",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MoneyTextField(
                                        value = minAmtFilter,
                                        onValueChange = { minAmtFilter = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                                        label = "Min (${uiState.currency})",
                                        placeholder = "0",
                                        modifier = Modifier.weight(1f)
                                    )
                                    MoneyTextField(
                                        value = maxAmtFilter,
                                        onValueChange = { maxAmtFilter = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                                        label = "Max (${uiState.currency})",
                                        placeholder = "Any",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ============================================================
            // E. CLEAN FINANCIAL SUMMARY STRIP
            // ============================================================
            item(key = "activity_summary_strip") {
                FintechCard(contentPadding = 16.dp) {
                    if (activeTab == LedgerTab.TRANSFERS) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "INTERNAL TRANSFERS",
                                    style = MoneyTextStyles.sectionOverline,
                                    color = mc.mutedText
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = MoneyUtils.displayMoney(summaryTransfer, uiState.currency, uiState.hideBalances),
                                    style = MoneyTextStyles.metricTileAmount,
                                    color = mc.transfer
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = mc.transfer.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "${filteredTransfers.size} moves · Neutral P&L",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = mc.transfer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ActivitySummaryCol(
                                label = "Income",
                                value = MoneyUtils.displayMoney(summaryIncome, uiState.currency, uiState.hideBalances, compact = abs(summaryIncome) >= 100000),
                                color = mc.income,
                                align = Alignment.Start,
                                modifier = Modifier.weight(1f)
                            )
                            ActivitySummaryCol(
                                label = "Expenses",
                                value = MoneyUtils.displayMoney(summaryExpense, uiState.currency, uiState.hideBalances, compact = abs(summaryExpense) >= 100000),
                                color = mc.danger,
                                align = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            )
                            ActivitySummaryCol(
                                label = "Net (${filteredTransactions.size})",
                                value = (if (summaryNet >= 0.0) "+" else "−") +
                                    MoneyUtils.displayMoney(abs(summaryNet), uiState.currency, uiState.hideBalances, compact = abs(summaryNet) >= 100000),
                                color = if (summaryNet >= 0.0) mc.income else mc.danger,
                                align = Alignment.End,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // ============================================================
            // F. CLEAN DATE-GROUPED TIMELINE (HAIRLINE-SEPARATED ROWS)
            // ============================================================
            if (activeTab == LedgerTab.TRANSFERS) {
                if (groupedTransfers.isEmpty()) {
                    item(key = "empty_transfers") {
                        FintechCard {
                            EmptyStateBox(
                                icon = Icons.Rounded.SwapHoriz,
                                title = "No transfers found",
                                subtitle = "Transfers move money between accounts without changing income or expenses."
                            )
                        }
                    }
                } else {
                    items(pagedGroupedTransfers, key = { "tr_day_${it.first}" }) { (dateStr, dayTransfers) ->
                        Column(
                            modifier = Modifier.animateItem(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = MoneyUtils.formatDisplayDate(dateStr),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = mc.mutedText
                                )
                                Text(
                                    text = MoneyUtils.displayMoney(dayTransfers.sumOf { it.amount }, uiState.currency, uiState.hideBalances),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = mc.transfer
                                )
                            }

                            FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                                dayTransfers.forEachIndexed { idx, tr ->
                                    if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                                    TransferTimelineRow(
                                        tr = tr,
                                        uiState = uiState,
                                        onEdit = { onEditTransfer(tr) },
                                        onDelete = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDeleteTransfer(tr)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    if (groupedTransfers.size > pagedGroupedTransfers.size) {
                        item(key = "transfers_show_more") {
                            val remainingDays = groupedTransfers.size - pagedGroupedTransfers.size
                            OutlinedButton(
                                onClick = { visibleTransferDayGroups += 40 },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("activity_show_more_transfers_btn")
                            ) {
                                Text(
                                    text = "Show more days ($remainingDays remaining)",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            } else {
                if (groupedTransactions.isEmpty()) {
                    item(key = "empty_txs") {
                        FintechCard {
                            EmptyStateBox(
                                icon = Icons.Rounded.ReceiptLong,
                                title = "No transactions found",
                                subtitle = "Try switching to All Time, clearing filters, or tap + to add an entry."
                            )
                        }
                    }
                } else {
                    items(pagedGroupedTransactions, key = { "tx_day_${it.first}" }) { (dateStr, dayItems) ->
                        val dayNet = dayItems.sumOf { if (it.isIncome) it.amount else -it.amount }
                        val dayNetStr = if (uiState.hideBalances) {
                            "${uiState.currency}••••"
                        } else {
                            (if (dayNet >= 0.0) "+" else "−") + MoneyUtils.formatMoney(abs(dayNet), uiState.currency)
                        }

                        // Optional opt-in grouping of repeated identical merchants
                        val displayClusters = remember(dayItems, collapseRepeatedMerchants, isMultiSelect) {
                            if (!collapseRepeatedMerchants || isMultiSelect) {
                                dayItems.map { listOf(it) }
                            } else {
                                dayItems.groupBy { tx ->
                                    "${tx.note.trim().lowercase()}|${tx.category}|${tx.isIncome}|${tx.paymentMode}"
                                }.values.toList()
                            }
                        }

                        Column(
                            modifier = Modifier.animateItem(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Crisp Date & Daily Total Header using unified "Sun, 13 Dec" format
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (dateStr == "HIGHEST") "Highest Amount" else MoneyUtils.formatDisplayDate(dateStr),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = mc.mutedText
                                )
                                Text(
                                    text = dayNetStr,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (dayNet >= 0.0) mc.income else mc.mutedText
                                )
                            }

                            // Unified day container with clean hairline dividers between rows
                            FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                                displayClusters.forEachIndexed { idx, cluster ->
                                    if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                                    val tx = cluster.first()
                                    if (cluster.size > 1) {
                                        val clusterTotal = cluster.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
                                        val cat = uiState.categoryInfo(tx.category)
                                        val catColor = parseHexColor(cat.colorHex)
                                        val pm = uiState.paymentModeName(tx.paymentMode)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { detailTx = tx }
                                                .heightIn(min = 56.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            CategoryIconTile(
                                                categoryName = tx.category,
                                                emoji = cat.emoji,
                                                color = if (tx.isIncome) mc.income else catColor,
                                                size = 42.dp,
                                                cornerRadius = 13.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = tx.note.ifBlank { tx.category },
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = mc.surfacePill
                                                    ) {
                                                        Text(
                                                            text = "×${cluster.size}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = mc.mutedText,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = buildString {
                                                        append(tx.category)
                                                        if (pm.isNotBlank()) append(" · $pm")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = mc.mutedText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = if (uiState.hideBalances) "${uiState.currency}••••" else {
                                                    (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(clusterTotal, uiState.currency)
                                                },
                                                style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                                                color = if (tx.isIncome) mc.income else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    } else {
                                        val isSelected = tx.id in selectedIds
                                        SwipeableTimelineRow(
                                            tx = tx,
                                            uiState = uiState,
                                            isMultiSelect = isMultiSelect,
                                            isSelected = isSelected,
                                            onClick = {
                                                if (isMultiSelect) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    selectedIds = if (isSelected) selectedIds - tx.id else selectedIds + tx.id
                                                } else {
                                                    detailTx = tx
                                                }
                                            },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                selectedIds = if (isSelected) selectedIds - tx.id else selectedIds + tx.id
                                            },
                                            onEdit = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onEditTransaction(tx)
                                            },
                                            onDuplicate = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onDuplicateTransaction(tx)
                                            },
                                            onDelete = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onDeleteTransaction(tx)
                                            },
                                            onConfirmAutoClassification = { info ->
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onConfirmAutoClassification(tx, info.kind)
                                                if (info.needsLoanLink && uiState.loans.isNotEmpty()) {
                                                    pendingLinkLoanTx = tx
                                                } else if (info.needsCardLink && uiState.cards.isNotEmpty()) {
                                                    pendingLinkCardTx = tx
                                                }
                                            },
                                            onChangeClassification = { pendingChangeTx = tx },
                                            onLinkLoan = { pendingLinkLoanTx = tx },
                                            onLinkCard = { pendingLinkCardTx = tx }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (groupedTransactions.size > pagedGroupedTransactions.size) {
                        item(key = "txs_show_more") {
                            val remainingDays = groupedTransactions.size - pagedGroupedTransactions.size
                            OutlinedButton(
                                onClick = { visibleTxDayGroups += 40 },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("activity_show_more_btn")
                            ) {
                                Text(
                                    text = "Show more days ($remainingDays remaining)",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
            }

            if (isWidePane) {
                val wideSelected = inspected ?: filteredTransactions.firstOrNull()
                val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp
                Box(
                    modifier = Modifier
                        .weight(0.88f)
                        .fillMaxHeight()
                        .padding(top = 8.dp, end = 18.dp, bottom = bottomClearance)
                        .testTag("activity_wide_detail_pane")
                ) {
                    if (wideSelected == null) {
                        FintechCard(contentPadding = 20.dp, cornerRadius = 24.dp) {
                            EmptyStateBox(
                                icon = Icons.Rounded.ReceiptLong,
                                title = "Select an entry",
                                subtitle = "Tap any transaction on the left to inspect how it is counted and manage EMI or loan links."
                            )
                        }
                    } else {
                        FintechCard(contentPadding = 0.dp, cornerRadius = 24.dp, modifier = Modifier.fillMaxHeight()) {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                TransactionDetailAuditSheet(
                                    tx = wideSelected,
                                    uiState = uiState,
                                    onReclassify = { newKind ->
                                        onReclassifyTransaction(wideSelected, newKind)
                                        if (newKind == TransactionKind.LOAN_EMI_REPAYMENT &&
                                            uiState.loans.isNotEmpty() &&
                                            FinancialAnalyticsEngine.extractLoanIdFromTags(wideSelected.tags) == null
                                        ) {
                                            pendingLinkLoanTx = wideSelected
                                        } else if (newKind == TransactionKind.CREDIT_CARD_PAYMENT &&
                                            uiState.cards.isNotEmpty() &&
                                            MoneyUtils.extractCardIdFromTags(wideSelected.tags) == null
                                        ) {
                                            pendingLinkCardTx = wideSelected
                                        }
                                    },
                                    onConfirmAutoClassification = { info ->
                                        onConfirmAutoClassification(wideSelected, info.kind)
                                        if (info.needsLoanLink && uiState.loans.isNotEmpty()) {
                                            pendingLinkLoanTx = wideSelected
                                        } else if (info.needsCardLink && uiState.cards.isNotEmpty()) {
                                            pendingLinkCardTx = wideSelected
                                        }
                                    },
                                    onChangeClassification = { pendingChangeTx = wideSelected },
                                    onLinkLoan = { pendingLinkLoanTx = wideSelected },
                                    onLinkCard = { pendingLinkCardTx = wideSelected },
                                    onEnterEmiInterest = { interestVal -> onEnterEmiInterest(wideSelected, interestVal) },
                                    onEstimateEmiInterest = { loan -> onEstimateEmiInterest(wideSelected, loan) },
                                    onClearEmiSplit = { onClearEmiSplit(wideSelected) },
                                    onEdit = { onEditTransaction(wideSelected) },
                                    onDuplicate = { onDuplicateTransaction(wideSelected) },
                                    onDelete = {
                                        if (detailTx?.id == wideSelected.id) detailTx = null
                                        onDeleteTransaction(wideSelected)
                                    },
                                    onClose = { detailTx = null }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Transaction Detail & Audit Bottom Sheet (for compact phones)
    if (!widePaneState && inspected != null) {
        ModalBottomSheet(
            onDismissRequest = { detailTx = null },
            containerColor = mc.cardBackground
        ) {
            TransactionDetailAuditSheet(
                tx = inspected,
                uiState = uiState,
                onReclassify = { newKind ->
                    onReclassifyTransaction(inspected, newKind)
                    if (newKind == TransactionKind.LOAN_EMI_REPAYMENT &&
                        uiState.loans.isNotEmpty() &&
                        FinancialAnalyticsEngine.extractLoanIdFromTags(inspected.tags) == null
                    ) {
                        pendingLinkLoanTx = inspected
                    } else if (newKind == TransactionKind.CREDIT_CARD_PAYMENT &&
                        uiState.cards.isNotEmpty() &&
                        MoneyUtils.extractCardIdFromTags(inspected.tags) == null
                    ) {
                        pendingLinkCardTx = inspected
                    }
                },
                onConfirmAutoClassification = { info ->
                    onConfirmAutoClassification(inspected, info.kind)
                    if (info.needsLoanLink && uiState.loans.isNotEmpty()) {
                        pendingLinkLoanTx = inspected
                    } else if (info.needsCardLink && uiState.cards.isNotEmpty()) {
                        pendingLinkCardTx = inspected
                    }
                },
                onChangeClassification = { pendingChangeTx = inspected },
                onLinkLoan = { pendingLinkLoanTx = inspected },
                onLinkCard = { pendingLinkCardTx = inspected },
                onEnterEmiInterest = { interestVal -> onEnterEmiInterest(inspected, interestVal) },
                onEstimateEmiInterest = { loan -> onEstimateEmiInterest(inspected, loan) },
                onClearEmiSplit = { onClearEmiSplit(inspected) },
                onEdit = {
                    detailTx = null
                    onEditTransaction(inspected)
                },
                onDuplicate = {
                    detailTx = null
                    onDuplicateTransaction(inspected)
                },
                onDelete = {
                    detailTx = null
                    onDeleteTransaction(inspected)
                },
                onClose = { detailTx = null }
            )
        }
    }

    pendingChangeTx?.let { targetTx ->
        val currentKind = FinancialAnalyticsEngine.classifyTransaction(targetTx)
        ChangeTransactionClassificationDialog(
            tx = targetTx,
            currentKind = currentKind,
            onSelectKind = { newKind ->
                pendingChangeTx = null
                onReclassifyTransaction(targetTx, newKind)
                if (newKind == TransactionKind.LOAN_EMI_REPAYMENT &&
                    uiState.loans.isNotEmpty() &&
                    FinancialAnalyticsEngine.extractLoanIdFromTags(targetTx.tags) == null
                ) {
                    pendingLinkLoanTx = targetTx
                } else if (newKind == TransactionKind.CREDIT_CARD_PAYMENT &&
                    uiState.cards.isNotEmpty() &&
                    MoneyUtils.extractCardIdFromTags(targetTx.tags) == null
                ) {
                    pendingLinkCardTx = targetTx
                }
            },
            onDismiss = { pendingChangeTx = null }
        )
    }

    pendingLinkLoanTx?.let { targetTx ->
        LinkMatchingLoanDialog(
            tx = targetTx,
            loans = uiState.loans,
            suggestedLoan = FinancialAnalyticsEngine.findBestMatchingLoan(targetTx, uiState.loans),
            currency = uiState.currency,
            onLink = { loan, adjustBalance ->
                pendingLinkLoanTx = null
                onLinkTransactionToLoan(targetTx, loan, adjustBalance)
            },
            onDismiss = { pendingLinkLoanTx = null }
        )
    }

    pendingLinkCardTx?.let { targetTx ->
        LinkMatchingCardDialog(
            tx = targetTx,
            cards = uiState.cards,
            suggestedCard = FinancialAnalyticsEngine.findBestMatchingCard(targetTx, uiState.cards),
            currency = uiState.currency,
            onLink = { card, adjustBalance ->
                pendingLinkCardTx = null
                onLinkTransactionToCard(targetTx, card, adjustBalance)
            },
            onDismiss = { pendingLinkCardTx = null }
        )
    }

    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = mc.cardBackground,
            title = { Text("Save Filter Preset", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Save your current search query and active filters for 1-tap reuse.", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("Preset name") },
                        placeholder = { Text("e.g. Dining this year") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (uiState.prefs.savedSearchPresets.isNotEmpty()) {
                        Text("Existing presets:", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        uiState.prefs.savedSearchPresets.forEach { existing ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(existing.name, style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { onDeleteSearchPreset(existing.id) }) {
                                    Text("Delete", color = mc.danger, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = presetName.isNotBlank(),
                    onClick = {
                        val preset = SavedSearchPreset(
                            id = "preset_${System.currentTimeMillis()}",
                            name = presetName.trim(),
                            query = query.trim(),
                            tab = activeTab.name,
                            category = selectedCategory,
                            accountKey = selectedAccountKey,
                            fromDate = fromDateFilter,
                            toDate = toDateFilter,
                            minAmount = MoneyUtils.parseDecimalInput(minAmtFilter),
                            maxAmount = MoneyUtils.parseDecimalInput(maxAmtFilter),
                            isBuiltIn = false
                        )
                        onSaveSearchPreset(preset)
                        activePreset = preset
                        showSavePresetDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun FilterPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else mc.cardBackground,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else mc.dividerLine.copy(alpha = 0.72f)
        )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else mc.mutedText,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ActivitySummaryCol(
    label: String,
    value: String,
    color: Color,
    align: Alignment.Horizontal,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = mc.mutedText,
            maxLines = 1
        )
        Text(
            text = value,
            style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun SwipeableTimelineRow(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    isMultiSelect: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onConfirmAutoClassification: (FinancialAnalyticsEngine.TransactionClassificationInfo) -> Unit = {},
    onChangeClassification: () -> Unit = {},
    onLinkLoan: () -> Unit = {},
    onLinkCard: () -> Unit = {}
) {
    val mc = LocalMoneyColors.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    onDuplicate()
                    false
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    onDelete()
                    true
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = !isMultiSelect,
        enableDismissFromEndToStart = !isMultiSelect,
        backgroundContent = {
            val dir = dismissState.dismissDirection
            val bgColor by animateColorAsState(
                targetValue = when (dir) {
                    SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primary
                    SwipeToDismissBoxValue.EndToStart -> mc.danger
                    else -> Color.Transparent
                },
                label = "swipe_bg_${tx.id}"
            )
            val alignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = alignment
            ) {
                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate", tint = Color.White)
                        Text("Duplicate", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = Color.White)
                    }
                }
            }
        }
    ) {
        val cat = uiState.categoryInfo(tx.category)
        val catColor = parseHexColor(cat.colorHex)
        val txKind = remember(tx.id, tx.txKind, tx.tags, tx.note, tx.category, tx.isIncome) {
            FinancialAnalyticsEngine.classifyTransaction(tx)
        }
        val subtitle = buildString {
            append(tx.category)
            if (txKind != TransactionKind.CONSUMPTION_EXPENSE && txKind != TransactionKind.INCOME) {
                append(" · ${txKind.label}")
            }
            val pm = uiState.paymentModeName(tx.paymentMode)
            if (pm.isNotBlank()) append(" · $pm")
            if (tx.receiptUri.isNotBlank()) append(" · 📎")
            if (tx.tags.isNotBlank()) {
                val tagText = tx.tags.split(Regex("""\s*,\s*"""))
                    .filter { it.isNotBlank() && !it.startsWith("card:") && !it.startsWith("loan:") }
                    .take(2)
                    .joinToString(" ") { "#$it" }
                if (tagText.isNotEmpty()) append(" · $tagText")
            }
        }

        val rowBg = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.cardBackground
        val amountColor = if (tx.isIncome) mc.income else MaterialTheme.colorScheme.onSurface
        val amountText = if (uiState.hideBalances) {
            "${uiState.currency}••••"
        } else {
            (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(tx.amount, uiState.currency)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 16.dp, vertical = 13.dp)
                .testTag("ledger_tx_${tx.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isMultiSelect) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.size(24.dp)
                )
            } else {
                CategoryIconTile(
                    categoryName = tx.category,
                    emoji = cat.emoji,
                    color = if (tx.isIncome) mc.income else catColor,
                    size = 42.dp,
                    cornerRadius = 13.dp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tx.note.ifBlank { tx.category },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isMultiSelect) {
                    AutoClassificationActionRow(
                        tx = tx,
                        uiState = uiState,
                        onConfirm = onConfirmAutoClassification,
                        onChangeClick = onChangeClassification,
                        onLinkLoanClick = onLinkLoan,
                        onLinkCardClick = onLinkCard,
                        testTagPrefix = "tx"
                    )
                }
            }

            Text(
                text = amountText,
                style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                color = amountColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TransferTimelineRow(
    tr: TransferEntity,
    uiState: ExpenseUiState,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val fromName = uiState.paymentModeName(tr.fromAccount).ifBlank { tr.fromAccount }
    val toName = uiState.paymentModeName(tr.toAccount).ifBlank { tr.toAccount }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("ledger_transfer_${tr.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(mc.transfer.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = "Transfer $fromName to $toName",
                tint = mc.transfer,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$fromName → $toName",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Internal transfer · ${MoneyUtils.formatDisplayDate(tr.date)}",
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText
            )
        }
        Text(
            text = MoneyUtils.displayMoney(tr.amount, uiState.currency, uiState.hideBalances),
            style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
            color = mc.transfer
        )
        IconButton(
            onClick = onEdit
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit transfer",
                tint = mc.mutedText,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(
            onClick = onDelete
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete transfer",
                tint = mc.mutedText,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
fun TransactionDetailAuditSheet(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    onReclassify: (TransactionKind) -> Unit,
    onConfirmAutoClassification: (FinancialAnalyticsEngine.TransactionClassificationInfo) -> Unit,
    onChangeClassification: () -> Unit,
    onLinkLoan: () -> Unit,
    onLinkCard: () -> Unit,
    onEnterEmiInterest: (Double) -> Unit = {},
    onEstimateEmiInterest: (LoanEntity?) -> Unit = {},
    onClearEmiSplit: () -> Unit = {},
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val classInfo = FinancialAnalyticsEngine.inspectClassification(tx, uiState.loans, uiState.cards)
    val kind = classInfo.kind
    val tsFmt = remember { SimpleDateFormat("dd-MM-yyyy, h:mm a", Locale.US) }
    val hasStoredSplit = remember(tx) { FinancialAnalyticsEngine.hasStoredEmiSplit(tx) }
    val interestSrc = remember(tx.tags) { FinancialAnalyticsEngine.extractInterestSource(tx.tags) }
    val matchedLoan = remember(tx, uiState.loans) {
        val tagId = FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags)
        uiState.loans.firstOrNull { tagId != null && it.id == tagId }
            ?: FinancialAnalyticsEngine.findBestMatchingLoan(tx, uiState.loans)
            ?: uiState.loans.singleOrNull()
    }
    var showEnterInterestDialog by remember(tx.id) { mutableStateOf(false) }
    var showSelectLoanEstimateDialog by remember(tx.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tx.note.ifBlank { tx.category },
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = OutfitDisplay,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = "${tx.category} · ${MoneyUtils.formatDisplayDate(tx.date)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
            Text(
                text = (if (tx.isIncome) "+" else "−") + MoneyUtils.displayMoney(tx.amount, uiState.currency, uiState.hideBalances),
                style = MoneyTextStyles.kpiAmount,
                color = if (tx.isIncome) mc.income else MaterialTheme.colorScheme.onSurface
            )
        }

        // Metadata card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = mc.surfacePill,
            border = BorderStroke(1.dp, mc.dividerLine)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isAuto = classInfo.isAutoSuggested
                DetailRow(
                    "Classification",
                    if (isAuto) "Auto-classified: ${kind.label}" else kind.label
                )
                DetailRow("Account / Card", uiState.paymentModeName(tx.paymentMode).ifBlank { "Unspecified" })
                if (tx.tags.isNotBlank()) DetailRow("Tags", tx.tags)
                if (hasStoredSplit) {
                    val srcLabel = when (interestSrc) {
                        "statement" -> " · From statement"
                        "estimated" -> " · Estimated"
                        "formula" -> " · Formula"
                        else -> ""
                    }
                    DetailRow(
                        "EMI Split",
                        "Principal ${MoneyUtils.formatMoney(tx.principalPart, uiState.currency)} · Interest ${MoneyUtils.formatMoney(tx.interestPart, uiState.currency)}$srcLabel"
                    )
                } else if (kind == TransactionKind.LOAN_EMI_REPAYMENT) {
                    DetailRow("EMI Interest", "Missing (not split yet)")
                }
                if (tx.chargesPart > 0.0) {
                    DetailRow("Loan Charges", MoneyUtils.formatMoney(tx.chargesPart, uiState.currency))
                }
                if (tx.receiptUri.isNotBlank()) {
                    val receiptLabel = tx.receiptUri.substringAfterLast('/').ifBlank { "Attached" }
                    DetailRow("Receipt", receiptLabel)
                }
                val createdLabel = if (tx.createdAt > 0L) tsFmt.format(Date(tx.createdAt)) else tsFmt.format(Date(tx.id))
                DetailRow("Created", createdLabel)
                if (tx.updatedAt > 0L && tx.updatedAt != tx.createdAt) {
                    DetailRow("Last Edited", tsFmt.format(Date(tx.updatedAt)))
                }
            }
        }

        // How this is counted card (Phase 9 Step 0 gap closure)
        val counting = remember(tx, uiState.loans, uiState.cards) {
            FinancialAnalyticsEngine.explainTransactionCounting(tx, uiState.loans, uiState.cards)
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tx_detail_how_counted_card"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, mc.dividerLine)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Calculate,
                        contentDescription = stringResource(R.string.tx_detail_how_counted),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.tx_detail_how_counted),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                val lblIncome = stringResource(R.string.tx_bucket_monthly_income)
                val lblSpent = stringResource(R.string.tx_bucket_spent)
                val lblDebtRepaid = stringResource(R.string.tx_bucket_debt_repaid)
                val lblLoanInterest = stringResource(R.string.tx_bucket_loan_interest)
                val lblSaved = stringResource(R.string.tx_bucket_saved_invested)
                val lblInsurance = stringResource(R.string.tx_bucket_insurance)
                val lblCashOut = stringResource(R.string.tx_bucket_cash_out)
                val lblNetWorth = stringResource(R.string.label_net_worth)
                val impactPairs = remember(counting, uiState.currency, uiState.hideBalances, lblIncome, lblSpent, lblDebtRepaid, lblLoanInterest, lblSaved, lblInsurance, lblCashOut, lblNetWorth) {
                    listOfNotNull(
                        if (abs(counting.affectsIncome) > 0.005) lblIncome to counting.affectsIncome else null,
                        if (abs(counting.affectsSpending) > 0.005) lblSpent to counting.affectsSpending else null,
                        if (abs(counting.affectsDebtRepaid) > 0.005) lblDebtRepaid to counting.affectsDebtRepaid else null,
                        if (abs(counting.affectsInterest) > 0.005) lblLoanInterest to counting.affectsInterest else null,
                        if (abs(counting.affectsSavingsInvestments) > 0.005) lblSaved to counting.affectsSavingsInvestments else null,
                        if (abs(counting.affectsInsurance) > 0.005) lblInsurance to counting.affectsInsurance else null,
                        if (abs(counting.affectsCashOutflow) > 0.005) lblCashOut to counting.affectsCashOutflow else null,
                        if (abs(counting.affectsNetWorth) > 0.005) lblNetWorth to counting.affectsNetWorth else null
                    )
                }
                impactPairs.forEach { (bucket, delta) ->
                    val sign = if (delta >= 0.0) "+" else "−"
                    DetailRow(
                        bucket,
                        "$sign${MoneyUtils.displayMoney(abs(delta), uiState.currency, uiState.hideBalances)}"
                    )
                }
                if (impactPairs.isEmpty()) {
                    DetailRow("Report Totals", "${uiState.currency}0 (Transfer / Neutral)")
                }
                HorizontalDivider(thickness = 0.75.dp, color = mc.dividerLine.copy(alpha = 0.6f))
                counting.explanationLines.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }
        }

        // Step 1: EMI Interest Trust Controls
        if (!tx.isIncome && kind == TransactionKind.LOAN_EMI_REPAYMENT) {
            if (!hasStoredSplit) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audit_tx_emi_trust_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = mc.warning.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "Interest missing",
                                tint = mc.warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.tx_emi_split_missing),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = mc.warning
                            )
                        }
                        Text(
                            text = stringResource(R.string.tx_emi_split_missing_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                        Button(
                            onClick = { showEnterInterestDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("audit_tx_enter_interest_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = "Enter interest",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enter interest")
                        }
                        if (uiState.loans.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    if (matchedLoan != null) {
                                        onEstimateEmiInterest(matchedLoan)
                                    } else {
                                        showSelectLoanEstimateDialog = true
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("audit_tx_estimate_interest_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Calculate,
                                    contentDescription = "Estimate from loan rate and balance",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Estimate from loan rate and balance at that date")
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { showEnterInterestDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("audit_tx_edit_interest_btn")
                    ) {
                        Text("Update interest")
                    }
                    TextButton(
                        onClick = onClearEmiSplit,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("audit_tx_clear_split_btn")
                    ) {
                        Text("Revert split", color = mc.mutedText)
                    }
                }
            }
        }

        // Safe Reclassification & One-Tap Confirm / Link (for non-income outflows)
        if (!tx.isIncome) {
            if (classInfo.isAutoSuggested || (classInfo.needsLoanLink && uiState.loans.isNotEmpty()) || (classInfo.needsCardLink && uiState.cards.isNotEmpty())) {
                AutoClassificationActionRow(
                    tx = tx,
                    uiState = uiState,
                    onConfirm = onConfirmAutoClassification,
                    onChangeClick = onChangeClassification,
                    onLinkLoanClick = onLinkLoan,
                    onLinkCardClick = onLinkCard,
                    testTagPrefix = "audit_tx"
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Reclassify financial type (keeps balance unchanged)",
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.mutedText
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        TransactionKind.CONSUMPTION_EXPENSE,
                        TransactionKind.LOAN_EMI_REPAYMENT,
                        TransactionKind.INVESTMENT_CONTRIBUTION,
                        TransactionKind.INSURANCE_PREMIUM,
                        TransactionKind.CREDIT_CARD_PAYMENT,
                        TransactionKind.REFUND,
                        TransactionKind.REIMBURSEMENT
                    ).forEach { opt ->
                        FilterPillChip(
                            label = opt.label,
                            selected = kind == opt,
                            onClick = { onReclassify(opt) }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onEdit,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit transaction", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Edit")
            }
            OutlinedButton(
                onClick = onDuplicate,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate transaction", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Duplicate")
            }
            OutlinedButton(
                onClick = onDelete,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = mc.danger),
                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.5f)),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
            }
        }

        TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text("Close", color = mc.mutedText)
        }
    }

    if (showEnterInterestDialog) {
        val netEmi = kotlin.math.max(0.0, MoneyUtils.subMoney(tx.amount, tx.chargesPart))
        var interestText by remember(tx.id) {
            mutableStateOf(if (tx.interestPart > 0.0) tx.interestPart.toString() else "")
        }
        var inputErr by remember { mutableStateOf("") }
        val parsedVal = MoneyUtils.parseDecimalInput(interestText)
        AlertDialog(
            onDismissRequest = { showEnterInterestDialog = false },
            containerColor = mc.cardBackground,
            title = { Text("Enter Interest from Statement", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "EMI total: ${MoneyUtils.formatMoney(netEmi, uiState.currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    MoneyTextField(
                        value = interestText,
                        onValueChange = {
                            interestText = it
                            inputErr = ""
                        },
                        label = "Interest portion",
                        placeholder = "e.g. 12450",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.testTag("audit_tx_interest_input")
                    )
                    if (parsedVal != null && parsedVal >= 0.0 && parsedVal <= netEmi) {
                        val estPrincipal = MoneyUtils.subMoney(netEmi, MoneyUtils.round2(parsedVal))
                        Text(
                            text = "Principal will be saved as ${MoneyUtils.formatMoney(estPrincipal, uiState.currency)} (From statement)",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = mc.income
                        )
                    }
                    if (inputErr.isNotBlank()) {
                        Text(text = inputErr, style = MaterialTheme.typography.bodySmall, color = mc.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val v = MoneyUtils.parseDecimalInput(interestText)
                        if (v == null || v < 0.0 || v > netEmi) {
                            inputErr = "Enter an interest amount between 0 and ${MoneyUtils.formatMoney(netEmi, uiState.currency)}."
                        } else {
                            showEnterInterestDialog = false
                            onEnterEmiInterest(MoneyUtils.round2(v))
                        }
                    },
                    modifier = Modifier.testTag("audit_tx_save_interest_btn")
                ) {
                    Text("Save split")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnterInterestDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSelectLoanEstimateDialog) {
        AlertDialog(
            onDismissRequest = { showSelectLoanEstimateDialog = false },
            containerColor = mc.cardBackground,
            title = { Text("Select Loan to Estimate Split", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.loans.forEach { loan ->
                        val preview = remember(loan.id, tx.id) {
                            FinancialAnalyticsEngine.estimateLoanEmiSplitAtDate(tx, loan, uiState.transactions)
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showSelectLoanEstimateDialog = false
                                    onEstimateEmiInterest(loan)
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = mc.surfacePill,
                            border = BorderStroke(1.dp, mc.dividerLine)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(loan.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${loan.interestRate}% p.a. · Est. P ${MoneyUtils.formatMoney(preview.principal, uiState.currency)} / I ${MoneyUtils.formatMoney(preview.interest, uiState.currency)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = mc.mutedText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSelectLoanEstimateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = mc.mutedText,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
