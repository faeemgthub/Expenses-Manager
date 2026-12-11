package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CreditCardEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.TxTypeFilter
import com.example.ui.components.*
import com.example.ui.sheets.AddSheetMode
import com.example.ui.theme.IncomeGreenDeep
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.OutRedBadge
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SpendScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleHideBalances: () -> Unit,
    onSearchChange: (String) -> Unit,
    onEditBudget: () -> Unit,
    onToggleCategoryFilter: (String) -> Unit,
    onClearCategoryFilter: () -> Unit,
    onQuickAdd: (AddSheetMode, String?) -> Unit,
    onOpenCardDetail: (CreditCardEntity) -> Unit,
    onQuickAddCard: () -> Unit,
    onGoToAccounts: () -> Unit,
    onGoToReports: () -> Unit,
    onOpenSpendingFlow: () -> Unit,
    onGoToMore: () -> Unit,
    onOpenUpdateSheet: () -> Unit,
    onDismissUpdateBanner: () -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }
    var txTypeFilter by remember { mutableStateOf(TxTypeFilter.ALL) }
    var showMonthMenu by remember { mutableStateOf(false) }

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000)
            armedDeleteId = null
        }
    }

    val monthItems = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        uiState.transactionsForMonth()
    }
    val prevMonthItems = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        uiState.transactionsForPrevMonth()
    }

    val totalSpent = remember(monthItems) { monthItems.filter { !it.isIncome }.sumOf { it.amount } }
    val totalIncome = remember(monthItems) { monthItems.filter { it.isIncome }.sumOf { it.amount } }
    val netKept = totalIncome - totalSpent

    val prevSpent = remember(prevMonthItems) { prevMonthItems.filter { !it.isIncome }.sumOf { it.amount } }
    val prevIncome = remember(prevMonthItems) { prevMonthItems.filter { it.isIncome }.sumOf { it.amount } }
    val prevKept = prevIncome - prevSpent

    val incDeltaPct = MoneyUtils.pctChange(totalIncome, prevIncome)
    val expDeltaPct = MoneyUtils.pctChange(totalSpent, prevSpent)
    val keptDeltaPct = if (prevKept > 0 && netKept >= 0) MoneyUtils.pctChange(netKept, prevKept) else null

    val categoryItems = remember(monthItems, uiState.categories) {
        buildCategoryBreakdown(monthItems, uiState, isIncome = false)
    }

    val filteredItems = remember(
        monthItems,
        uiState.searchQuery,
        uiState.filterCategory,
        txTypeFilter,
        uiState.accounts,
        uiState.cards
    ) {
        monthItems.filter { tx ->
            val typeOk = when (txTypeFilter) {
                TxTypeFilter.ALL -> true
                TxTypeFilter.EXPENSES -> !tx.isIncome
                TxTypeFilter.INCOME -> tx.isIncome
                TxTypeFilter.CARDS -> tx.paymentMode.startsWith("c:")
            }
            typeOk &&
                uiState.matchesSearch(tx) &&
                (uiState.filterCategory.isEmpty() || tx.category == uiState.filterCategory)
        }
    }

    val groupedByDate = remember(filteredItems) {
        filteredItems.groupBy { it.date }.entries.sortedByDescending { it.key }
    }

    val totalLiquid = uiState.accounts.sumOf { it.balance }
    val totalCardDebt = uiState.cards.sumOf { it.outstanding }
    val totalGoals = uiState.goals.sumOf { it.savedAmount }
    val totalBalance = totalLiquid + totalGoals - totalCardDebt

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Brand/Actions Bar + Personalized Greeting & Status Summary
        item(key = "greeting_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = mc.heroPrimary
                        ) {
                            Box(
                                modifier = Modifier.size(38.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = "Expense Manager",
                                    tint = Color(0xFFFCEEE6),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = MoneyUtils.timeOfDayGreeting(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onOpenSpendingFlow,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(mc.surfacePill)
                                .testTag("home_spending_flow_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = "Spending flow",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onGoToMore,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(mc.keptGold.copy(alpha = 0.25f))
                                .testTag("home_settings_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Settings and more",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Inline status strip ("You have Drive synced, X alerts and Y recurring")
                val driveSynced = uiState.prefs.lastDriveSyncAt > 0L && uiState.prefs.driveSyncUri.isNotBlank()
                val backupDone = driveSynced || uiState.prefs.lastBackupAt > 0L
                val recurringCount = uiState.recurring.size
                val hasUpdate = uiState.updateInfo?.hasUpdate == true
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "You have",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.mutedText
                    )
                    StatusInlineChip(
                        icon = when {
                            uiState.isSyncingDrive -> Icons.Rounded.CloudSync
                            driveSynced -> Icons.Rounded.CloudDone
                            backupDone -> Icons.Rounded.CloudDone
                            else -> Icons.Rounded.CloudOff
                        },
                        label = when {
                            uiState.isSyncingDrive -> "syncing"
                            driveSynced -> "Drive synced"
                            backupDone -> "backed up"
                            else -> "Drive backup"
                        },
                        tint = if (backupDone) mc.income else MaterialTheme.colorScheme.onSurface,
                        onClick = onGoToMore
                    )
                    if (hasUpdate) {
                        StatusInlineChip(
                            icon = Icons.Rounded.SystemUpdate,
                            label = "update ready",
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = onOpenUpdateSheet
                        )
                    }
                    StatusInlineChip(
                        icon = if (alerts.isEmpty()) Icons.Rounded.NotificationsNone else Icons.Rounded.NotificationsActive,
                        label = if (alerts.isEmpty()) "0 alerts" else "${alerts.size} ${if (alerts.size == 1) "alert" else "alerts"}",
                        tint = if (alerts.isEmpty()) MaterialTheme.colorScheme.onSurface else mc.warning,
                        onClick = onGoToAccounts
                    )
                    StatusInlineChip(
                        icon = Icons.Rounded.Autorenew,
                        label = "$recurringCount recurring",
                        tint = mc.warning,
                        onClick = onGoToMore
                    )
                }
            }
        }

        // In-App GitHub Update Notification Banner
        val updateInfo = uiState.updateInfo
        if (updateInfo != null && updateInfo.hasUpdate && !uiState.updateBannerDismissed) {
            item(key = "app_update_banner") {
                UpdateNotificationBanner(
                    versionName = updateInfo.versionName,
                    notes = updateInfo.releaseNotes,
                    onUpdateClick = onOpenUpdateSheet,
                    onDismiss = onDismissUpdateBanner
                )
            }
        }

        if (alerts.isNotEmpty()) {
            item(key = "alerts") {
                Column { alerts.forEach { AlertBanner(it) } }
            }
        }

        // Hero Terracotta Balance Card + 3-Tile In / Out / Kept Row
        item(key = "hero_and_metrics") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TerracottaBalanceHeroCard(
                    uiState = uiState,
                    totalBalance = totalBalance,
                    totalIncome = totalIncome,
                    totalSpent = totalSpent,
                    netKept = netKept,
                    showMonthMenu = showMonthMenu,
                    onToggleMonthMenu = { showMonthMenu = it },
                    onPrevMonth = onPrevMonth,
                    onNextMonth = onNextMonth,
                    onToggleHideBalances = onToggleHideBalances,
                    onGoToAccounts = onGoToAccounts,
                    onEditBudget = onEditBudget
                )

                // 3-Tile Row: In | Out | Kept
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CashflowMetricTile(
                        title = "In",
                        amount = MoneyUtils.displayMoney(totalIncome, uiState.currency, uiState.hideBalances, compact = true),
                        deltaPct = incDeltaPct,
                        icon = Icons.Rounded.SouthWest,
                        iconBg = IncomeGreenDeep,
                        iconTint = Color(0xFF86EFAC),
                        amountColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).testTag("metric_tile_in")
                    )
                    CashflowMetricTile(
                        title = "Out",
                        amount = MoneyUtils.displayMoney(totalSpent, uiState.currency, uiState.hideBalances, compact = true),
                        deltaPct = expDeltaPct,
                        icon = Icons.Rounded.NorthEast,
                        iconBg = OutRedBadge,
                        iconTint = Color(0xFFFCA5A5),
                        amountColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).testTag("metric_tile_out")
                    )
                    CashflowMetricTile(
                        title = "Kept",
                        amount = MoneyUtils.displayMoney(netKept, uiState.currency, uiState.hideBalances, compact = true),
                        deltaPct = keptDeltaPct,
                        icon = Icons.Rounded.Savings,
                        iconBg = Color(0xFF5A4E1A),
                        iconTint = Color(0xFFE5D270),
                        amountColor = if (netKept >= 0) mc.income else mc.danger,
                        modifier = Modifier.weight(1f).testTag("metric_tile_kept")
                    )
                }
            }
        }

        // 1-Tap Fast Actions Bar
        item(key = "quick_actions") {
            val firstCardKey = uiState.cards.firstOrNull()?.let { "c:${it.id}" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill(
                    icon = Icons.Rounded.Add,
                    label = "Expense",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { onQuickAdd(AddSheetMode.EXPENSE, null) },
                    modifier = Modifier.testTag("qa_expense")
                )
                QuickActionPill(
                    icon = Icons.Rounded.CreditCard,
                    label = "Card Spend",
                    accent = Color(0xFFA78BFA),
                    onClick = {
                        if (firstCardKey != null) onQuickAdd(AddSheetMode.EXPENSE, firstCardKey)
                        else onQuickAddCard()
                    },
                    modifier = Modifier.testTag("qa_card_spend")
                )
                QuickActionPill(
                    icon = Icons.Rounded.SouthWest,
                    label = "Income",
                    accent = mc.income,
                    onClick = { onQuickAdd(AddSheetMode.INCOME, null) },
                    modifier = Modifier.testTag("qa_income")
                )
                QuickActionPill(
                    icon = Icons.Rounded.SwapHoriz,
                    label = "Transfer",
                    accent = mc.transfer,
                    onClick = { onQuickAdd(AddSheetMode.TRANSFER, null) },
                    modifier = Modifier.testTag("qa_transfer")
                )
                QuickActionPill(
                    icon = Icons.Rounded.CallSplit,
                    label = "Split",
                    accent = Color(0xFFF472B6),
                    onClick = { onQuickAdd(AddSheetMode.SPLIT, null) },
                    modifier = Modifier.testTag("qa_split")
                )
                QuickActionPill(
                    icon = Icons.Rounded.Sms,
                    label = "SMS",
                    accent = mc.warning,
                    onClick = { onQuickAdd(AddSheetMode.SMS, null) },
                    modifier = Modifier.testTag("qa_sms")
                )
            }
        }

        // Overview Section (Accounts Treemap + Reports & Budgets 2-col cards)
        item(key = "overview_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Overview",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )

                AccountsTreemapCard(
                    accounts = uiState.accounts,
                    cards = uiState.cards,
                    currency = uiState.currency,
                    hideBalances = uiState.hideBalances,
                    onClick = onGoToAccounts
                )

                // 2-Column Quick Summary Cards: Reports & Budgets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OverviewQuickCard(
                        icon = Icons.Rounded.Equalizer,
                        title = "Reports",
                        subtitle = "Flow & charts",
                        detail = "${monthItems.size} entries",
                        onClick = onGoToReports,
                        modifier = Modifier.weight(1f).testTag("overview_reports_card")
                    )
                    val budgetText = if (uiState.prefs.monthlyBudget > 0) {
                        val left = uiState.prefs.monthlyBudget - totalSpent
                        if (left >= 0) "${MoneyUtils.displayMoney(left, uiState.currency, uiState.hideBalances, compact = true)} left"
                        else "${MoneyUtils.displayMoney(-left, uiState.currency, uiState.hideBalances, compact = true)} over"
                    } else "Set limit"
                    OverviewQuickCard(
                        icon = Icons.Rounded.Savings,
                        title = "Budgets",
                        subtitle = if (uiState.prefs.monthlyBudget > 0) MoneyUtils.displayMoney(uiState.prefs.monthlyBudget, uiState.currency, uiState.hideBalances, compact = true) else "Monthly",
                        detail = budgetText,
                        onClick = onEditBudget,
                        modifier = Modifier.weight(1f).testTag("overview_budgets_card")
                    )
                }

                // Quick Credit Card strip if user has cards
                if (uiState.cards.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.cards.forEach { card ->
                            val util = if (card.creditLimit > 0) (card.outstanding / card.creditLimit).toFloat().coerceIn(0f, 1f) else 0f
                            Surface(
                                modifier = Modifier
                                    .widthIn(min = 164.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onOpenCardDetail(card) }
                                    .testTag("spend_card_tile_${card.id}"),
                                shape = RoundedCornerShape(18.dp),
                                color = mc.cardBackground,
                                border = BorderStroke(1.dp, mc.dividerLine)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CreditCard,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = card.name + if (card.last4.isNotBlank()) " ••${card.last4}" else "",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "Due ${MoneyUtils.displayMoney(card.outstanding, uiState.currency, uiState.hideBalances)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (util > 0.7f) mc.danger else mc.mutedText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (card.creditLimit > 0) {
                                        AnimatedProgressBar(
                                            fraction = util,
                                            color = if (util > 0.7f) mc.danger else MaterialTheme.colorScheme.primary,
                                            height = 4.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Filled-Bar Category Breakdown (Screenshot 1 Style!)
        item(key = "categories") {
            FilledCategoryBreakdownSection(
                title = "Expense",
                items = categoryItems,
                totalAmount = totalSpent,
                currency = uiState.currency,
                hideBalances = uiState.hideBalances,
                selectedCategory = uiState.filterCategory,
                allowExpandSubItems = false,
                onCategoryClick = onToggleCategoryFilter
            )
        }

        // Search Bar + Type Filter Pills
        item(key = "search_and_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            "Search note, category, card or #tag",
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
                    shape = RoundedCornerShape(18.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = mc.cardBackground,
                        unfocusedContainerColor = mc.cardBackground,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_transactions_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TxTypeFilter.entries.forEach { filter ->
                        PillChip(
                            label = filter.label,
                            selected = txTypeFilter == filter,
                            onClick = { txTypeFilter = filter },
                            modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                        )
                    }
                    if (uiState.filterCategory.isNotEmpty()) {
                        PillChip(
                            label = "× ${uiState.filterCategory}",
                            selected = true,
                            onClick = onClearCategoryFilter,
                            modifier = Modifier.testTag("clear_category_filter")
                        )
                    }
                }
            }
        }

        // Transactions Grouped by Date
        if (groupedByDate.isEmpty()) {
            item(key = "empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.ReceiptLong,
                    title = if (monthItems.isEmpty()) "No transactions this month." else "No matching transactions.",
                    subtitle = if (monthItems.isEmpty()) "Tap + or Quick Add above to log in seconds." else "Try changing your search or filter."
                )
            }
        } else {
            items(groupedByDate, key = { it.key }) { (dateStr, dayItems) ->
                val dayNet = dayItems.sumOf { if (it.isIncome) it.amount else -it.amount }
                val dayNetStr = if (uiState.hideBalances) "${uiState.currency}••••"
                else (if (dayNet >= 0) "+" else "−") + MoneyUtils.formatMoney(abs(dayNet), uiState.currency)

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
private fun StatusInlineChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = mc.surfacePill.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun UpdateNotificationBanner(
    versionName: String,
    notes: String,
    onUpdateClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onUpdateClick)
            .testTag("home_update_banner"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = if (mc.isDark) 0.18f else 0.12f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = "App update available",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Update available · v$versionName",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onUpdateClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = CircleShape,
                modifier = Modifier.testTag("home_update_now_btn")
            ) {
                Text("Update", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss update banner",
                    tint = mc.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TerracottaBalanceHeroCard(
    uiState: ExpenseUiState,
    totalBalance: Double,
    totalIncome: Double,
    totalSpent: Double,
    netKept: Double,
    showMonthMenu: Boolean,
    onToggleMonthMenu: (Boolean) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleHideBalances: () -> Unit,
    onGoToAccounts: () -> Unit,
    onEditBudget: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val (sym, whole, frac) = MoneyUtils.formatBigParts(totalBalance, uiState.currency)
    val keptPct = if (totalIncome > 0) ((netKept / totalIncome) * 100.0).roundToInt().coerceIn(-999, 100) else null
    val monthName = MoneyUtils.monthNameOnly(uiState.viewYear, uiState.viewMonth)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp)),
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 8.dp,
        color = mc.heroPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(color = mc.heroPrimary)
                    // Organic wavy lighter copper contour on the right side (matching Screenshot 4)
                    val wavePath = Path().apply {
                        moveTo(size.width * 0.44f, 0f)
                        cubicTo(
                            size.width * 0.56f, size.height * 0.22f,
                            size.width * 0.36f, size.height * 0.52f,
                            size.width * 0.50f, size.height * 0.78f
                        )
                        cubicTo(
                            size.width * 0.62f, size.height * 0.96f,
                            size.width * 0.85f, size.height * 1.05f,
                            size.width, size.height * 0.84f
                        )
                        lineTo(size.width, 0f)
                        close()
                    }
                    drawPath(path = wavePath, color = mc.heroSecondary.copy(alpha = 0.58f))

                    // Subtle bottom organic scallop wave
                    val bottomWave = Path().apply {
                        moveTo(0f, size.height * 0.88f)
                        cubicTo(
                            size.width * 0.28f, size.height * 0.76f,
                            size.width * 0.62f, size.height * 1.02f,
                            size.width, size.height * 0.86f
                        )
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(path = bottomWave, color = mc.heroDeep.copy(alpha = 0.5f))
                }
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top bar: "Total balance >"  |  [December ▾]  |  [👁]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onGoToAccounts)
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Total balance",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFFCEEE6).copy(alpha = 0.88f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Accounts",
                        tint = Color(0xFFFCEEE6).copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box {
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onToggleMonthMenu(true) }
                                .testTag("hero_month_picker"),
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = monthName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFCEEE6)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Switch month",
                                    tint = Color(0xFFFCEEE6),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showMonthMenu,
                            onDismissRequest = { onToggleMonthMenu(false) }
                        ) {
                            DropdownMenuItem(
                                text = { Text("← Previous month") },
                                onClick = {
                                    onPrevMonth()
                                    onToggleMonthMenu(false)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("→ Next month") },
                                onClick = {
                                    onNextMonth()
                                    onToggleMonthMenu(false)
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleHideBalances,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("toggle_privacy_eye")
                    ) {
                        Icon(
                            imageVector = if (uiState.hideBalances) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (uiState.hideBalances) "Show balances" else "Hide balances",
                            tint = Color(0xFFFCEEE6).copy(alpha = 0.9f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Huge Total Balance Figure
            if (uiState.hideBalances) {
                Text(
                    text = "${uiState.currency}••••••",
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFFCEEE6),
                    modifier = Modifier.testTag("hero_total_spent")
                )
            } else {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFCEEE6))) {
                            append(sym)
                            append(whole)
                        }
                        withStyle(SpanStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFCEEE6).copy(alpha = 0.82f))) {
                            append(frac)
                        }
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("hero_total_spent")
                )
            }

            // Kept % Pill + Spent/Income Context
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Savings,
                            contentDescription = null,
                            tint = if (keptPct != null && keptPct < 0) Color(0xFFFCA5A5) else Color(0xFF4ADE80),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = when {
                                keptPct != null -> "Kept $keptPct%"
                                totalSpent > 0 -> "Spent ${MoneyUtils.displayMoney(totalSpent, uiState.currency, uiState.hideBalances, compact = true)}"
                                else -> "Ready to track"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (keptPct != null && keptPct < 0) Color(0xFFFCA5A5) else Color(0xFF4ADE80)
                        )
                    }
                }

                val subLabel = when {
                    totalIncome > 0 -> "${MoneyUtils.displayMoney(netKept, uiState.currency, uiState.hideBalances)} of ${MoneyUtils.displayMoney(totalIncome, uiState.currency, uiState.hideBalances)}"
                    uiState.prefs.monthlyBudget > 0 -> "Budget ${MoneyUtils.displayMoney(uiState.prefs.monthlyBudget, uiState.currency, uiState.hideBalances)}"
                    else -> MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth)
                }
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFFCEEE6).copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Optional Budget Bar if user configured a monthly budget
            if (uiState.prefs.monthlyBudget > 0) {
                SegmentedHeroProgressBar(
                    fraction = (totalSpent / uiState.prefs.monthlyBudget).toFloat(),
                    isOverBudget = totalSpent > uiState.prefs.monthlyBudget
                )
            }
        }
    }
}

