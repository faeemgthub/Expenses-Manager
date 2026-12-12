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
import com.example.ui.components.EmptyStateBox
import com.example.ui.components.MoneyCard
import com.example.ui.components.PillChip
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.parseHexColor
import kotlin.math.abs

private enum class LedgerTab(val label: String) {
    ALL("All"),
    EXPENSES("Expense"),
    INCOME("Income"),
    TRANSFERS("Transfers")
}

private enum class LedgerScope(val label: String) {
    MONTH("This Month"),
    ALL_TIME("All Time")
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

    // Predictive Back / BackHandler exits multi-select mode cleanly first
    BackHandler(enabled = isMultiSelect) {
        selectedIds = emptySet()
    }

    val monthKey = MoneyUtils.yearMonthKey(uiState.viewYear, uiState.viewMonth)
    val monthLabel = MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)

    val scopedTransactions = remember(uiState.transactions, scope, monthKey) {
        val base = if (scope == LedgerScope.MONTH) {
            uiState.transactions.filter { it.date.startsWith(monthKey) }
        } else {
            uiState.transactions
        }
        base.sortedWith(compareByDescending<TransactionEntity> { it.date }.thenByDescending { it.id })
    }

    val filteredTransactions = remember(scopedTransactions, activeTab, query, selectedCategory, selectedAccountKey, uiState.accounts, uiState.cards) {
        if (activeTab == LedgerTab.TRANSFERS) emptyList()
        else scopedTransactions.filter { tx ->
            val tabOk = when (activeTab) {
                LedgerTab.ALL -> true
                LedgerTab.EXPENSES -> !tx.isIncome
                LedgerTab.INCOME -> tx.isIncome
                LedgerTab.TRANSFERS -> false
            }
            val catOk = selectedCategory == null || tx.category == selectedCategory
            val accOk = selectedAccountKey == null || tx.paymentMode == selectedAccountKey
            val qOk = uiState.matchesSearch(tx, query)
            tabOk && catOk && accOk && qOk
        }
    }

    val filteredTransfers = remember(uiState.transfers, scope, monthKey, query, selectedAccountKey, uiState.accounts, uiState.cards) {
        val q = query.trim().lowercase()
        uiState.transfers.filter { tr ->
            val scopeOk = scope == LedgerScope.ALL_TIME || tr.date.startsWith(monthKey)
            val accOk = selectedAccountKey == null || tr.fromAccount == selectedAccountKey || tr.toAccount == selectedAccountKey
            val qOk = if (q.isEmpty()) true else {
                val fromName = uiState.paymentModeName(tr.fromAccount).lowercase()
                val toName = uiState.paymentModeName(tr.toAccount).lowercase()
                fromName.contains(q) || toName.contains(q) || "transfer".contains(q)
            }
            scopeOk && accOk && qOk
        }.sortedWith(compareByDescending<TransferEntity> { it.date }.thenByDescending { it.id })
    }

    val groupedTransactions = remember(filteredTransactions) {
        filteredTransactions.groupBy { it.date }.entries.sortedByDescending { it.key }
    }
    val groupedTransfers = remember(filteredTransfers) {
        filteredTransfers.groupBy { it.date }.entries.sortedByDescending { it.key }
    }

    val summaryIncome = remember(filteredTransactions) { filteredTransactions.filter { it.isIncome }.sumOf { it.amount } }
    val summaryExpense = remember(filteredTransactions) { filteredTransactions.filter { !it.isIncome }.sumOf { it.amount } }
    val summaryTransfer = remember(filteredTransfers) { filteredTransfers.sumOf { it.amount } }

    val selectedTxObjects = remember(selectedIds, filteredTransactions) {
        filteredTransactions.filter { it.id in selectedIds }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Multi-Select Contextual Action Bar
        AnimatedVisibility(visible = isMultiSelect) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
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
                                fontWeight = FontWeight.ExtraBold
                            )
                            val sum = selectedTxObjects.sumOf { if (it.isIncome) it.amount else -it.amount }
                            Text(
                                text = "Net ${MoneyUtils.displayMoney(sum, uiState.currency, uiState.hideBalances)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Scope + Month Selector Row
            item(key = "ledger_scope_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(mc.surfacePill)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        LedgerScope.entries.forEach { s ->
                            val isSel = scope == s
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { scope = s }
                                    .testTag("ledger_scope_${s.name.lowercase()}"),
                                shape = CircleShape,
                                color = if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent
                            ) {
                                Text(
                                    text = if (s == LedgerScope.MONTH) monthLabel else s.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    if (scope == LedgerScope.MONTH) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = onPrevMonth,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(mc.surfacePill)
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = onNextMonth,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(mc.surfacePill)
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Search Input
            item(key = "ledger_search") {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            "Search merchant, category, account, or #tag",
                            color = mc.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search", tint = mc.mutedText) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = mc.cardBackground,
                        unfocusedContainerColor = mc.cardBackground,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ledger_search_input")
                )
            }

            // Segmented Tabs: All | Expense | Income | Transfers
            item(key = "ledger_tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(mc.surfacePill)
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
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Account & Category Filter Chips
            item(key = "ledger_filter_chips") {
                val accOptions = uiState.accountOptions()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (selectedCategory != null || selectedAccountKey != null) {
                        PillChip(
                            label = "✕ Reset",
                            selected = true,
                            onClick = {
                                selectedCategory = null
                                selectedAccountKey = null
                            }
                        )
                    }
                    accOptions.forEach { acc ->
                        PillChip(
                            label = acc.label,
                            selected = selectedAccountKey == acc.key,
                            onClick = {
                                selectedAccountKey = if (selectedAccountKey == acc.key) null else acc.key
                            }
                        )
                    }
                    if (activeTab == LedgerTab.ALL || activeTab == LedgerTab.EXPENSES) {
                        uiState.categories.forEach { cat ->
                            PillChip(
                                label = "${cat.emoji} ${cat.name}",
                                selected = selectedCategory == cat.name,
                                onClick = {
                                    selectedCategory = if (selectedCategory == cat.name) null else cat.name
                                }
                            )
                        }
                    }
                }
            }

            // Summary KPI Strip (Transfers explicitly separated so never double-counted)
            item(key = "ledger_summary") {
                MoneyCard(contentPadding = 14.dp) {
                    if (activeTab == LedgerTab.TRANSFERS) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Internal transfers", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                                Text(
                                    text = MoneyUtils.displayMoney(summaryTransfer, uiState.currency, uiState.hideBalances),
                                    style = MoneyTextStyles.metricTileAmount,
                                    color = mc.transfer
                                )
                            }
                            Surface(shape = CircleShape, color = mc.transfer.copy(alpha = 0.14f)) {
                                Text(
                                    text = "${filteredTransfers.size} moves · Excluded from P&L",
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("In", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                Text(
                                    text = MoneyUtils.displayMoney(summaryIncome, uiState.currency, uiState.hideBalances, compact = true),
                                    style = MoneyTextStyles.rowAmount,
                                    color = mc.income
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Out", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                Text(
                                    text = MoneyUtils.displayMoney(summaryExpense, uiState.currency, uiState.hideBalances, compact = true),
                                    style = MoneyTextStyles.rowAmount,
                                    color = mc.danger
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text("${filteredTransactions.size} items", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                val net = MoneyUtils.subMoney(summaryIncome, summaryExpense)
                                Text(
                                    text = (if (net >= 0) "+" else "−") + MoneyUtils.displayMoney(abs(net), uiState.currency, uiState.hideBalances, compact = true),
                                    style = MoneyTextStyles.rowAmount,
                                    color = if (net >= 0) mc.income else mc.danger
                                )
                            }
                        }
                    }
                }
            }

            // Gesture Tip Strip (only when entries exist and not in multi-select)
            if (activeTab != LedgerTab.TRANSFERS && filteredTransactions.isNotEmpty() && !isMultiSelect) {
                item(key = "swipe_hint") {
                    Text(
                        text = "Tip: Swipe right to edit · Swipe left to delete · Long-press to multi-select",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Content List: Transfers vs Transactions
            if (activeTab == LedgerTab.TRANSFERS) {
                if (groupedTransfers.isEmpty()) {
                    item(key = "empty_transfers") {
                        EmptyStateBox(
                            icon = Icons.Rounded.SwapHoriz,
                            title = "No transfers found.",
                            subtitle = "Transfers move money between accounts without affecting your income or expense totals."
                        )
                    }
                } else {
                    items(groupedTransfers, key = { "tr_day_${it.key}" }) { (dateStr, dayTransfers) ->
                        MoneyCard(contentPadding = 0.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = MoneyUtils.friendlyDateHeader(dateStr),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = mc.mutedText
                                )
                                Text(
                                    text = MoneyUtils.displayMoney(dayTransfers.sumOf { it.amount }, uiState.currency, uiState.hideBalances),
                                    style = MoneyTextStyles.rowAmount,
                                    color = mc.transfer
                                )
                            }
                            dayTransfers.forEachIndexed { idx, tr ->
                                if (idx > 0) HorizontalDivider(color = mc.dividerLine, modifier = Modifier.padding(horizontal = 16.dp))
                                TransferLedgerRow(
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
            } else {
                if (groupedTransactions.isEmpty()) {
                    item(key = "empty_txs") {
                        EmptyStateBox(
                            icon = Icons.Rounded.ReceiptLong,
                            title = "No transactions match.",
                            subtitle = "Try switching to All Time, clearing filters, or tap + to add an entry."
                        )
                    }
                } else {
                    items(groupedTransactions, key = { "tx_day_${it.key}" }) { (dateStr, dayItems) ->
                        val dayNet = dayItems.sumOf { if (it.isIncome) it.amount else -it.amount }
                        val dayNetStr = if (uiState.hideBalances) "${uiState.currency}••••"
                        else (if (dayNet >= 0) "+" else "−") + MoneyUtils.formatMoney(abs(dayNet), uiState.currency)

                        MoneyCard(
                            contentPadding = 0.dp,
                            modifier = Modifier.animateItem()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = MoneyUtils.friendlyDateHeader(dateStr),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = mc.mutedText
                                )
                                Text(
                                    text = dayNetStr,
                                    style = MoneyTextStyles.rowAmount,
                                    color = mc.mutedText
                                )
                            }

                            dayItems.forEachIndexed { idx, tx ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = mc.dividerLine,
                                        thickness = 0.8.dp,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                                val isSelected = tx.id in selectedIds
                                SwipeableTransactionRow(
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
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun SwipeableTransactionRow(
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
                    false // Keep item in place after opening edit sheet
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
        val isCardTx = tx.paymentMode.startsWith("c:")
        val subtitle = buildString {
            append(tx.category)
            val pm = uiState.paymentModeName(tx.paymentMode)
            if (pm.isNotBlank()) append(if (isCardTx) " · 💳 $pm" else " · $pm")
            if (tx.tags.isNotBlank()) {
                val tagText = tx.tags.split(Regex("""\s*,\s*"""))
                    .filter { it.isNotBlank() && !it.startsWith("card:") }
                    .joinToString(" ") { "#$it" }
                if (tagText.isNotEmpty()) append(" · $tagText")
            }
        }

        val rowBg = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.cardBackground
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 14.dp, vertical = 11.dp)
                .testTag("ledger_tx_${tx.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (isMultiSelect) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(catColor.copy(alpha = if (mc.isDark) 0.28f else 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = cat.emoji, fontSize = 20.sp)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.note.ifBlank { tx.category },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val pillBg = if (tx.isIncome) mc.income.copy(alpha = 0.14f) else mc.danger.copy(alpha = 0.12f)
            val pillFg = if (tx.isIncome) mc.income else mc.danger
            val amountText = if (uiState.hideBalances) "${uiState.currency}••••"
            else (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(tx.amount, uiState.currency)

            Surface(shape = CircleShape, color = pillBg) {
                Text(
                    text = amountText,
                    style = MoneyTextStyles.rowAmount,
                    color = pillFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            if (!isMultiSelect) {
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("duplicate_tx_${tx.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Duplicate transaction",
                        tint = mc.mutedText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferLedgerRow(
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
            .padding(horizontal = 14.dp, vertical = 11.dp)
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
                text = "Internal transfer · No P&L impact",
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText
            )
        }
        Surface(shape = CircleShape, color = mc.transfer.copy(alpha = 0.14f)) {
            Text(
                text = MoneyUtils.displayMoney(tr.amount, uiState.currency, uiState.hideBalances),
                style = MoneyTextStyles.rowAmount,
                color = mc.transfer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete transfer",
                tint = mc.mutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
