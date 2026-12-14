package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.RecurringItemSource
import com.example.ui.RecurringItemStatus
import com.example.ui.components.*
import com.example.ui.sheets.AddSheetMode
import com.example.ui.sheets.CashflowSheetKind
import com.example.ui.sheets.CashflowTransactionsSheetContent
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    onPayInsurance: (InsuranceEntity) -> Unit = {},
    onAdjustBalances: () -> Unit,
    onGoToTransactions: () -> Unit = {},
    onScanReceipt: () -> Unit = {},
    onOpenFinancialTools: () -> Unit = {},
    openCommitmentsTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var cashflowSheetDirection by remember { mutableStateOf<CashflowSheetKind?>(null) }
    var showAlertsSheet by remember { mutableStateOf(false) }
    var showAllCommitmentsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(openCommitmentsTrigger) {
        if (openCommitmentsTrigger > 0) {
            showAllCommitmentsSheet = true
        }
    }

    val monthItems = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        uiState.transactionsForMonth()
    }
    val prevMonthItems = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        uiState.transactionsForPrevMonth()
    }

    val bankCashSplit = remember(uiState.accounts) { MoneyUtils.splitBankAndCash(uiState.accounts) }
    val totalLiquid = bankCashSplit.total
    val periodSummary = remember(monthItems, uiState.transfers, uiState.accounts, uiState.loans, uiState.viewYear, uiState.viewMonth) {
        uiState.periodSummary()
    }
    val dataQuality = remember(uiState.transactions, uiState.accounts, uiState.loans, uiState.dismissedDuplicateKeys) {
        val raw = FinancialAnalyticsEngine.scanDataQuality(uiState.transactions, uiState.accounts, uiState.loans)
        raw.copy(duplicateGroups = raw.duplicateGroups.filter { it.key !in uiState.dismissedDuplicateKeys })
    }
    val monthIncome = periodSummary.totalIncome
    val monthExpense = periodSummary.totalRealExpenses
    val monthIncomeCount = periodSummary.incomeCount
    val monthExpenseCount = periodSummary.expenseCount
    val monthNet = periodSummary.savingsAmount
    val prevMonthExpense = remember(prevMonthItems, uiState.transfers, uiState.accounts, uiState.loans, uiState.viewYear, uiState.viewMonth) {
        val (py, pm) = MoneyUtils.prevYearMonth(uiState.viewYear, uiState.viewMonth)
        uiState.periodSummary(py, pm).totalRealExpenses
    }

    val recurringSummary = remember(
        uiState.recurring,
        uiState.loans,
        uiState.cards,
        uiState.insurances,
        uiState.transactions,
        uiState.accounts,
        uiState.prefs.monthlyBudget,
        uiState.prefs.skippedRecurringKeys,
        uiState.viewYear,
        uiState.viewMonth
    ) {
        uiState.recurringMonthSummary()
    }

    // Reconstruct a real 7-point balance trend backwards from current liquid balance over recent 6 days
    val balanceSparklinePoints = remember(totalLiquid, uiState.transactions) {
        val pts = DoubleArray(7)
        var running = totalLiquid
        val cal = Calendar.getInstance()
        val dayNetMap = mutableMapOf<String, Double>()
        uiState.transactions.forEach { tx ->
            val skipBal = tx.tags.split(',').any { it.trim().equals("no-bal", ignoreCase = true) }
            if (skipBal || tx.paymentMode.startsWith("c:")) return@forEach
            val key = tx.date.trim().take(10)
            val delta = if (tx.isIncome) tx.amount else -tx.amount
            dayNetMap[key] = (dayNetMap[key] ?: 0.0) + delta
        }
        for (i in 6 downTo 0) {
            pts[i] = running
            val ymd = MoneyUtils.formatYmd(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            )
            val dayDelta = dayNetMap[ymd] ?: 0.0
            running = MoneyUtils.subMoney(running, dayDelta)
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        pts.toList()
    }

    val topCategory = remember(monthItems, uiState.categories) {
        monthItems.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
            .groupBy { it.category }
            .mapValues { e -> e.value.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }
            .maxByOrNull { it.value }
    }

    val latestFive = remember(uiState.transactions) {
        uiState.transactions
            .distinctBy { it.id }
            .sortedWith(compareByDescending<TransactionEntity> { it.date.trim().take(10) }.thenByDescending { it.id })
            .take(5)
    }

    val greeting = remember {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hr < 12 -> "Good morning"
            hr < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val monthShort = MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)

    val upcomingCommitments = remember(recurringSummary.items) {
        // Already sorted unpaid-first by earliest dueDateYmd in recurringMonthSummary()
        recurringSummary.items.filter { !it.isSkippedForMonth }
    }

    val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 148.dp

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen_list"),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // ============================================================
        // A. MINIMAL TOP APP BAR
        // ============================================================
        item(key = "home_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onGoToMore)
                            .testTag("home_profile_btn"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Profile and Settings",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = OutfitDisplay,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${uiState.accounts.size} ${if (uiState.accounts.size == 1) "account" else "accounts"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Compact Month Selector Pill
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
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("home_prev_month_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = "Previous month",
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = monthShort,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = onNextMonth,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("home_next_month_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Next month",
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Notification Bell with Alert Indicator
                    Box(contentAlignment = Alignment.TopEnd) {
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { showAlertsSheet = true }
                                .testTag("home_alerts_btn"),
                            shape = CircleShape,
                            color = mc.cardBackground,
                            border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.8f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (alerts.isNotEmpty()) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                                    contentDescription = "Notifications and alerts",
                                    tint = if (alerts.isNotEmpty()) MaterialTheme.colorScheme.primary else mc.mutedText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (alerts.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(2.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(mc.danger)
                            )
                        }
                    }
                }
            }
        }

        // Optional Compact Update Banner (only shown when a real GitHub update is available)
        if (uiState.updateInfo?.hasUpdate == true && !uiState.updateBannerDismissed) {
            item(key = "home_update_banner") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenUpdateSheet)
                        .testTag("home_update_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Update v${uiState.updateInfo.versionName} available",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = onDismissUpdateBanner,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss update",
                                tint = mc.mutedText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        if (dataQuality.totalIssues > 0) {
            item(key = "home_data_quality_strip") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenFinancialTools)
                        .testTag("home_data_quality_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = mc.warning.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HealthAndSafety,
                            contentDescription = null,
                            tint = mc.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${dataQuality.totalIssues} ledger quality check(s) ready to review",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open Planning & Audit Tools",
                            tint = mc.warning,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // ============================================================
        // B. MAIN BALANCE HERO
        // ============================================================
        item(key = "home_balance_hero") {
            val heroGlow = MaterialTheme.colorScheme.primary
            val heroSurface = mc.cardBackground
            val heroDeep = mc.heroDeep
            val sparkColor = if (monthNet >= 0.0) mc.income else MaterialTheme.colorScheme.primary

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(onClick = onAdjustBalances)
                    .testTag("home_balance_hero"),
                shape = RoundedCornerShape(26.dp),
                color = heroSurface,
                border = BorderStroke(1.dp, heroGlow.copy(alpha = if (mc.isDark) 0.28f else 0.20f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            if (mc.isDark) {
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(heroSurface, heroDeep),
                                        start = Offset.Zero,
                                        end = Offset(size.width, size.height)
                                    )
                                )
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(heroGlow.copy(alpha = 0.22f), Color.Transparent),
                                        center = Offset(size.width * 0.88f, size.height * 0.14f),
                                        radius = size.width * 0.65f
                                    ),
                                    center = Offset(size.width * 0.88f, size.height * 0.14f),
                                    radius = size.width * 0.65f
                                )
                            }
                        }
                        .padding(22.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "AVAILABLE BALANCE",
                                style = MoneyTextStyles.sectionOverline.copy(letterSpacing = 1.3.sp),
                                color = mc.mutedText
                            )
                            IconButton(
                                onClick = onToggleHideBalances,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(mc.surfacePill.copy(alpha = 0.7f))
                                    .testTag("home_hide_balance_btn")
                            ) {
                                Icon(
                                    imageVector = if (uiState.hideBalances) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (uiState.hideBalances) "Show balances" else "Hide balances",
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AdaptiveMoneyText(
                            amount = totalLiquid,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            style = MoneyTextStyles.heroWhole.copy(
                                fontSize = 36.sp,
                                lineHeight = 40.sp,
                                letterSpacing = (-1.1).sp
                            ),
                            color = if (totalLiquid < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface,
                            compactThreshold = 10_000_000.0,
                            labelForDialog = "Available Liquid Balance",
                            minFontSize = 20.sp,
                            enableExactDialog = false,
                            modifier = Modifier.testTag("home_available_balance")
                        )

                        // Bank & Cash Breakdown Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_bank_balance"),
                                shape = RoundedCornerShape(16.dp),
                                color = mc.surfacePill.copy(alpha = if (mc.isDark) 0.72f else 0.85f),
                                border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.75f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AccountBalance,
                                            contentDescription = "Bank balance",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (bankCashSplit.bankCount > 1) "Bank (${bankCashSplit.bankCount})" else "Bank",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.mutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        AdaptiveMoneyText(
                                            amount = bankCashSplit.bankTotal,
                                            currency = uiState.currency,
                                            hideBalances = uiState.hideBalances,
                                            style = MoneyTextStyles.rowAmount.copy(
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (bankCashSplit.bankTotal < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface,
                                            compactThreshold = 100_000.0,
                                            labelForDialog = "Bank Balance"
                                        )
                                    }
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_cash_balance"),
                                shape = RoundedCornerShape(16.dp),
                                color = mc.surfacePill.copy(alpha = if (mc.isDark) 0.72f else 0.85f),
                                border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.75f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(mc.income.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Payments,
                                            contentDescription = "Cash balance",
                                            tint = mc.income,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (bankCashSplit.cashCount > 1) "Cash (${bankCashSplit.cashCount})" else "Cash",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.mutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        AdaptiveMoneyText(
                                            amount = bankCashSplit.cashTotal,
                                            currency = uiState.currency,
                                            hideBalances = uiState.hideBalances,
                                            style = MoneyTextStyles.rowAmount.copy(
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (bankCashSplit.cashTotal < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface,
                                            compactThreshold = 100_000.0,
                                            labelForDialog = "Cash Balance"
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Monthly net comparison pill
                                Surface(
                                    shape = CircleShape,
                                    color = (if (monthNet >= 0.0) mc.income else mc.danger).copy(alpha = 0.15f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (monthNet >= 0.0) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast,
                                            contentDescription = null,
                                            tint = if (monthNet >= 0.0) mc.income else mc.danger,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = (if (monthNet >= 0.0) "+" else "−") +
                                                MoneyUtils.displayMoney(abs(monthNet), uiState.currency, uiState.hideBalances, compact = true) +
                                                " net in $monthShort",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = if (monthNet >= 0.0) mc.income else mc.danger,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (recurringSummary.upcomingAmount > 0.01) {
                                    Text(
                                        text = "After dues: ${MoneyUtils.displayMoney(recurringSummary.inHandAfterRecurring, uiState.currency, uiState.hideBalances, compact = true)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = mc.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Text(
                                        text = "Tap to reconcile bank & cash",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Real 7-point Balance Trend Sparkline
                            FintechSparkline(
                                points = balanceSparklinePoints,
                                lineColor = sparkColor,
                                modifier = Modifier
                                    .width(96.dp)
                                    .height(42.dp)
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // C. SINGLE COMPACT HORIZONTAL INCOME & EXPENSES ROW
        // ============================================================
        item(key = "home_income_expense_row") {
            FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactFlowHalf(
                        label = "Income",
                        amount = monthIncome,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        subtitle = "$monthIncomeCount ${if (monthIncomeCount == 1) "credit" else "credits"}",
                        icon = Icons.Rounded.ArrowDownward,
                        accentColor = mc.income,
                        onClick = { cashflowSheetDirection = CashflowSheetKind.INCOMING },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_income_card")
                    )
                    VerticalDivider(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 12.dp),
                        thickness = 0.8.dp,
                        color = mc.dividerLine.copy(alpha = 0.7f)
                    )
                    CompactFlowHalf(
                        label = "Expenses",
                        amount = monthExpense,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        subtitle = "$monthExpenseCount ${if (monthExpenseCount == 1) "debit" else "debits"}",
                        icon = Icons.Rounded.ArrowUpward,
                        accentColor = mc.danger,
                        onClick = { cashflowSheetDirection = CashflowSheetKind.OUTGOING },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_expense_card")
                    )
                }
            }
        }

        // ============================================================
        // D. CLEAN 4-COLUMN QUICK ACTION ROW (ZERO CLIPPING)
        // ============================================================
        item(key = "home_quick_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HomeQuickActionTile(
                    icon = Icons.Rounded.RemoveCircleOutline,
                    label = "Expense",
                    tint = mc.danger,
                    onClick = { onQuickAdd(AddSheetMode.EXPENSE, null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_expense")
                )
                HomeQuickActionTile(
                    icon = Icons.Rounded.AddCircleOutline,
                    label = "Income",
                    tint = mc.income,
                    onClick = { onQuickAdd(AddSheetMode.INCOME, null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_income")
                )
                HomeQuickActionTile(
                    icon = Icons.Rounded.SwapHoriz,
                    label = "Transfer",
                    tint = mc.transfer,
                    onClick = { onQuickAdd(AddSheetMode.TRANSFER, null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_transfer")
                )
                HomeQuickActionTile(
                    icon = Icons.Rounded.EventRepeat,
                    label = "Recurring",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onAddRecurring,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_recurring")
                )
            }
        }

        // ============================================================
        // E. MONTHLY SPENDING PROGRESS MODULE
        // ============================================================
        item(key = "home_monthly_spending") {
            val budget = uiState.prefs.monthlyBudget
            val hasBudget = budget > 0.0
            val ratio = if (hasBudget) (monthExpense / budget).toFloat() else 0f
            val remaining = if (hasBudget) MoneyUtils.subMoney(budget, monthExpense) else 0.0
            val barColor = when {
                !hasBudget -> MaterialTheme.colorScheme.primary
                ratio >= 1f -> mc.danger
                ratio >= 0.8f -> mc.warning
                else -> mc.income
            }

            FintechCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onEditBudget)
                    .testTag("home_monthly_budget_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Monthly Spending",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (hasBudget) {
                                if (remaining >= 0.0) "${MoneyUtils.displayMoney(remaining, uiState.currency, uiState.hideBalances)} left of ${MoneyUtils.displayMoney(budget, uiState.currency, uiState.hideBalances)}"
                                else "Over budget by ${MoneyUtils.displayMoney(abs(remaining), uiState.currency, uiState.hideBalances)}"
                            } else {
                                "Tap to set a monthly spending cap"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = if (hasBudget && remaining < 0.0) mc.danger else mc.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = barColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (hasBudget) "${(ratio * 100f).roundToInt()}%" else "Set cap",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = barColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                AnimatedProgressBar(
                    fraction = if (hasBudget) ratio.coerceIn(0f, 1f) else 0f,
                    color = barColor,
                    height = 9.dp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Spent ${MoneyUtils.displayMoney(monthExpense, uiState.currency, uiState.hideBalances)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (hasBudget) "Limit ${MoneyUtils.displayMoney(budget, uiState.currency, uiState.hideBalances)}" else "No limit",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = mc.mutedText
                    )
                }
            }
        }

        // ============================================================
        // F. UPCOMING COMMITMENTS (HORIZONTAL SCROLLING ROW)
        // ============================================================
        item(key = "home_commitments_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = "Upcoming Commitments",
                    subtitle = if (upcomingCommitments.isEmpty()) {
                        "Bills, EMIs, cards & insurance renewals"
                    } else {
                        "${MoneyUtils.displayMoney(recurringSummary.upcomingAmount, uiState.currency, uiState.hideBalances)} left · ${recurringSummary.postedCount}/${recurringSummary.items.size} paid"
                    },
                    actionLabel = if (upcomingCommitments.isEmpty()) "+ Add" else "View all",
                    onAction = {
                        if (upcomingCommitments.isEmpty()) onAddRecurring()
                        else showAllCommitmentsSheet = true
                    }
                )

                if (upcomingCommitments.isEmpty()) {
                    FintechCard(
                        contentPadding = 16.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(onClick = onAddRecurring)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EventRepeat,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Track rent, SIPs, EMIs & renewals",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Get reminders and confirm payments in one tap",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mc.mutedText
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = mc.mutedText
                            )
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_commitments_row")
                    ) {
                        items(upcomingCommitments, key = { it.key }) { item ->
                            CommitmentHorizontalCard(
                                item = item,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                onPrimaryAction = {
                                    when (item.source) {
                                        RecurringItemSource.MANUAL -> item.entity?.let {
                                            if (item.isPostedForMonth) onEditRecurring(it) else onConfirmRecurring(it)
                                        }
                                        RecurringItemSource.LOAN_EMI -> item.loan?.let(onPayLoan)
                                        RecurringItemSource.CREDIT_CARD -> item.card?.let(onPayCard)
                                        RecurringItemSource.INSURANCE -> item.insurance?.let(onPayInsurance)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // G. FINANCIAL INSIGHT (CONCISE 2-LINE WRAPPED MODULE)
        // ============================================================
        item(key = "home_insight_section") {
            val topInsight = remember(periodSummary, monthItems, prevMonthItems, uiState.prefs.monthlyBudget, uiState.currency, uiState.hideBalances) {
                FinancialAnalyticsEngine.generatePeriodInsights(
                    summary = periodSummary,
                    periodTransactions = monthItems,
                    previousTransactions = prevMonthItems,
                    monthlyBudget = uiState.prefs.monthlyBudget,
                    currency = uiState.currency,
                    hideBalances = uiState.hideBalances
                ).firstOrNull()
            }
            val topSharePct = if (monthExpense > 0.0 && topCategory != null) {
                ((topCategory.value / monthExpense) * 100.0).roundToInt()
            } else 0

            FintechCard(
                contentPadding = 0.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onGoToReports)
                    .testTag("home_insight_card")
            ) {
                FintechSettingsRow(
                    icon = Icons.Rounded.AutoGraph,
                    iconTint = if (topInsight?.isWarning == true) mc.danger else MaterialTheme.colorScheme.primary,
                    title = if (topCategory != null) {
                        "Top spend: ${topCategory.key} ($topSharePct%)"
                    } else {
                        "Financial Insights"
                    },
                    subtitle = topInsight?.message ?: "Explore category breakdown, trends & net worth",
                    titleMaxLines = 2,
                    subtitleMaxLines = 2,
                    showChevron = true,
                    onClick = onGoToReports
                )
            }
        }

        // ============================================================
        // H. RECENT TRANSACTIONS (LATEST 5 ONLY, HAIRLINE-SEPARATED)
        // ============================================================
        item(key = "home_recent_transactions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = "Recent Transactions",
                    actionLabel = "View all",
                    onAction = onGoToTransactions
                )

                if (latestFive.isEmpty()) {
                    FintechCard {
                        EmptyStateBox(
                            icon = Icons.Rounded.ReceiptLong,
                            title = "No transactions yet",
                            subtitle = "Tap + or Expense above to record your first entry."
                        )
                    }
                } else {
                    FintechCard(
                        contentPadding = 0.dp,
                        modifier = Modifier.testTag("home_recent_tx_card")
                    ) {
                        latestFive.forEachIndexed { idx, tx ->
                            if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                            HomeTransactionRow(
                                tx = tx,
                                uiState = uiState,
                                onClick = { onEditTransaction(tx) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Interactive Income / Expense Drill-Down Bottom Sheet
    cashflowSheetDirection?.let { direction ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { cashflowSheetDirection = null },
            sheetState = sheetState,
            containerColor = mc.cardBackground
        ) {
            CashflowTransactionsSheetContent(
                kind = direction,
                uiState = uiState,
                onEditTransaction = { tx ->
                    cashflowSheetDirection = null
                    onEditTransaction(tx)
                },
                onDeleteTransaction = onDeleteTransaction,
                onQuickAdd = { mode ->
                    cashflowSheetDirection = null
                    onQuickAdd(mode, null)
                },
                onClose = { cashflowSheetDirection = null }
            )
        }
    }

    // Notifications & Alerts Bottom Sheet
    if (showAlertsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAlertsSheet = false },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Notifications & Alerts",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (alerts.isEmpty()) {
                    EmptyStateBox(
                        icon = Icons.Rounded.NotificationsNone,
                        title = "You're all caught up",
                        subtitle = "Budget warnings, EMI reminders, and card due dates will appear here."
                    )
                } else {
                    alerts.forEach { AlertBanner(it) }
                }
            }
        }
    }

    // All Commitments Bottom Sheet (keeps Home uncluttered while preserving full recurring management)
    if (showAllCommitmentsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAllCommitmentsSheet = false },
            sheetState = sheetState,
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Monthly Commitments",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Total ${MoneyUtils.displayMoney(recurringSummary.totalRecurring, uiState.currency, uiState.hideBalances)} · ${MoneyUtils.displayMoney(recurringSummary.upcomingAmount, uiState.currency, uiState.hideBalances)} remaining",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = mc.mutedText
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            showAllCommitmentsSheet = false
                            onAddRecurring()
                        },
                        shape = CircleShape
                    ) {
                        Text("+ Add", fontWeight = FontWeight.Bold)
                    }
                }

                FintechCard(contentPadding = 0.dp) {
                    recurringSummary.items.forEachIndexed { idx, item ->
                        if (idx > 0) FintechHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showAllCommitmentsSheet = false
                                    when (item.source) {
                                        RecurringItemSource.MANUAL -> item.entity?.let(onEditRecurring)
                                        RecurringItemSource.LOAN_EMI -> item.loan?.let(onPayLoan)
                                        RecurringItemSource.CREDIT_CARD -> item.card?.let(onPayCard)
                                        RecurringItemSource.INSURANCE -> item.insurance?.let(onPayInsurance)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val badgeTint = when (item.source) {
                                RecurringItemSource.MANUAL -> MaterialTheme.colorScheme.primary
                                RecurringItemSource.LOAN_EMI -> mc.warning
                                RecurringItemSource.CREDIT_CARD -> mc.danger
                                RecurringItemSource.INSURANCE -> mc.income
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(badgeTint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (item.source) {
                                        RecurringItemSource.MANUAL -> Icons.Rounded.EventRepeat
                                        RecurringItemSource.LOAN_EMI -> Icons.Rounded.AccountBalance
                                        RecurringItemSource.CREDIT_CARD -> Icons.Rounded.CreditCard
                                        RecurringItemSource.INSURANCE -> Icons.Rounded.VerifiedUser
                                    },
                                    contentDescription = null,
                                    tint = badgeTint,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.dueLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isPendingConfirmation) mc.warning else mc.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = MoneyUtils.displayMoney(item.amount, uiState.currency, uiState.hideBalances),
                                    style = MoneyTextStyles.rowAmount
                                )
                                if (item.isSkippedForMonth && item.entity != null) {
                                    Text(
                                        text = "Restore",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { onUnskipRecurring(item.entity.id) }
                                    )
                                } else if (!item.isPostedForMonth) {
                                    Text(
                                        text = if (item.source == RecurringItemSource.MANUAL) "Confirm" else "Pay",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable {
                                            showAllCommitmentsSheet = false
                                            when (item.source) {
                                                RecurringItemSource.MANUAL -> item.entity?.let(onConfirmRecurring)
                                                RecurringItemSource.LOAN_EMI -> item.loan?.let(onPayLoan)
                                                RecurringItemSource.CREDIT_CARD -> item.card?.let(onPayCard)
                                                RecurringItemSource.INSURANCE -> item.insurance?.let(onPayInsurance)
                                            }
                                        }
                                    )
                                } else {
                                    Text(
                                        text = "Paid",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = mc.income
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
private fun CompactFlowHalf(
    label: String,
    amount: Double,
    currency: String,
    hideBalances: Boolean,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accentColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = mc.mutedText,
                maxLines = 1
            )
            AdaptiveMoneyText(
                amount = amount,
                currency = currency,
                hideBalances = hideBalances,
                style = MoneyTextStyles.metricTileAmount.copy(fontSize = 16.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                compactThreshold = 100_000.0,
                labelForDialog = "Monthly $label",
                enableExactDialog = false
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = mc.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeQuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var labelFontSize by remember(label) { mutableStateOf(11.5.sp) }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp),
            color = mc.cardBackground,
            border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.78f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = labelFontSize,
                letterSpacing = (-0.2).sp
            ),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            onTextLayout = { res ->
                if (res.didOverflowWidth && labelFontSize.value > 9.5f) {
                    labelFontSize = (labelFontSize.value - 0.8f).coerceAtLeast(9.5f).sp
                }
            }
        )
    }
}

@Composable
private fun CommitmentHorizontalCard(
    item: RecurringItemStatus,
    currency: String,
    hideBalances: Boolean,
    onPrimaryAction: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val statusColor = when {
        item.isPostedForMonth -> mc.income
        item.isPendingConfirmation -> mc.warning
        item.isDueSoon -> mc.danger
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier
            .width(166.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPrimaryAction)
            .testTag("home_commitment_${item.key}"),
        shape = RoundedCornerShape(20.dp),
        color = mc.cardBackground,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPendingConfirmation) mc.warning.copy(alpha = 0.55f) else mc.dividerLine.copy(alpha = 0.72f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val explicitDate = if (item.dueDateYmd.isNotBlank()) MoneyUtils.formatDisplayDate(item.dueDateYmd) else "Day ${item.dayOfMonth}"
                Surface(
                    shape = CircleShape,
                    color = statusColor.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = if (item.isPostedForMonth) "Paid" else explicitDate,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Icon(
                    imageVector = when (item.source) {
                        RecurringItemSource.MANUAL -> Icons.Rounded.EventRepeat
                        RecurringItemSource.LOAN_EMI -> Icons.Rounded.AccountBalance
                        RecurringItemSource.CREDIT_CARD -> Icons.Rounded.CreditCard
                        RecurringItemSource.INSURANCE -> Icons.Rounded.VerifiedUser
                    },
                    contentDescription = null,
                    tint = mc.mutedText,
                    modifier = Modifier.size(16.dp)
                )
            }

            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = MoneyUtils.displayMoney(item.amount, currency, hideBalances, compact = abs(item.amount) >= 100000),
                style = MoneyTextStyles.rowAmount.copy(fontSize = 16.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = item.dueLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (item.isPendingConfirmation) FontWeight.Bold else FontWeight.Medium,
                color = if (item.isPendingConfirmation) mc.warning else mc.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeTransactionRow(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    onClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val cat = uiState.categoryInfo(tx.category)
    val catColor = parseHexColor(cat.colorHex)
    val pmName = uiState.paymentModeName(tx.paymentMode)
    val subtitle = buildString {
        append(tx.category)
        if (pmName.isNotBlank()) append(" · $pmName")
        append(" · ${MoneyUtils.friendlyDateHeader(tx.date.trim().take(10))}")
    }
    val amountColor = if (tx.isIncome) mc.income else MaterialTheme.colorScheme.onSurface
    val amountText = if (uiState.hideBalances) {
        "${uiState.currency}••••"
    } else {
        (if (tx.isIncome) "+" else "−") + MoneyUtils.formatMoney(tx.amount, uiState.currency)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("home_tx_${tx.id}"),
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
    }
}