@Composable
private fun CashflowMetricTile(
    title: String,
    amount: String,
    deltaPct: Double?,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    amountColor: Color,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = mc.cardBackground,
        tonalElevation = if (mc.isDark) 2.dp else 0.dp,
        shadowElevation = if (mc.isDark) 3.dp else 1.5.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = mc.mutedText
                )
            }

            Text(
                text = amount,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = amountColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val deltaColor = when {
                deltaPct == null -> mc.mutedText
                title == "Out" -> if (deltaPct <= 0) mc.income else mc.danger
                else -> if (deltaPct >= 0) mc.income else mc.danger
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (deltaPct != null) {
                    Icon(
                        imageVector = if (deltaPct >= 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                        contentDescription = null,
                        tint = deltaColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${abs(deltaPct).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = deltaColor
                    )
                } else {
                    Text(
                        text = "This mo",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewQuickCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = mc.cardBackground,
        tonalElevation = if (mc.isDark) 2.dp else 0.dp,
        shadowElevation = if (mc.isDark) 3.dp else 1.5.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(mc.surfacePill),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = mc.mutedText,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = mc.cardBackground,
        shadowElevation = if (mc.isDark) 2.dp else 1.dp,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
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
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("tx_item_${tx.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(catColor.copy(alpha = if (mc.isDark) 0.28f else 0.16f)),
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
        val amountText = if (uiState.hideBalances) "${uiState.currency}••••"
        else (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(tx.amount, uiState.currency)

        Surface(shape = CircleShape, color = pillBg) {
            Text(
                text = amountText,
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
