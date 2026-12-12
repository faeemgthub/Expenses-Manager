package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.TxTypeFilter
import com.example.ui.components.*
import com.example.ui.sheets.AddSheetMode
import com.example.ui.sheets.CashflowSheetKind
import com.example.ui.sheets.CashflowTransactionsSheetContent
import com.example.ui.theme.IncomeGreenDeep
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutRedBadge
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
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
    onAddRecurring: () -> Unit,
    onEditRecurring: (RecurringEntity) -> Unit,
    onConfirmRecurring: (RecurringEntity) -> Unit,
    onUnskipRecurring: (Long) -> Unit,
    onDeleteRecurring: (Long) -> Unit,
    onPayLoan: (LoanEntity) -> Unit,
    onPayCard: (CreditCardEntity) -> Unit,
    onAdjustBalances: () -> Unit,
    onGoToTransactions: () -> Unit = {},
    onScanReceipt: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }
    var txTypeFilter by remember { mutableStateOf(TxTypeFilter.ALL) }
    var showMonthMenu by remember { mutableStateOf(false) }
    var cashflowSheetKind by remember { mutableStateOf<CashflowSheetKind?>(null) }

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
    val latestFive = remember(monthItems) { monthItems.take(5) }
    val topCategory = categoryItems.firstOrNull()

    val totalLiquid = uiState.accounts.sumOf { it.balance }
    val totalCardDebt = uiState.cards.sumOf { it.outstanding }
    val totalGoals = uiState.goals.sumOf { it.savedAmount }
    val totalBalance = totalLiquid + totalGoals - totalCardDebt

    val recurringSummary = remember(
        uiState.recurring,
        uiState.loans,
        uiState.cards,
        uiState.transactions,
        uiState.accounts,
        uiState.prefs.monthlyBudget,
        uiState.prefs.skippedRecurringKeys,
        uiState.viewYear,
        uiState.viewMonth
    ) {
        uiState.recurringMonthSummary()
    }
    val viewMonthName = MoneyUtils.monthNameOnly(uiState.viewYear, uiState.viewMonth)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Brand/Actions Bar + Material 3 Expressive Greeting Header
        item(key = "greeting_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(15.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            shadowElevation = 2.dp
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.material_you_wallet_icon_1797003165374),
                                contentDescription = "Expense Manager",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(15.dp))
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "EXPENSE MANAGER · ${MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth).uppercase()}",
                                style = MoneyTextStyles.sectionOverline,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = MoneyUtils.timeOfDayGreeting(),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = OutfitDisplay,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = onOpenSpendingFlow,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = mc.surfacePill,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("home_spending_flow_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = "Spending flow",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onGoToMore,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("home_settings_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Settings and more",
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                // Inline status strip ("You have Drive synced, X alerts and Y monthly dues")
                val driveSynced = uiState.prefs.lastDriveSyncAt > 0L && uiState.prefs.driveSyncUri.isNotBlank()
                val backupDone = driveSynced || uiState.prefs.lastBackupAt > 0L
                val commitmentCount = recurringSummary.items.size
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
                        label = if (recurringSummary.totalRecurring > 0.0) {
                            "$commitmentCount due · ${MoneyUtils.displayMoney(recurringSummary.totalRecurring, uiState.currency, uiState.hideBalances, compact = true)}"
                        } else "$commitmentCount recurring",
                        tint = mc.warning,
                        onClick = onAddRecurring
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

        // Hero Balance Card + Connected Segmented 3-Tile In / Out / Kept Row
        item(key = "hero_and_metrics") {
            val bankLiquid = uiState.accounts.filter { !it.name.contains("cash", ignoreCase = true) }.sumOf { it.balance }
            val cashLiquid = uiState.accounts.filter { it.name.contains("cash", ignoreCase = true) }.sumOf { it.balance }
            val incomeCount = remember(monthItems) { monthItems.count { it.isIncome } }
            val expenseCount = remember(monthItems) { monthItems.count { !it.isIncome } }
            val keptPctInline = if (totalIncome > 0) ((netKept / totalIncome) * 100.0).roundToInt().coerceIn(-999, 100) else null

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TerracottaBalanceHeroCard(
                    uiState = uiState,
                    totalBalance = totalBalance,
                    bankLiquid = bankLiquid,
                    cashLiquid = cashLiquid,
                    cardDebt = totalCardDebt,
                    totalIncome = totalIncome,
                    totalSpent = totalSpent,
                    netKept = netKept,
                    showMonthMenu = showMonthMenu,
                    onToggleMonthMenu = { showMonthMenu = it },
                    onPrevMonth = onPrevMonth,
                    onNextMonth = onNextMonth,
                    onToggleHideBalances = onToggleHideBalances,
                    onGoToAccounts = onGoToAccounts,
                    onAdjustBalances = onAdjustBalances,
                    onEditBudget = onEditBudget
                )

                // Connected 3-Tile Row: In | Out | Kept (Material 3 Expressive segmented corners + directional animations)
                val maxFlow = max(totalIncome, max(totalSpent, abs(netKept))).coerceAtLeast(1.0)
                val inFill = if (totalIncome > 0) (totalIncome / maxFlow).toFloat().coerceIn(0.18f, 0.92f) else 0.12f
                val outFill = if (totalSpent > 0) (totalSpent / maxFlow).toFloat().coerceIn(0.18f, 0.92f) else 0.12f
                val keptFill = if (totalIncome > 0) (netKept / totalIncome).toFloat().coerceIn(0.12f, 0.92f) else 0.18f

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CashflowMetricTile(
                        title = "In",
                        amountValue = totalIncome,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        deltaPct = incDeltaPct,
                        fallbackDetail = if (incomeCount > 0) "$incomeCount ${if (incomeCount == 1) "entry" else "entries"}" else "Tap to view",
                        icon = Icons.Rounded.SouthWest,
                        iconBg = IncomeGreenDeep,
                        iconTint = Color(0xFF86EFAC),
                        amountColor = MaterialTheme.colorScheme.onSurface,
                        fillRatio = inFill,
                        accentColor = mc.income,
                        animKind = CashflowTileAnimKind.INCOMING,
                        showInteractiveChevron = true,
                        tileShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 28.dp, bottomEnd = 8.dp),
                        onClick = { cashflowSheetKind = CashflowSheetKind.INCOMING },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("metric_tile_in")
                    )
                    CashflowMetricTile(
                        title = "Out",
                        amountValue = totalSpent,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        deltaPct = expDeltaPct,
                        fallbackDetail = if (expenseCount > 0) "$expenseCount ${if (expenseCount == 1) "spend" else "spends"}" else "Tap to view",
                        icon = Icons.Rounded.NorthEast,
                        iconBg = OutRedBadge,
                        iconTint = Color(0xFFFCA5A5),
                        amountColor = MaterialTheme.colorScheme.onSurface,
                        fillRatio = outFill,
                        accentColor = mc.danger,
                        animKind = CashflowTileAnimKind.OUTGOING,
                        showInteractiveChevron = true,
                        tileShape = RoundedCornerShape(8.dp),
                        onClick = { cashflowSheetKind = CashflowSheetKind.OUTGOING },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("metric_tile_out")
                    )
                    CashflowMetricTile(
                        title = "Kept",
                        amountValue = netKept,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        deltaPct = keptDeltaPct,
                        fallbackDetail = when {
                            keptPctInline != null -> "$keptPctInline% saved"
                            netKept < 0 -> "Over income"
                            else -> "Net flow"
                        },
                        icon = Icons.Rounded.Savings,
                        iconBg = Color(0xFF5A4E1A),
                        iconTint = Color(0xFFE5D270),
                        amountColor = if (netKept >= 0) mc.income else mc.danger,
                        fillRatio = keptFill,
                        accentColor = if (netKept >= 0) mc.keptGold else mc.danger,
                        animKind = CashflowTileAnimKind.KEPT,
                        showInteractiveChevron = false,
                        tileShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 28.dp),
                        onClick = onGoToReports,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("metric_tile_kept")
                    )
                }
            }
        }

        // Streamlined 1-Tap Quick Actions Bar
        item(key = "quick_actions") {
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
                    icon = Icons.Rounded.DocumentScanner,
                    label = "Scan Receipt",
                    accent = Color(0xFFA78BFA),
                    onClick = onScanReceipt,
                    modifier = Modifier.testTag("qa_scan_receipt")
                )
                QuickActionPill(
                    icon = Icons.Rounded.Tune,
                    label = "Adjust Balance",
                    accent = mc.keptGold,
                    onClick = onAdjustBalances,
                    modifier = Modifier.testTag("qa_adjust_balance")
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

        // Monthly Budget Progress Card
        item(key = "monthly_budget_progress") {
            val budget = uiState.prefs.monthlyBudget
            MoneyCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onEditBudget)
                    .testTag("home_budget_progress_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TrackChanges,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Monthly budget",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (budget > 0) {
                                    "${MoneyUtils.displayMoney(totalSpent, uiState.currency, uiState.hideBalances)} of ${MoneyUtils.displayMoney(budget, uiState.currency, uiState.hideBalances)}"
                                } else {
                                    "Tap to set your monthly spending cap"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                    }

                    if (budget > 0) {
                        val pct = ((totalSpent / budget) * 100.0).roundToInt().coerceAtLeast(0)
                        val over = totalSpent > budget
                        Surface(
                            shape = CircleShape,
                            color = (if (over) mc.danger else if (pct >= 80) mc.warning else mc.income).copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "$pct%",
                                style = MoneyTextStyles.monoBadge,
                                color = if (over) mc.danger else if (pct >= 80) mc.warning else mc.income,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "Set cap →",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (budget > 0) {
                    val ratio = (totalSpent / budget).toFloat().coerceIn(0f, 1f)
                    val remaining = MoneyUtils.subMoney(budget, totalSpent)
                    val dailySafe = if (remaining > 0 && recurringSummary.remainingDaysInMonth > 0) {
                        remaining / recurringSummary.remainingDaysInMonth
                    } else 0.0
                    Spacer(modifier = Modifier.height(10.dp))
                    AnimatedProgressBar(
                        fraction = ratio,
                        color = when {
                            totalSpent > budget -> mc.danger
                            ratio >= 0.8f -> mc.warning
                            else -> MaterialTheme.colorScheme.primary
                        },
                        height = 8.dp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (remaining >= 0) {
                                "${MoneyUtils.displayMoney(remaining, uiState.currency, uiState.hideBalances)} left"
                            } else {
                                "${MoneyUtils.displayMoney(abs(remaining), uiState.currency, uiState.hideBalances)} over budget"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (remaining >= 0) mc.income else mc.danger
                        )
                        if (remaining > 0) {
                            Text(
                                text = "${MoneyUtils.displayMoney(dailySafe, uiState.currency, uiState.hideBalances, compact = true)}/day safe · ${recurringSummary.remainingDaysInMonth}d left",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                    }
                }
            }
        }

        // Monthly Commitments Section (In-Hand After Commitments + Recurring / EMI / Card Due List)
        item(key = "commitments_header") {
            Text(
                text = "Monthly commitments",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = OutfitDisplay,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )
        }

        item(key = "in_hand_after_recurring") {
            InHandAfterRecurringCard(
                summary = recurringSummary,
                monthName = viewMonthName,
                currency = uiState.currency,
                hideBalances = uiState.hideBalances,
                onAddRecurring = onAddRecurring
            )
        }

        item(key = "recurring_transactions_list") {
            RecurringTransactionsCard(
                uiState = uiState,
                summary = recurringSummary,
                monthName = viewMonthName,
                onAddRecurring = onAddRecurring,
                onEditRecurring = onEditRecurring,
                onConfirmRecurring = onConfirmRecurring,
                onUnskipRecurring = onUnskipRecurring,
                onDeleteRecurring = onDeleteRecurring,
                onPayLoan = onPayLoan,
                onPayCard = onPayCard
            )
        }

        // Financial Insights Snapshot Card (Data-Driven, Zero Duplication)
        item(key = "home_financial_insights") {
            val savingsRate = if (totalIncome > 0.0) ((netKept / totalIncome) * 100.0).roundToInt() else null
            MoneyCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onGoToReports)
                    .testTag("home_insights_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoGraph,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Financial insights",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Reports",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open reports",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Insight Pill 1: Top category
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("Top spend", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            Text(
                                text = if (topCategory != null) "${topCategory.emoji} ${topCategory.name}" else "No spends yet",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (topCategory != null) {
                                    "${MoneyUtils.displayMoney(topCategory.total, uiState.currency, uiState.hideBalances, compact = true)} (${topCategory.sharePct.roundToInt()}%)"
                                } else "$viewMonthName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Insight Pill 2: Savings rate or MoM trend
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (savingsRate != null) "Savings rate" else "Monthly pace",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                            Text(
                                text = when {
                                    savingsRate != null -> "$savingsRate% kept"
                                    expDeltaPct != null -> "${if (expDeltaPct >= 0) "+" else "−"}${abs(expDeltaPct).roundToInt()}% vs last mo"
                                    else -> "${monthItems.size} entries"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    savingsRate != null -> if (savingsRate >= 20) mc.income else if (savingsRate >= 0) mc.warning else mc.danger
                                    expDeltaPct != null -> if (expDeltaPct <= 0) mc.income else mc.danger
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1
                            )
                            Text(
                                text = when {
                                    savingsRate != null && savingsRate >= 20 -> "Healthy surplus"
                                    savingsRate != null && savingsRate >= 0 -> "Tight margin"
                                    savingsRate != null -> "Spending exceeds income"
                                    else -> "Tap for full charts"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Latest Five Transactions Section
        item(key = "latest_transactions_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Latest transactions",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = OutfitDisplay,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = onGoToTransactions,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("home_view_all_tx_btn")
                ) {
                    Text(
                        text = if (monthItems.size > 5) "View all (${monthItems.size}) →" else "View all →",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (latestFive.isEmpty()) {
            item(key = "latest_empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.ReceiptLong,
                    title = "No transactions in $viewMonthName.",
                    subtitle = "Tap + or Quick Add above to log an expense or income in seconds."
                )
            }
        } else {
            item(key = "latest_five_card") {
                MoneyCard(contentPadding = 0.dp) {
                    latestFive.forEachIndexed { idx, tx ->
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
                    if (monthItems.size > 5) {
                        HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onGoToTransactions)
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "See all ${monthItems.size} transactions in Activity",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    // Interactive Sheet for All Incoming / All Outgoing Transactions
    val activeCashflowSheet = cashflowSheetKind
    if (activeCashflowSheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { cashflowSheetKind = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            CashflowTransactionsSheetContent(
                kind = activeCashflowSheet,
                uiState = uiState,
                onEditTransaction = onEditTransaction,
                onDeleteTransaction = onDeleteTransaction,
                onQuickAdd = { mode -> onQuickAdd(mode, null) },
                onClose = { cashflowSheetKind = null }
            )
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
    bankLiquid: Double,
    cashLiquid: Double,
    cardDebt: Double,
    totalIncome: Double,
    totalSpent: Double,
    netKept: Double,
    showMonthMenu: Boolean,
    onToggleMonthMenu: (Boolean) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleHideBalances: () -> Unit,
    onGoToAccounts: () -> Unit,
    onAdjustBalances: () -> Unit,
    onEditBudget: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val animatedBalance by animateFloatAsState(
        targetValue = totalBalance.toFloat(),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "hero_balance_rollup"
    )
    val (sym, whole, frac) = MoneyUtils.formatBigParts(animatedBalance.toDouble(), uiState.currency)
    val keptPct = if (totalIncome > 0) ((netKept / totalIncome) * 100.0).roundToInt().coerceIn(-999, 100) else null
    val monthName = MoneyUtils.monthNameOnly(uiState.viewYear, uiState.viewMonth)

    // Financial health ratio subtly modulates the aurora's warmth and intensity
    val healthRatio = when {
        uiState.prefs.monthlyBudget > 0 -> {
            ((uiState.prefs.monthlyBudget - totalSpent) / uiState.prefs.monthlyBudget).toFloat()
        }
        totalIncome > 0 -> (netKept / totalIncome).toFloat()
        totalBalance > 0 -> 0.72f
        else -> 0.36f
    }.coerceIn(0.14f, 0.95f)

    val healthPct = (healthRatio * 100f).roundToInt()
    val lowHealthTint = healthRatio < 0.25f

    // Aurora Silk Mesh + Luminous Orbit Ribbons + Twinkling Stardust Motes
    val auroraTransition = rememberInfiniteTransition(label = "hero_aurora_mesh")
    val orbitAngle by auroraTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_orbit"
    )
    val ribbonAngle by auroraTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_ribbon"
    )
    val shimmerSweep by auroraTransition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_sheen"
    )
    val moteDrift by auroraTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_motes"
    )

    // Hoist colors outside drawBehind (DrawScope is non-composable)
    val baseDeep = mc.heroDeep
    val basePrimary = mc.heroPrimary
    val auroraGlowA = if (lowHealthTint) Color(0xFFF87171) else mc.heroSecondary
    val auroraGlowB = if (lowHealthTint) Color(0xFFFCA5A5) else Color(0xFF93C5FD)
    val auroraGlowC = if (lowHealthTint) Color(0xFFFBBF24) else Color(0xFF6EE7B7)

    val heroShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(heroShape),
        shape = heroShape,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 8.dp,
        color = baseDeep
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height

                    // 1. Rich diagonal deep canvas base
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(baseDeep, basePrimary, baseDeep),
                            start = Offset(0f, 0f),
                            end = Offset(w, h)
                        )
                    )

                    // 2. Three drifting volumetric aurora orbs following smooth Lissajous orbits
                    val orb1Center = Offset(
                        x = w * (0.76f + 0.14f * cos(orbitAngle)),
                        y = h * (0.24f + 0.16f * sin(orbitAngle * 2f))
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                auroraGlowA.copy(alpha = 0.62f),
                                auroraGlowA.copy(alpha = 0.18f),
                                Color.Transparent
                            ),
                            center = orb1Center,
                            radius = w * 0.62f
                        ),
                        radius = w * 0.62f,
                        center = orb1Center
                    )

                    val orb2Center = Offset(
                        x = w * (0.20f + 0.16f * sin(orbitAngle + 1.2f)),
                        y = h * (0.78f + 0.14f * cos(orbitAngle))
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                auroraGlowB.copy(alpha = 0.34f),
                                auroraGlowB.copy(alpha = 0.09f),
                                Color.Transparent
                            ),
                            center = orb2Center,
                            radius = w * 0.56f
                        ),
                        radius = w * 0.56f,
                        center = orb2Center
                    )

                    val breathe = 0.5f + 0.5f * sin(ribbonAngle)
                    val orb3Center = Offset(
                        x = w * (0.50f + 0.18f * cos(orbitAngle + 3.1f)),
                        y = h * (0.48f + 0.12f * sin(orbitAngle + 1.8f))
                    )
                    val orb3Radius = w * (0.34f + 0.08f * breathe)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                auroraGlowC.copy(alpha = 0.22f + 0.08f * breathe),
                                Color.Transparent
                            ),
                            center = orb3Center,
                            radius = orb3Radius
                        ),
                        radius = orb3Radius,
                        center = orb3Center
                    )

                    // 3. Two translucent flowing Bezier silk light ribbons
                    val ribbon1 = Path().apply {
                        val yStart = h * (0.72f + 0.08f * sin(ribbonAngle))
                        val yEnd = h * (0.26f + 0.09f * cos(ribbonAngle + 0.8f))
                        moveTo(-w * 0.06f, yStart)
                        cubicTo(
                            w * 0.28f, h * (0.42f + 0.14f * cos(ribbonAngle)),
                            w * 0.66f, h * (0.74f + 0.12f * sin(ribbonAngle + 1.6f)),
                            w * 1.06f, yEnd
                        )
                    }
                    drawPath(
                        path = ribbon1,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.24f),
                                auroraGlowC.copy(alpha = 0.36f),
                                Color.Transparent
                            )
                        ),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val ribbon2 = Path().apply {
                        val yStart = h * (0.86f + 0.06f * cos(ribbonAngle + 2.1f))
                        val yEnd = h * (0.44f + 0.08f * sin(ribbonAngle + 1.3f))
                        moveTo(-w * 0.06f, yStart)
                        cubicTo(
                            w * 0.34f, h * (0.88f + 0.10f * sin(ribbonAngle + 0.9f)),
                            w * 0.68f, h * (0.36f + 0.12f * cos(ribbonAngle + 2.0f)),
                            w * 1.06f, yEnd
                        )
                    }
                    drawPath(
                        path = ribbon2,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                auroraGlowB.copy(alpha = 0.28f),
                                Color.White.copy(alpha = 0.20f),
                                Color.Transparent
                            )
                        ),
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // 4. Gently twinkling stardust bokeh motes
                    val motes = listOf(
                        Triple(0.16f, 0.28f, 0.00f),
                        Triple(0.42f, 0.18f, 0.24f),
                        Triple(0.68f, 0.34f, 0.51f),
                        Triple(0.84f, 0.62f, 0.72f),
                        Triple(0.28f, 0.74f, 0.38f),
                        Triple(0.58f, 0.78f, 0.87f)
                    )
                    motes.forEachIndexed { idx, (xFrac, yFrac, offset) ->
                        val t = (moteDrift + offset) % 1f
                        val twinkle = sin(t * PI.toFloat()).coerceIn(0f, 1f)
                        val mx = w * xFrac + cos(orbitAngle + idx * 1.3f) * 8.dp.toPx()
                        val my = h * yFrac - (t - 0.5f) * 14.dp.toPx()
                        val coreR = (1.4f + (idx % 2) * 0.8f).dp.toPx()
                        drawCircle(
                            color = Color.White.copy(alpha = twinkle * 0.14f),
                            radius = coreR * 3.2f,
                            center = Offset(mx, my)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = twinkle * 0.45f),
                            radius = coreR,
                            center = Offset(mx, my)
                        )
                    }

                    // 5. Subtle diagonal glass specular sheen
                    val sx = w * shimmerSweep
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.09f),
                                Color.Transparent
                            ),
                            start = Offset(sx - w * 0.18f, 0f),
                            end = Offset(sx + w * 0.18f, h)
                        )
                    )
                }
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar matching reference layout: "Total balance >"  |  [December ▾]  |  [👁]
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
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Total balance",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        color = Color.White.copy(alpha = 0.90f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Accounts",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(19.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = monthName,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    ),
                                    color = Color.White
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Switch month",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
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
                            .size(38.dp)
                            .testTag("toggle_privacy_eye")
                    ) {
                        Icon(
                            imageVector = if (uiState.hideBalances) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (uiState.hideBalances) "Show balances" else "Hide balances",
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // Huge Ultra-Bold Google Sans Flex Total Balance Figure (matching reference screenshot)
            if (uiState.hideBalances) {
                Text(
                    text = "${uiState.currency}••••••",
                    style = MoneyTextStyles.heroWhole,
                    color = Color.White,
                    modifier = Modifier.testTag("hero_total_spent")
                )
            } else {
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                fontFamily = OutfitDisplay,
                                fontSize = 44.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-1.4).sp,
                                fontFeatureSettings = "tnum",
                                color = Color.White
                            )
                        ) {
                            append(sym)
                            append(whole)
                        }
                        withStyle(
                            SpanStyle(
                                fontFamily = OutfitDisplay,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.4).sp,
                                fontFeatureSettings = "tnum",
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        ) {
                            append(frac)
                        }
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("hero_total_spent")
                )
            }

            // Kept % Pill + Context Amount ("Kept 75%   ₹5,307 of ₹7,042")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isNegativeKept = (keptPct != null && keptPct < 0) || lowHealthTint
                val pillTint = if (isNegativeKept) Color(0xFFFCA5A5) else Color(0xFF4ADE80)
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isNegativeKept) Icons.AutoMirrored.Rounded.TrendingDown else Icons.Rounded.Savings,
                            contentDescription = null,
                            tint = pillTint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                keptPct != null -> "Kept $keptPct%"
                                uiState.prefs.monthlyBudget > 0 -> "Left $healthPct%"
                                totalSpent > 0 -> "Spent ${MoneyUtils.displayMoney(totalSpent, uiState.currency, uiState.hideBalances, compact = true)}"
                                else -> "On Track"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.5.sp
                            ),
                            color = pillTint
                        )
                    }
                }

                val subLabel = when {
                    totalIncome > 0 -> "${MoneyUtils.displayMoney(netKept, uiState.currency, uiState.hideBalances)} of ${MoneyUtils.displayMoney(totalIncome, uiState.currency, uiState.hideBalances)}"
                    uiState.prefs.monthlyBudget > 0 -> "of ${MoneyUtils.displayMoney(uiState.prefs.monthlyBudget, uiState.currency, uiState.hideBalances)} budget"
                    else -> MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth)
                }
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Complete Balance Breakdown Footer (Bank · Cash · Card Due + Quick Edit)
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.8.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroBalanceSubItem(
                        label = "Bank",
                        value = MoneyUtils.displayMoney(bankLiquid, uiState.currency, uiState.hideBalances, compact = true)
                    )
                    HeroBalanceSubItem(
                        label = "Cash",
                        value = MoneyUtils.displayMoney(cashLiquid, uiState.currency, uiState.hideBalances, compact = true)
                    )
                    if (cardDebt > 0.5) {
                        HeroBalanceSubItem(
                            label = "Cards",
                            value = "−${MoneyUtils.displayMoney(cardDebt, uiState.currency, uiState.hideBalances, compact = true)}",
                            valueColor = Color(0xFFFCA5A5)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onAdjustBalances)
                        .testTag("hero_adjust_balance_btn"),
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Adjust bank and cash balances",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Edit",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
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
private fun HeroBalanceSubItem(
    label: String,
    value: String,
    valueColor: Color = Color.White
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.68f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1
        )
    }
}

