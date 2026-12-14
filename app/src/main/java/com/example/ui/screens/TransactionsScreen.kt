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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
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
    todayFilterTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val haptics = LocalHapticFeedback.current

    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(LedgerTab.ALL) }
    var scope by remember { mutableStateOf(LedgerScope.MONTH) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedAccountKey by remember { mutableStateOf<String?>(null) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val isMultiSelect = selectedIds.isNotEmpty()

    LaunchedEffect(todayFilterTrigger) {
        if (todayFilterTrigger > 0) {
            scope = LedgerScope.TODAY
            activeTab = LedgerTab.ALL
            query = ""
            selectedCategory = null
            selectedAccountKey = null
        }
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
        uiState.accounts,
        uiState.cards
    ) {
        if (activeTab == LedgerTab.TRANSFERS) emptyList()
        else scopedTransactions.filter { tx ->
            val tabOk = when (activeTab) {
                LedgerTab.ALL -> true
                LedgerTab.EXPENSES -> MoneyUtils.isOperatingExpense(tx)
                LedgerTab.INCOME -> tx.isIncome
                LedgerTab.TRANSFERS -> false
            }
            val catOk = selectedCategory == null || tx.category == selectedCategory
            val accOk = selectedAccountKey == null || tx.paymentMode == selectedAccountKey
            val qOk = uiState.matchesSearch(tx, query)
            tabOk && catOk && accOk && qOk
        }
    }

    val filteredTransfers = remember(
        uiState.transfers,
        scope,
        monthKey,
        query,
        selectedAccountKey,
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
                val accOk = selectedAccountKey == null ||
                    tr.fromAccount == selectedAccountKey ||
                    tr.toAccount == selectedAccountKey
                val qOk = if (q.isEmpty()) true else {
                    val fromName = uiState.paymentModeName(tr.fromAccount).lowercase()
                    val toName = uiState.paymentModeName(tr.toAccount).lowercase()
                    fromName.contains(q) || toName.contains(q) || "transfer".contains(q)
                }
                scopeOk && accOk && qOk
            }
    }

    val groupedTransactions = remember(filteredTransactions) {
        groupTransactionsByDate(filteredTransactions)
    }
    val groupedTransfers = remember(filteredTransfers) {
        groupTransfersByDate(filteredTransfers)
    }

    val summaryIncome = remember(filteredTransactions) {
        filteredTransactions.filter { it.isIncome }.sumOf { it.amount }
    }
    val summaryExpense = remember(filteredTransactions) {
        filteredTransactions.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
    }
    val summaryNet = MoneyUtils.subMoney(summaryIncome, summaryExpense)
    val summaryTransfer = remember(filteredTransfers) {
        filteredTransfers.sumOf { it.amount }
    }

    val selectedTxObjects = remember(selectedIds, filteredTransactions) {
        filteredTransactions.filter { it.id in selectedIds }
    }

    Column(modifier = modifier.fillMaxSize()) {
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
                            modifier = Modifier.size(36.dp)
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

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("activity_list"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 120.dp),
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
                        text = "Activity",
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
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = onPrevMonth,
                                        modifier = Modifier.size(30.dp)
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
                                        modifier = Modifier.size(30.dp)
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
            // B. FULL-WIDTH SEARCH BAR
            // ============================================================
            item(key = "activity_search") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = mc.cardBackground,
                    border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.8f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                text = "Search merchant, category, account, notes",
                                style = MaterialTheme.typography.bodyMedium,
                                color = mc.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Search",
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
                                    .height(38.dp)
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
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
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
            // D. COMPACT FILTER CHIPS
            // ============================================================
            item(key = "activity_filter_chips") {
                val accOptions = uiState.accountOptions()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (selectedCategory != null || selectedAccountKey != null) {
                        FilterPillChip(
                            label = "Clear filters",
                            selected = true,
                            onClick = {
                                selectedCategory = null
                                selectedAccountKey = null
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
                    items(groupedTransfers, key = { "tr_day_${it.first}" }) { (dateStr, dayTransfers) ->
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
                                    text = MoneyUtils.friendlyDateHeader(dateStr).uppercase(),
                                    style = MoneyTextStyles.sectionOverline.copy(letterSpacing = 1.0.sp),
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
                                        onDelete = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDeleteTransfer(tr)
                                        }
                                    )
                                }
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
                    items(groupedTransactions, key = { "tx_day_${it.first}" }) { (dateStr, dayItems) ->
                        val dayNet = dayItems.sumOf { if (it.isIncome) it.amount else -it.amount }
                        val dayNetStr = if (uiState.hideBalances) {
                            "${uiState.currency}••••"
                        } else {
                            (if (dayNet >= 0.0) "+" else "−") + MoneyUtils.formatMoney(abs(dayNet), uiState.currency)
                        }

                        Column(
                            modifier = Modifier.animateItem(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Crisp Date & Daily Total Header directly on dark background
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = MoneyUtils.friendlyDateHeader(dateStr).uppercase(),
                                    style = MoneyTextStyles.sectionOverline.copy(letterSpacing = 1.0.sp),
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
                                dayItems.forEachIndexed { idx, tx ->
                                    if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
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
                                                onEditTransaction(tx)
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
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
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
            .heightIn(min = 34.dp)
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
    onDelete: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    onEdit()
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
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = Color.White)
                        Text("Edit", color = Color.White, fontWeight = FontWeight.Bold)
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
        val subtitle = buildString {
            append(tx.category)
            val pm = uiState.paymentModeName(tx.paymentMode)
            if (pm.isNotBlank()) append(" · $pm")
            if (tx.tags.isNotBlank()) {
                val tagText = tx.tags.split(Regex("""\s*,\s*"""))
                    .filter { it.isNotBlank() && !it.startsWith("card:") }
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

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.note.ifBlank { tx.category },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = amountText,
                style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                color = amountColor,
                maxLines = 1
            )

            if (!isMultiSelect) {
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier
                        .size(30.dp)
                        .testTag("duplicate_tx_${tx.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Duplicate transaction",
                        tint = mc.mutedText.copy(alpha = 0.7f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferTimelineRow(
    tr: TransferEntity,
    uiState: ExpenseUiState,
    onDelete: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val fromName = uiState.paymentModeName(tr.fromAccount).ifBlank { tr.fromAccount }
    val toName = uiState.paymentModeName(tr.toAccount).ifBlank { tr.toAccount }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("ledger_transfer_${tr.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                contentDescription = null,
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
                text = "Internal transfer",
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
            onClick = onDelete,
            modifier = Modifier.size(32.dp)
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
