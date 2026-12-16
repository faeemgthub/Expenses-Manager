package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.EmptyStateBox
import com.example.ui.theme.IncomeGreenDeep
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutRedBadge
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay

enum class CashflowSheetKind { INCOMING, OUTGOING }

private enum class CashflowScope { THIS_MONTH, ALL_TIME }

@Composable
fun CashflowTransactionsSheetContent(
    kind: CashflowSheetKind,
    uiState: ExpenseUiState,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onQuickAdd: (AddSheetMode) -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val isIncoming = kind == CashflowSheetKind.INCOMING
    val accentColor = if (isIncoming) mc.income else mc.danger
    val badgeBg = if (isIncoming) IncomeGreenDeep else OutRedBadge
    val badgeTint = if (isIncoming) Color(0xFF86EFAC) else Color(0xFFFCA5A5)

    val monthList = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth, isIncoming) {
        uiState.transactionsForMonth()
            .filter { it.isIncome == isIncoming }
            .sortedWith(compareByDescending<TransactionEntity> { it.date }.thenByDescending { it.id })
    }
    val allTimeList = remember(uiState.transactions, isIncoming) {
        uiState.transactions
            .filter { it.isIncome == isIncoming }
            .sortedWith(compareByDescending<TransactionEntity> { it.date }.thenByDescending { it.id })
    }

    // Default to This Month if it has entries; otherwise fall back to All Time so user sees data immediately
    var scope by remember(kind, monthList.size, allTimeList.size) {
        mutableStateOf(
            if (monthList.isEmpty() && allTimeList.isNotEmpty()) CashflowScope.ALL_TIME
            else CashflowScope.THIS_MONTH
        )
    }
    var searchQuery by remember(kind) { mutableStateOf("") }
    var selectedCategory by remember(kind) { mutableStateOf<String?>(null) }
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000)
            armedDeleteId = null
        }
    }

    val scopedItems = if (scope == CashflowScope.THIS_MONTH) monthList else allTimeList

    val categorySummary = remember(scopedItems) {
        scopedItems.groupBy { it.category }
            .map { (cat, list) -> Triple(cat, list.size, list.sumOf { it.amount }) }
            .sortedByDescending { it.third }
    }

    val filteredItems = remember(scopedItems, searchQuery, selectedCategory, uiState.accounts, uiState.cards) {
        val q = searchQuery.trim().lowercase()
        scopedItems.filter { tx ->
            val catOk = selectedCategory == null || tx.category == selectedCategory
            val queryOk = if (q.isEmpty()) true else {
                tx.note.lowercase().contains(q) ||
                    tx.category.lowercase().contains(q) ||
                    tx.tags.lowercase().contains(q) ||
                    uiState.paymentModeName(tx.paymentMode).lowercase().contains(q)
            }
            catOk && queryOk
        }
    }

    val groupedByDate = remember(filteredItems) {
        filteredItems.groupBy { it.date }.entries.sortedByDescending { it.key }
    }

    val totalAmount = remember(filteredItems) { filteredItems.sumOf { it.amount } }
    val avgAmount = if (filteredItems.isNotEmpty()) totalAmount / filteredItems.size else 0.0
    val highestTx = remember(filteredItems) { filteredItems.maxByOrNull { it.amount } }
    val monthLabel = MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Expressive Tinted Summary Header Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = if (isIncoming) {
                                listOf(
                                    mc.income.copy(alpha = if (mc.isDark) 0.24f else 0.14f),
                                    mc.cardBackground
                                )
                            } else {
                                listOf(
                                    mc.danger.copy(alpha = if (mc.isDark) 0.24f else 0.13f),
                                    mc.cardBackground
                                )
                            }
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isIncoming) Icons.Rounded.SouthWest else Icons.Rounded.NorthEast,
                                contentDescription = null,
                                tint = badgeTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isIncoming) "Incoming Transactions" else "Outgoing Transactions",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = OutfitDisplay,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (scope == CashflowScope.THIS_MONTH) {
                                    MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth)
                                } else {
                                    "All recorded history"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = mc.mutedText
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("cashflow_sheet_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = mc.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Total Figure + Quick Metrics Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (uiState.hideBalances) {
                            "${uiState.currency}••••••"
                        } else {
                            (if (isIncoming) "+" else "−") + MoneyUtils.formatMoney(totalAmount, uiState.currency)
                        },
                        style = MoneyTextStyles.kpiAmount.copy(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Black
                        ),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${filteredItems.size} ${if (filteredItems.size == 1) "entry" else "entries"}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (filteredItems.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SummaryStatPill(
                            label = "Avg",
                            value = MoneyUtils.displayMoney(avgAmount, uiState.currency, uiState.hideBalances, compact = true)
                        )
                        if (highestTx != null) {
                            SummaryStatPill(
                                label = "Largest",
                                value = "${MoneyUtils.displayMoney(highestTx.amount, uiState.currency, uiState.hideBalances, compact = true)} · ${highestTx.category}"
                            )
                        }
                    }
                }
            }
        }

        // Scope Toggle: This Month vs All Time
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(mc.surfacePill)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ScopeSegmentPill(
                label = "$monthLabel (${monthList.size})",
                selected = scope == CashflowScope.THIS_MONTH,
                accentColor = accentColor,
                onClick = {
                    scope = CashflowScope.THIS_MONTH
                    selectedCategory = null
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("cashflow_sheet_scope_month")
            )
            ScopeSegmentPill(
                label = "All Time (${allTimeList.size})",
                selected = scope == CashflowScope.ALL_TIME,
                accentColor = accentColor,
                onClick = {
                    scope = CashflowScope.ALL_TIME
                    selectedCategory = null
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("cashflow_sheet_scope_all")
            )
        }

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = if (isIncoming) "Search income source, note, account..." else "Search merchant, category, mode...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = mc.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = mc.dividerLine,
                focusedBorderColor = accentColor
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cashflow_sheet_search")
        )

        // Category filter chips
        if (categorySummary.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = {
                        Text(
                            text = "All (${scopedItems.size})",
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    shape = CircleShape
                )
                categorySummary.forEach { (catName, count, sum) ->
                    val catInfo = uiState.categoryInfo(catName)
                    val isSelected = selectedCategory == catName
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedCategory = if (isSelected) null else catName },
                        label = {
                            Text(
                                text = "${catInfo.emoji} $catName · ${MoneyUtils.displayMoney(sum, uiState.currency, uiState.hideBalances, compact = true)}",
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        shape = CircleShape
                    )
                }
            }
        }

        // Scrollable Transactions List
        if (groupedByDate.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateBox(
                    icon = if (isIncoming) Icons.Rounded.SouthWest else Icons.Rounded.NorthEast,
                    title = if (scopedItems.isEmpty()) {
                        if (isIncoming) "No incoming transactions yet" else "No outgoing transactions yet"
                    } else {
                        "No matching transactions"
                    },
                    subtitle = if (scopedItems.isEmpty()) {
                        if (isIncoming) "Tap Add Income below to record salary, refunds, or payouts."
                        else "Tap Add Expense below to log a purchase or bill."
                    } else {
                        "Try clearing your search or category filter."
                    }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(groupedByDate, key = { it.key }) { (dateStr, dayItems) ->
                    val dayTotal = dayItems.sumOf { it.amount }
                    val dayTotalStr = if (uiState.hideBalances) {
                        "${uiState.currency}••••"
                    } else {
                        (if (isIncoming) "+" else "−") + MoneyUtils.formatMoney(dayTotal, uiState.currency)
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = mc.cardBackground,
                        border = BorderStroke(0.8.dp, mc.dividerLine)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = MoneyUtils.friendlyDateHeader(dateStr),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = mc.mutedText
                                )
                                Text(
                                    text = dayTotalStr,
                                    style = MoneyTextStyles.rowAmount,
                                    color = accentColor
                                )
                            }

                            dayItems.forEachIndexed { idx, tx ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = mc.dividerLine,
                                        thickness = 0.8.dp,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                                SheetTransactionItemRow(
                                    tx = tx,
                                    uiState = uiState,
                                    accentColor = accentColor,
                                    isArmed = armedDeleteId == tx.id,
                                    onClick = {
                                        onClose()
                                        onEditTransaction(tx)
                                    },
                                    onDeleteClick = {
                                        if (armedDeleteId == tx.id) {
                                            armedDeleteId = null
                                            onDeleteTransaction(tx)
                                        } else {
                                            armedDeleteId = tx.id
                                        }
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        // Bottom Primary CTA Bar
        Button(
            onClick = {
                onClose()
                onQuickAdd(if (isIncoming) AddSheetMode.INCOME else AddSheetMode.EXPENSE)
            },
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(bottom = 4.dp)
                .testTag("cashflow_sheet_add_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = if (isIncoming) "Add Income" else "Add Expense",
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isIncoming) "Add Income" else "Add Expense",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun ScopeSegmentPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) accentColor else Color.Transparent
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (selected) Color.White else mc.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryStatPill(
    label: String,
    value: String
) {
    val mc = LocalMoneyColors.current
    Surface(
        shape = CircleShape,
        color = mc.surfacePill.copy(alpha = 0.85f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = mc.mutedText
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SheetTransactionItemRow(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    accentColor: Color,
    isArmed: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("sheet_tx_item_${tx.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(catColor.copy(alpha = if (mc.isDark) 0.28f else 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = cat.emoji, fontSize = 19.sp)
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tx.note.ifBlank { tx.category },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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

        val amountText = if (uiState.hideBalances) {
            "${uiState.currency}••••"
        } else {
            (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(tx.amount, uiState.currency)
        }
        Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.13f)
        ) {
            Text(
                text = amountText,
                style = MoneyTextStyles.rowAmount,
                color = accentColor,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        TextButton(
            onClick = onDeleteClick,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            modifier = Modifier
                .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                .testTag("sheet_delete_tx_${tx.id}")
        ) {
            Text(
                text = if (isArmed) "Sure?" else "✕",
                color = if (isArmed) mc.danger else mc.mutedText,
                fontWeight = if (isArmed) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}
