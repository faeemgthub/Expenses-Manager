package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay

@Composable
fun SpendScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    onSearchChange: (String) -> Unit,
    onEditBudget: () -> Unit,
    onToggleCategoryFilter: (String) -> Unit,
    onClearCategoryFilter: () -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000)
            armedDeleteId = null
        }
    }

    val monthItems = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        uiState.transactionsForMonth()
    }
    val totalSpent = remember(monthItems) { monthItems.filter { !it.isIncome }.sumOf { it.amount } }
    val totalIncome = remember(monthItems) { monthItems.filter { it.isIncome }.sumOf { it.amount } }
    val net = totalIncome - totalSpent

    val byCategory = remember(monthItems) {
        val map = mutableMapOf<String, Double>()
        monthItems.forEach { tx ->
            if (!tx.isIncome) map[tx.category] = (map[tx.category] ?: 0.0) + tx.amount
        }
        map.entries.sortedByDescending { it.value }
    }

    val filteredItems = remember(monthItems, uiState.searchQuery, uiState.filterCategory, uiState.accounts, uiState.cards) {
        monthItems.filter { tx ->
            uiState.matchesSearch(tx) &&
                (uiState.filterCategory.isEmpty() || tx.category == uiState.filterCategory)
        }
    }

    val groupedByDate = remember(filteredItems) {
        filteredItems.groupBy { it.date }.entries.sortedByDescending { it.key }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (alerts.isNotEmpty()) {
            item(key = "alerts") {
                Column {
                    alerts.forEach { AlertBanner(it) }
                }
            }
        }

        // Search Bar
        item(key = "search") {
            TextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        "Search note, category, mode or #tag",
                        color = mc.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = mc.mutedText
                    )
                },
                trailingIcon = if (uiState.searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = mc.surfacePill,
                    unfocusedContainerColor = mc.surfacePill,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_transactions_input")
            )
        }

        // Hero Card
        item(key = "hero") {
            HeroSpendCard(
                uiState = uiState,
                totalSpent = totalSpent,
                totalIncome = totalIncome,
                net = net,
                onEditBudget = onEditBudget
            )
        }

        // Category Breakdown Card
        item(key = "categories") {
            MoneyCard {
                if (byCategory.isEmpty()) {
                    Text(
                        text = "Category breakdown appears here",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.mutedText
                    )
                } else {
                    Text(
                        text = "By category",
                        style = MaterialTheme.typography.labelLarge,
                        color = mc.mutedText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    byCategory.forEach { (catName, spent) ->
                        val cat = uiState.categoryInfo(catName)
                        val limit = cat.budgetLimit
                        val catColor = parseHexColor(cat.colorHex)
                        val ratio = if (limit > 0) (spent / limit).toFloat() else if (totalSpent > 0) (spent / totalSpent).toFloat() else 0f
                        val barColor = when {
                            limit > 0 && spent > limit -> mc.danger
                            limit > 0 && spent >= limit * 0.8 -> mc.warning
                            else -> catColor
                        }
                        val isSelected = uiState.filterCategory == catName
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                    else Color.Transparent
                                )
                                .clickable { onToggleCategoryFilter(catName) }
                                .padding(vertical = 7.dp, horizontal = 4.dp)
                                .testTag("cat_row_$catName")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${cat.emoji} $catName",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = MoneyUtils.formatMoney(spent, uiState.currency) +
                                        if (limit > 0) " / ${MoneyUtils.formatMoney(limit, uiState.currency)}" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            AnimatedProgressBar(
                                fraction = ratio.coerceAtMost(1f),
                                color = barColor,
                                height = 8.dp
                            )
                        }
                    }
                }
            }
        }

        // Active Category Filter Chip
        if (uiState.filterCategory.isNotEmpty()) {
            item(key = "filter_chip") {
                PillChip(
                    label = "× Filter: ${uiState.filterCategory}",
                    selected = true,
                    onClick = onClearCategoryFilter,
                    modifier = Modifier.testTag("clear_category_filter")
                )
            }
        }

        // Transactions Grouped by Date
        if (groupedByDate.isEmpty()) {
            item(key = "empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.ReceiptLong,
                    title = if (monthItems.isEmpty()) "No expenses this month." else "No matching transactions.",
                    subtitle = if (monthItems.isEmpty()) "Tap + Add to record your first entry." else "Try clearing your search or category filter."
                )
            }
        } else {
            items(groupedByDate, key = { it.key }) { (dateStr, dayItems) ->
                val dayNet = dayItems.sumOf { if (it.isIncome) it.amount else -it.amount }
                val dayNetStr = (if (dayNet >= 0) "+" else "−") + MoneyUtils.formatMoney(kotlin.math.abs(dayNet), uiState.currency)

                MoneyCard(contentPadding = 0.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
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
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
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
                        TransactionRow(
                            tx = tx,
                            uiState = uiState,
                            isArmed = armedDeleteId == tx.id,
                            onClick = { onEditTransaction(tx) },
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

@Composable
private fun HeroSpendCard(
    uiState: ExpenseUiState,
    totalSpent: Double,
    totalIncome: Double,
    net: Double,
    onEditBudget: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val (sym, whole, frac) = MoneyUtils.formatBigParts(totalSpent, uiState.currency)
    val budget = uiState.prefs.monthlyBudget
    val (cy, cm) = MoneyUtils.currentYearMonth()
    val isCurrentMonth = uiState.viewYear == cy && uiState.viewMonth == cm

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 8.dp,
        color = mc.heroPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(color = mc.heroPrimary)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(mc.heroSecondary.copy(alpha = 0.85f), Color.Transparent),
                            center = Offset(0f, 0f),
                            radius = size.width * 0.9f
                        ),
                        center = Offset(0f, 0f),
                        radius = size.width * 0.9f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(mc.heroDeep.copy(alpha = 0.9f), Color.Transparent),
                            center = Offset(size.width, size.height),
                            radius = size.width * 0.85f
                        ),
                        center = Offset(size.width, size.height),
                        radius = size.width * 0.85f
                    )
                }
                .padding(18.dp)
        ) {
            Text(
                text = "Spent this month",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.82f)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.8f))) {
                        append(sym)
                    }
                    withStyle(SpanStyle(fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)) {
                        append(whole)
                    }
                    withStyle(SpanStyle(fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.78f))) {
                        append(frac)
                    }
                },
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.testTag("hero_total_spent")
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HeroStatChip("Income", MoneyUtils.formatMoney(totalIncome, uiState.currency))
                HeroStatChip("Expense", MoneyUtils.formatMoney(totalSpent, uiState.currency))
                HeroStatChip("Net", MoneyUtils.formatMoney(net, uiState.currency))
            }

            if (budget > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                SegmentedHeroProgressBar(
                    fraction = (totalSpent / budget).toFloat(),
                    isOverBudget = totalSpent > budget
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val left = budget - totalSpent
                val daysLeft = (MoneyUtils.daysInMonth(uiState.viewYear, uiState.viewMonth) - MoneyUtils.todayDayOfMonth() + 1).coerceAtLeast(1)
                val budgetNote = when {
                    budget <= 0 -> "No budget set"
                    left >= 0 -> {
                        val base = "${MoneyUtils.formatMoney(left, uiState.currency)} left of ${MoneyUtils.formatMoney(budget, uiState.currency)}"
                        if (isCurrentMonth) "$base · safe ${MoneyUtils.formatMoney(left / daysLeft, uiState.currency)}/day" else base
                    }
                    else -> "${MoneyUtils.formatMoney(-left, uiState.currency)} over budget of ${MoneyUtils.formatMoney(budget, uiState.currency)}"
                }
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.18f),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = budgetNote,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = onEditBudget,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("set_budget_button")
                ) {
                    Text(
                        text = if (budget > 0) "Edit budget" else "Set budget",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStatChip(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.72f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun TransactionRow(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    isArmed: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val cat = uiState.categoryInfo(tx.category)
    val catColor = parseHexColor(cat.colorHex)
    val subtitle = buildString {
        append(tx.category)
        val pm = uiState.paymentModeName(tx.paymentMode)
        if (pm.isNotBlank()) append(" · $pm")
        if (tx.tags.isNotBlank()) {
            val tagText = tx.tags.split(Regex("""\s*,\s*""")).filter { it.isNotBlank() }.joinToString(" ") { "#$it" }
            if (tagText.isNotEmpty()) append(" · $tagText")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("tx_item_${tx.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(catColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = cat.emoji, fontSize = 20.sp)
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
        Surface(shape = CircleShape, color = pillBg) {
            Text(
                text = (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(tx.amount, uiState.currency),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = pillFg,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        TextButton(
            onClick = onDeleteClick,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            modifier = Modifier
                .defaultMinSize(minWidth = 40.dp, minHeight = 40.dp)
                .testTag("delete_tx_${tx.id}")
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