private enum class CashflowTileAnimKind { INCOMING, OUTGOING, KEPT }

@Composable
private fun CashflowMetricTile(
    title: String,
    amountValue: Double,
    currency: String,
    hideBalances: Boolean,
    deltaPct: Double?,
    fallbackDetail: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    amountColor: Color,
    fillRatio: Float,
    accentColor: Color,
    animKind: CashflowTileAnimKind,
    showInteractiveChevron: Boolean,
    tileShape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val isDark = mc.isDark
    val animatedVal by animateFloatAsState(
        targetValue = amountValue.toFloat(),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "tile_val_$title"
    )
    val animatedIntensity by animateFloatAsState(
        targetValue = fillRatio.coerceIn(0.18f, 0.95f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
        label = "tile_intensity_$title"
    )
    val flowTransition = rememberInfiniteTransition(label = "tile_flow_$title")
    val pulseProgress by flowTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (animKind) {
                    CashflowTileAnimKind.INCOMING -> 3400
                    CashflowTileAnimKind.OUTGOING -> 3100
                    CashflowTileAnimKind.KEPT -> 4200
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "tile_pulse_$title"
    )
    val iconFloat by flowTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tile_icon_float_$title"
    )
    val displayText = MoneyUtils.displayMoney(animatedVal.toDouble(), currency, hideBalances, compact = true)

    Surface(
        modifier = modifier
            .clip(tileShape)
            .clickable(onClick = onClick),
        shape = tileShape,
        color = mc.cardBackground,
        tonalElevation = if (isDark) 2.dp else 0.dp,
        shadowElevation = if (isDark) 3.dp else 1.5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val strength = if (isDark) 1.0f else 0.78f

                    when (animKind) {
                        CashflowTileAnimKind.INCOMING -> {
                            // 1. Soft breathing emerald aurora halo in top-left corner
                            val haloCenter = Offset(w * 0.22f, h * 0.22f)
                            val breathe = 0.5f + 0.5f * sin(pulseProgress * 2f * PI.toFloat())
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = (0.16f + 0.06f * breathe) * strength),
                                        Color.Transparent
                                    ),
                                    center = haloCenter,
                                    radius = w * 0.78f
                                ),
                                radius = w * 0.78f,
                                center = haloCenter
                            )

                            // 2. Three concentric inward-flowing energy rings converging toward top-left
                            for (i in 0 until 3) {
                                val t = (pulseProgress + i / 3f) % 1f
                                // Radius shrinks inward (1 -> 0) to convey incoming flow
                                val radius = (1f - t) * w * 0.85f + 10.dp.toPx()
                                val ringAlpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * 0.17f * strength
                                drawCircle(
                                    color = accentColor.copy(alpha = ringAlpha),
                                    radius = radius,
                                    center = haloCenter,
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }

                            // 3. Ascending luminous Bezier sparkline ribbon + travelling glowing bead
                            val startPt = Offset(w * 0.08f, h * 0.90f)
                            val ctrlPt = Offset(w * 0.48f, h * (0.94f - 0.14f * animatedIntensity))
                            val endPt = Offset(w * 0.92f, h * (0.82f - 0.10f * animatedIntensity))
                            val ribbon = Path().apply {
                                moveTo(startPt.x, startPt.y)
                                quadraticTo(ctrlPt.x, ctrlPt.y, endPt.x, endPt.y)
                            }
                            drawPath(
                                path = ribbon,
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.08f * strength),
                                        accentColor.copy(alpha = 0.44f * strength),
                                        accentColor.copy(alpha = 0.16f * strength)
                                    )
                                ),
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                            )
                            val bt = pulseProgress
                            val inv = 1f - bt
                            val dotX = inv * inv * startPt.x + 2f * inv * bt * ctrlPt.x + bt * bt * endPt.x
                            val dotY = inv * inv * startPt.y + 2f * inv * bt * ctrlPt.y + bt * bt * endPt.y
                            val dotAlpha = sin(bt * PI.toFloat()).coerceIn(0f, 1f)
                            drawCircle(
                                color = accentColor.copy(alpha = dotAlpha * 0.34f),
                                radius = 6.dp.toPx(),
                                center = Offset(dotX, dotY)
                            )
                            drawCircle(
                                color = accentColor.copy(alpha = dotAlpha * 0.90f),
                                radius = 2.4.dp.toPx(),
                                center = Offset(dotX, dotY)
                            )
                        }

                        CashflowTileAnimKind.OUTGOING -> {
                            // 1. Soft breathing coral-rose halo radiating from top-right corner
                            val origin = Offset(w * 0.84f, h * 0.18f)
                            val breathe = 0.5f + 0.5f * cos(pulseProgress * 2f * PI.toFloat())
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = (0.16f + 0.06f * breathe) * strength),
                                        Color.Transparent
                                    ),
                                    center = origin,
                                    radius = w * 0.78f
                                ),
                                radius = w * 0.78f,
                                center = origin
                            )

                            // 2. Three concentric outward-radiating ripple rings expanding from top-right
                            for (i in 0 until 3) {
                                val t = (pulseProgress + i / 3f) % 1f
                                // Radius expands outward (0 -> 1) to convey outgoing flow
                                val radius = t * w * 0.85f + 8.dp.toPx()
                                val ringAlpha = (1f - t) * sin(t * PI.toFloat()).coerceIn(0f, 1f) * 0.22f * strength
                                drawCircle(
                                    color = accentColor.copy(alpha = ringAlpha),
                                    radius = radius,
                                    center = origin,
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }

                            // 3. Outflow pulse Bezier arc along bottom + travelling glowing coral ember
                            val startPt = Offset(w * 0.08f, h * (0.83f - 0.08f * animatedIntensity))
                            val ctrlPt = Offset(w * 0.52f, h * 0.94f)
                            val endPt = Offset(w * 0.92f, h * 0.86f)
                            val ribbon = Path().apply {
                                moveTo(startPt.x, startPt.y)
                                quadraticTo(ctrlPt.x, ctrlPt.y, endPt.x, endPt.y)
                            }
                            drawPath(
                                path = ribbon,
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.14f * strength),
                                        accentColor.copy(alpha = 0.44f * strength),
                                        accentColor.copy(alpha = 0.08f * strength)
                                    )
                                ),
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                            )
                            val bt = pulseProgress
                            val inv = 1f - bt
                            val dotX = inv * inv * startPt.x + 2f * inv * bt * ctrlPt.x + bt * bt * endPt.x
                            val dotY = inv * inv * startPt.y + 2f * inv * bt * ctrlPt.y + bt * bt * endPt.y
                            val dotAlpha = sin(bt * PI.toFloat()).coerceIn(0f, 1f)
                            drawCircle(
                                color = accentColor.copy(alpha = dotAlpha * 0.34f),
                                radius = 6.dp.toPx(),
                                center = Offset(dotX, dotY)
                            )
                            drawCircle(
                                color = accentColor.copy(alpha = dotAlpha * 0.90f),
                                radius = 2.4.dp.toPx(),
                                center = Offset(dotX, dotY)
                            )
                        }

                        CashflowTileAnimKind.KEPT -> {
                            // Warm golden orbiting ambient aurora halo + sleek shimmering arc
                            val angle = pulseProgress * 2f * PI.toFloat()
                            val orbCenter = Offset(
                                x = w * (0.72f + 0.14f * cos(angle)),
                                y = h * (0.78f + 0.10f * sin(angle))
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.20f * strength),
                                        Color.Transparent
                                    ),
                                    center = orbCenter,
                                    radius = w * 0.72f
                                ),
                                radius = w * 0.72f,
                                center = orbCenter
                            )
                            val arcY = h * 0.90f
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        accentColor.copy(alpha = 0.42f * strength),
                                        Color.Transparent
                                    ),
                                    startX = w * (pulseProgress - 0.35f),
                                    endX = w * (pulseProgress + 0.35f)
                                ),
                                start = Offset(w * 0.10f, arcY),
                                end = Offset(w * 0.90f, arcY),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
                .padding(horizontal = 13.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        val driftPx = when (animKind) {
                            CashflowTileAnimKind.INCOMING -> iconFloat * 1.4f
                            CashflowTileAnimKind.OUTGOING -> iconFloat * 1.4f
                            CashflowTileAnimKind.KEPT -> 0f
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer {
                                    when (animKind) {
                                        CashflowTileAnimKind.INCOMING -> {
                                            translationX = -driftPx
                                            translationY = driftPx
                                        }
                                        CashflowTileAnimKind.OUTGOING -> {
                                            translationX = driftPx
                                            translationY = -driftPx
                                        }
                                        CashflowTileAnimKind.KEPT -> {
                                            val s = 1f + iconFloat * 0.05f
                                            scaleX = s
                                            scaleY = s
                                        }
                                    }
                                }
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        ),
                        color = mc.mutedText,
                        maxLines = 1
                    )
                }
                if (showInteractiveChevron) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "View all $title transactions",
                        tint = accentColor.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = displayText,
                style = MoneyTextStyles.metricTileAmount,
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
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (deltaPct != null) {
                    Icon(
                        imageVector = if (deltaPct >= 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                        contentDescription = null,
                        tint = deltaColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${abs(deltaPct).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        ),
                        color = deltaColor,
                        maxLines = 1
                    )
                } else {
                    Text(
                        text = fallbackDetail,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (title == "Kept" && amountValue > 0) mc.income else mc.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                style = MoneyTextStyles.rowAmount,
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
