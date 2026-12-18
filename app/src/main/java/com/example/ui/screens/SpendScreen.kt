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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.HealthTrafficLight
import com.example.domain.MoneyUtils
import com.example.domain.TransactionKind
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
    onOpenFinancialHealth: () -> Unit = onOpenFinancialTools,
    onOpenHowNumbersCalculated: () -> Unit = {},
    onReclassifyTransaction: (TransactionEntity, TransactionKind) -> Unit = { _, _ -> },
    onConfirmAutoClassification: (TransactionEntity, TransactionKind) -> Unit = onReclassifyTransaction,
    onLinkTransactionToLoan: (TransactionEntity, LoanEntity, Boolean) -> Unit = { _, _, _ -> },
    onLinkTransactionToCard: (TransactionEntity, CreditCardEntity, Boolean) -> Unit = { _, _, _ -> },
    onEnterEmiInterest: (TransactionEntity, Double) -> Unit = { _, _ -> },
    onEstimateEmiInterest: (TransactionEntity, LoanEntity?) -> Unit = { _, _ -> },
    onOpenMatchingTransactions: ((Set<Long>) -> Unit)? = null,
    onAddAsset: () -> Unit = onGoToAccounts,
    openCommitmentsTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var cashflowSheetDirection by remember { mutableStateOf<CashflowSheetKind?>(null) }
    var showAlertsSheet by remember { mutableStateOf(false) }
    var showAllCommitmentsSheet by remember { mutableStateOf(false) }
    var showNeedsReviewInbox by remember { mutableStateOf(false) }
    var showAskDataSheet by remember { mutableStateOf(false) }
    var pendingChangeTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingLinkLoanTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingLinkCardTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingInterestTx by remember { mutableStateOf<TransactionEntity?>(null) }

    val needsReviewItems = remember(uiState.transactions, uiState.loans, uiState.cards) {
        uiState.transactions
            .distinctBy { it.id }
            .filter { tx ->
                if (tx.isIncome) return@filter false
                val info = FinancialAnalyticsEngine.inspectClassification(tx, uiState.loans, uiState.cards)
                info.isAutoSuggested ||
                    (info.needsLoanLink && uiState.loans.isNotEmpty()) ||
                    (info.needsCardLink && uiState.cards.isNotEmpty()) ||
                    (info.kind == TransactionKind.LOAN_EMI_REPAYMENT && !FinancialAnalyticsEngine.hasStoredEmiSplit(tx))
            }
            .sortedWith(compareByDescending<TransactionEntity> { it.date.trim().take(10) }.thenByDescending { it.id })
    }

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

    val topCategory = remember(uiState.transactions, periodSummary, uiState.viewYear, uiState.viewMonth) {
        val startYmd = MoneyUtils.formatYmd(uiState.viewYear, uiState.viewMonth, 1)
        val endYmd = MoneyUtils.formatYmd(uiState.viewYear, uiState.viewMonth, MoneyUtils.daysInMonth(uiState.viewYear, uiState.viewMonth))
        FinancialAnalyticsEngine.computeTopSpendingCategory(
            transactions = uiState.transactions,
            startYmd = startYmd,
            endYmd = endYmd,
            summary = periodSummary
        )
    }

    val latestFive = remember(uiState.transactions) {
        uiState.transactions
            .distinctBy { it.id }
            .sortedWith(compareByDescending<TransactionEntity> { it.date.trim().take(10) }.thenByDescending { it.id })
            .take(5)
    }

    val greetingRes = remember {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hr < 12 -> R.string.greeting_morning
            hr < 17 -> R.string.greeting_afternoon
            else -> R.string.greeting_evening
        }
    }
    val greeting = stringResource(greetingRes)
    val monthShort = MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)

    // Phase 4: show ONLY unpaid commitments on Home, soonest first
    val upcomingCommitments = remember(recurringSummary.items) {
        recurringSummary.items.filter { !it.isPostedForMonth && !it.isSkippedForMonth }
    }

    val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTabletWidth = maxWidth >= 680.dp

        LazyColumn(
            state = listState,
            modifier = Modifier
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
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onGoToMore)
                            .testTag("home_profile_btn"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = stringResource(R.string.cd_profile_settings),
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
                            text = stringResource(
                                if (uiState.accounts.size == 1) R.string.accounts_count_one else R.string.accounts_count_many,
                                uiState.accounts.size
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Compact Month Selector Pill (48dp touch targets)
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
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_prev_month_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = stringResource(R.string.cd_prev_month),
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = monthShort,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = onNextMonth,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_next_month_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = stringResource(R.string.cd_next_month),
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Notification Bell with Alert Indicator (48dp touch target)
                    Box(contentAlignment = Alignment.TopEnd) {
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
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
                                    contentDescription = stringResource(R.string.cd_notifications_alerts),
                                    tint = if (alerts.isNotEmpty()) MaterialTheme.colorScheme.primary else mc.mutedText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (alerts.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(mc.danger)
                            )
                        }
                    }

                    // On-device Ask Your Data button (48dp touch target)
                    Surface(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { showAskDataSheet = true }
                            .testTag("home_ask_data_btn"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.cd_ask_your_data),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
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
                                contentDescription = "App update available",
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
                            onClick = onDismissUpdateBanner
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
                            contentDescription = "Review data quality",
                            tint = mc.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.home_data_quality_ready, dataQuality.totalIssues),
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

        if (needsReviewItems.isNotEmpty()) {
            item(key = "home_needs_review_strip") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showNeedsReviewInbox = true }
                        .testTag("home_needs_review_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FactCheck,
                            contentDescription = stringResource(R.string.home_needs_review_inbox),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(
                                if (needsReviewItems.size == 1) R.string.home_needs_review_one else R.string.home_needs_review_many,
                                needsReviewItems.size
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.home_needs_review_inbox),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // ============================================================
        // B. MAIN BALANCE HERO (SIDE-BY-SIDE WITH INCOME/EXPENSES ON TABLETS)
        // ============================================================
        item(key = "home_balance_hero") {
            val heroGlow = MaterialTheme.colorScheme.primary
            val heroSurface = mc.cardBackground
            val heroDeep = mc.heroDeep
            val useHeroCompact = abs(totalLiquid) >= 1_000_000.0

            val balanceHeroCard: @Composable (Modifier) -> Unit = { cardModifier ->
                FintechCard(
                    contentPadding = 0.dp,
                    cornerRadius = 20.dp,
                    borderColor = heroGlow.copy(alpha = if (mc.isDark) 0.28f else 0.20f),
                    modifier = cardModifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onAdjustBalances)
                        .testTag("home_balance_hero")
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
                                        colors = listOf(heroGlow.copy(alpha = 0.20f), Color.Transparent),
                                        center = Offset(size.width * 0.88f, size.height * 0.14f),
                                        radius = size.width * 0.65f
                                    ),
                                    center = Offset(size.width * 0.88f, size.height * 0.14f),
                                    radius = size.width * 0.65f
                                )
                            }
                        }
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.home_available_balance),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = mc.mutedText
                            )
                            IconButton(
                                onClick = onToggleHideBalances,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_hide_balance_btn")
                            ) {
                                Icon(
                                    imageVector = if (uiState.hideBalances) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = stringResource(if (uiState.hideBalances) R.string.cd_show_balances else R.string.cd_hide_balances),
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(20.dp)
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
                            forceCompact = useHeroCompact,
                            compactThreshold = 1_000_000.0,
                            labelForDialog = stringResource(R.string.home_available_balance),
                            minFontSize = 20.sp,
                            enableExactDialog = true,
                            modifier = Modifier.testTag("home_available_balance")
                        )

                        // Single clear summary line under balance + savings rate trust indicator
                        val savingsTrust = remember(periodSummary) {
                            FinancialAnalyticsEngine.formatSavingsRateTrust(periodSummary)
                        }
                        val showHeroSavingsPill = savingsTrust.isAmberWarning ||
                            (periodSummary.totalCount > 0 && periodSummary.savingsRatePercent != null && !savingsTrust.isDeficit)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (monthNet >= 0.0) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast,
                                        contentDescription = if (monthNet >= 0.0) "Monthly surplus" else "Monthly deficit",
                                        tint = if (monthNet >= 0.0) mc.income else mc.danger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    val netSign = if (monthNet >= 0.0) "+" else "−"
                                    val netFormatted = MoneyUtils.displayMoney(
                                        abs(monthNet),
                                        uiState.currency,
                                        uiState.hideBalances,
                                        compact = useHeroCompact
                                    )
                                    Text(
                                        text = stringResource(R.string.home_net_in_month, monthShort, "$netSign$netFormatted"),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (monthNet >= 0.0) mc.income else mc.danger,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (showHeroSavingsPill) {
                                    val pct = periodSummary.savingsRatePercent?.roundToInt()
                                    val pillColor = when {
                                        savingsTrust.isAmberWarning -> mc.warning
                                        pct != null && pct >= 20 -> mc.income
                                        else -> mc.warning
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = pillColor.copy(alpha = 0.16f),
                                        modifier = Modifier.testTag("home_savings_rate_badge")
                                    ) {
                                        Text(
                                            text = savingsTrust.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = pillColor,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            if (savingsTrust.note != null) {
                                Text(
                                    text = savingsTrust.note,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = mc.warning,
                                    modifier = Modifier.testTag("home_missing_interest_note")
                                )
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = mc.dividerLine.copy(alpha = 0.65f)
                        )

                        // Flat Bank & Cash split row (no nested cards inside hero)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp)
                                    .testTag("home_bank_balance"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalance,
                                    contentDescription = "Bank balance",
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val bankLabel = stringResource(R.string.label_bank)
                                    Text(
                                        text = if (bankCashSplit.bankCount > 1) "$bankLabel (${bankCashSplit.bankCount})" else bankLabel,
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
                                        forceCompact = useHeroCompact,
                                        compactThreshold = 1_000_000.0,
                                        labelForDialog = stringResource(R.string.label_bank)
                                    )
                                }
                            }

                            VerticalDivider(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(vertical = 2.dp),
                                thickness = 0.75.dp,
                                color = mc.dividerLine.copy(alpha = 0.65f)
                            )

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 12.dp)
                                    .testTag("home_cash_balance"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Payments,
                                    contentDescription = stringResource(R.string.label_cash),
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val cashLabel = stringResource(R.string.label_cash)
                                    Text(
                                        text = if (bankCashSplit.cashCount > 1) "$cashLabel (${bankCashSplit.cashCount})" else cashLabel,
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
                                        forceCompact = useHeroCompact,
                                        compactThreshold = 1_000_000.0,
                                        labelForDialog = stringResource(R.string.label_cash)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = mc.dividerLine.copy(alpha = 0.65f)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onGoToAccounts)
                                .testTag("home_net_worth_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_net_worth),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = mc.mutedText
                            )
                            AdaptiveMoneyText(
                                amount = uiState.netWorthBreakdown.netWorth,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                style = MoneyTextStyles.rowAmount.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (uiState.netWorthBreakdown.netWorth < 0.0) mc.danger else mc.income,
                                forceCompact = useHeroCompact,
                                compactThreshold = 10_000_000.0,
                                labelForDialog = stringResource(R.string.label_net_worth)
                            )
                        }
                    }
                }
                }
            }

            if (isTabletWidth) {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("home_tablet_hero_row"),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    balanceHeroCard(Modifier.weight(1.15f))
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp, modifier = Modifier.weight(0.85f)) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CompactFlowHalf(
                                label = stringResource(R.string.kpi_income),
                                amount = monthIncome,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                subtitle = "$monthIncomeCount ${if (monthIncomeCount == 1) "credit" else "credits"}",
                                icon = Icons.Rounded.ArrowDownward,
                                accentColor = mc.income,
                                onClick = { cashflowSheetDirection = CashflowSheetKind.INCOMING },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_income_card")
                            )
                            FintechHairlineDivider(horizontalInset = 12.dp)
                            CompactFlowHalf(
                                label = stringResource(R.string.kpi_expenses),
                                amount = monthExpense,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                subtitle = "$monthExpenseCount ${if (monthExpenseCount == 1) "debit" else "debits"}",
                                icon = Icons.Rounded.ArrowUpward,
                                accentColor = mc.danger,
                                onClick = { cashflowSheetDirection = CashflowSheetKind.OUTGOING },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_expense_card")
                            )
                        }
                    }
                }
            } else {
                balanceHeroCard(Modifier.fillMaxWidth())
            }
        }

        if (FinancialAnalyticsEngine.shouldPromptMissingAssets(
                assets = uiState.assets,
                loans = uiState.loans,
                vaultAssets = uiState.vaultAssets,
                vaultInvestments = uiState.vaultInvestments
            )
        ) {
            item(key = "home_missing_assets_prompt") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onAddAsset)
                        .testTag("home_missing_assets_prompt"),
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
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = stringResource(R.string.home_add_assets_prompt),
                            tint = mc.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.home_add_assets_prompt),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.home_add_assets_prompt),
                            tint = mc.warning,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // ============================================================
        // C. SINGLE COMPACT HORIZONTAL INCOME & EXPENSES ROW (PHONES)
        // ============================================================
        if (!isTabletWidth) {
            item(key = "home_income_expense_row") {
                FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactFlowHalf(
                            label = stringResource(R.string.kpi_income),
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
                            label = stringResource(R.string.kpi_expenses),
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
                    label = stringResource(R.string.quick_expense),
                    tint = mc.danger,
                    onClick = { onQuickAdd(AddSheetMode.EXPENSE, null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_expense")
                )
                HomeQuickActionTile(
                    icon = Icons.Rounded.AddCircleOutline,
                    label = stringResource(R.string.quick_income),
                    tint = mc.income,
                    onClick = { onQuickAdd(AddSheetMode.INCOME, null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_income")
                )
                HomeQuickActionTile(
                    icon = Icons.Rounded.SwapHoriz,
                    label = stringResource(R.string.quick_transfer),
                    tint = mc.transfer,
                    onClick = { onQuickAdd(AddSheetMode.TRANSFER, null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_transfer")
                )
                HomeQuickActionTile(
                    icon = Icons.Rounded.EventRepeat,
                    label = stringResource(R.string.quick_recurring),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onAddRecurring,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_action_recurring")
                )
            }
        }

        // ============================================================
        // E. MONTHLY SPENDING PROGRESS MODULE (COMPACT ROW WHEN NO CAP)
        // ============================================================
        item(key = "home_monthly_spending") {
            val budget = uiState.prefs.monthlyBudget
            val hasBudget = budget > 0.0
            val overallPace = remember(budget, monthExpense, uiState.viewYear, uiState.viewMonth) {
                com.example.domain.BudgetPlannerEngine.evaluateOverallMonthPace(
                    monthlyBudget = budget,
                    monthConsumptionSpent = monthExpense,
                    year = uiState.viewYear,
                    monthZeroBased = uiState.viewMonth
                )
            }
            val ratio = if (hasBudget) (monthExpense / budget).toFloat() else 0f
            val remaining = overallPace.remaining
            val barColor = when {
                !hasBudget -> MaterialTheme.colorScheme.primary
                ratio >= 1f -> mc.danger
                ratio >= 0.8f -> mc.warning
                else -> mc.income
            }

            if (!hasBudget) {
                FintechCard(
                    contentPadding = 14.dp,
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onEditBudget)
                        .testTag("home_monthly_budget_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Spent ${MoneyUtils.displayMoney(monthExpense, uiState.currency, uiState.hideBalances)} · Set a cap",
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (overallPace.isProjectionEstimate) {
                                Text(
                                    text = "Projected month-end (Est.): ${MoneyUtils.displayMoney(overallPace.projectedMonthEnd, uiState.currency, uiState.hideBalances)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = mc.mutedText
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Set a monthly spending cap",
                            tint = mc.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                FintechCard(
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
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
                                text = stringResource(R.string.home_monthly_spending),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (remaining >= 0.0) {
                                    "${MoneyUtils.displayMoney(remaining, uiState.currency, uiState.hideBalances)} left of ${MoneyUtils.displayMoney(budget, uiState.currency, uiState.hideBalances)}"
                                } else {
                                    "Over budget by ${MoneyUtils.displayMoney(abs(remaining), uiState.currency, uiState.hideBalances)}"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = if (remaining < 0.0) mc.danger else mc.mutedText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = barColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${(ratio * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = barColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    AnimatedProgressBar(
                        fraction = ratio.coerceIn(0f, 1f),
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
                            text = "Limit ${MoneyUtils.displayMoney(budget, uiState.currency, uiState.hideBalances)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = mc.mutedText
                        )
                    }
                    if (overallPace.isProjectionEstimate) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val projColor = if (overallPace.projectedMonthEnd > budget) mc.warning else mc.mutedText
                        Text(
                            text = "Projected month-end (Est.): ${MoneyUtils.displayMoney(overallPace.projectedMonthEnd, uiState.currency, uiState.hideBalances)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (overallPace.projectedMonthEnd > budget) FontWeight.SemiBold else FontWeight.Normal,
                            color = projColor
                        )
                    }
                }
            }
        }

        // ============================================================
        // F. UPCOMING COMMITMENTS (UNPAID ONLY, OR ONE-LINE ALL PAID)
        // ============================================================
        item(key = "home_commitments_section") {
            val allPaidThisMonth = upcomingCommitments.isEmpty() && recurringSummary.postedCount > 0
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = stringResource(R.string.home_upcoming_commitments),
                    subtitle = when {
                        allPaidThisMonth -> null
                        upcomingCommitments.isEmpty() -> "Bills, EMIs, cards & insurance renewals"
                        else -> "${MoneyUtils.displayMoney(recurringSummary.upcomingAmount, uiState.currency, uiState.hideBalances)} left · ${upcomingCommitments.size} due"
                    },
                    actionLabel = if (recurringSummary.items.isEmpty()) "+ ${stringResource(R.string.action_add)}" else stringResource(R.string.action_view_all),
                    onAction = {
                        if (recurringSummary.items.isEmpty()) onAddRecurring()
                        else showAllCommitmentsSheet = true
                    }
                )

                when {
                    allPaidThisMonth -> {
                        FintechCard(
                            contentPadding = 14.dp,
                            cornerRadius = 20.dp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { showAllCommitmentsSheet = true }
                                .testTag("home_commitments_all_paid")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 32.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "All commitments paid",
                                    tint = mc.income,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "All ${recurringSummary.postedCount} paid this month",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "View all commitments",
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    upcomingCommitments.isEmpty() -> {
                        FintechCard(
                            contentPadding = 16.dp,
                            cornerRadius = 20.dp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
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
                                        contentDescription = "Add recurring payment",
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
                                        text = "Get reminders and mark payments as paid in one tap",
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
                    }
                    else -> {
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
                                            RecurringItemSource.MANUAL -> item.entity?.let(onConfirmRecurring)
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
            val topSharePct = topCategory?.sharePct?.roundToInt()?.coerceIn(0, 100) ?: 0

            FintechCard(
                contentPadding = 0.dp,
                cornerRadius = 20.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onGoToReports)
                    .testTag("home_insight_card")
            ) {
                FintechSettingsRow(
                    icon = Icons.Rounded.AutoGraph,
                    iconTint = if (topInsight?.isWarning == true) mc.danger else MaterialTheme.colorScheme.primary,
                    title = if (topCategory != null) {
                        "Top spend: ${topCategory.category} ($topSharePct%)"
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
        // G2. COMPACT FINANCIAL HEALTH TRAFFIC LIGHT CARD + HELP LINK
        // ============================================================
        item(key = "home_financial_health_section") {
            val healthDashboard = remember(
                periodSummary, uiState.accounts, uiState.loans, uiState.cards, uiState.insurances,
                uiState.transactions, uiState.recurring, uiState.prefs.skippedRecurringKeys,
                uiState.viewYear, uiState.viewMonth, uiState.currency, dataQuality
            ) {
                FinancialAnalyticsEngine.computeFinancialHealthDashboard(
                    summary = periodSummary,
                    accounts = uiState.accounts,
                    loans = uiState.loans,
                    cards = uiState.cards,
                    insurances = uiState.insurances,
                    transactions = uiState.transactions,
                    dataQuality = dataQuality,
                    recurring = uiState.recurring,
                    skippedRecurringKeys = uiState.prefs.skippedRecurringKeys,
                    year = uiState.viewYear,
                    monthZeroBased = uiState.viewMonth,
                    currency = uiState.currency
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FintechCard(
                    contentPadding = 16.dp,
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenFinancialHealth)
                        .testTag("home_financial_health_card")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.HealthAndSafety,
                                    contentDescription = stringResource(R.string.home_financial_health),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.home_financial_health),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (healthDashboard.hasEnoughData) {
                                            "Score ${healthDashboard.overallScore}/100 · ${healthDashboard.ratingLabel}"
                                        } else {
                                            stringResource(R.string.home_financial_health_tap)
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = mc.mutedText
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Financial Health details",
                                tint = mc.mutedText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            healthDashboard.measures.forEach { measure ->
                                val dotColor = when (measure.light) {
                                    HealthTrafficLight.GREEN -> mc.income
                                    HealthTrafficLight.AMBER -> mc.warning
                                    HealthTrafficLight.RED -> mc.danger
                                }
                                val shortName = when (measure.key) {
                                    "savings_rate" -> "Saved"
                                    "dti" -> "DTI"
                                    "emergency_fund" -> "Buffer"
                                    "card_utilisation" -> "Cards"
                                    else -> "On-time"
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = dotColor.copy(alpha = 0.14f),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = shortName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = dotColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(
                    onClick = onOpenHowNumbersCalculated,
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp)
                        .testTag("home_how_calculated_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HelpOutline,
                        contentDescription = "How numbers are calculated",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("How numbers are calculated")
                }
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
                                onClick = { onEditTransaction(tx) },
                                onConfirmAutoClassification = { info ->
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
                                        text = "Mark as paid",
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

    if (showNeedsReviewInbox) {
        ModalBottomSheet(
            onDismissRequest = { showNeedsReviewInbox = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
                    .testTag("needs_review_inbox_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_needs_review_inbox),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = OutfitDisplay,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = "${needsReviewItems.size} pending item(s) — confirm, link or add EMI interest",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    IconButton(onClick = { showNeedsReviewInbox = false }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close inbox", tint = mc.mutedText)
                    }
                }

                if (needsReviewItems.isEmpty()) {
                    EmptyStateBox(
                        icon = Icons.Rounded.Verified,
                        title = "Inbox clear",
                        subtitle = "All auto-classified transactions, loan/card links, and EMI interest splits are up to date."
                    )
                } else {
                    needsReviewItems.forEach { reviewTx ->
                        val info = FinancialAnalyticsEngine.inspectClassification(reviewTx, uiState.loans, uiState.cards)
                        val missingInterest = !reviewTx.isIncome &&
                            info.kind == TransactionKind.LOAN_EMI_REPAYMENT &&
                            !FinancialAnalyticsEngine.hasStoredEmiSplit(reviewTx)
                        val matchedLoan = remember(reviewTx.id, uiState.loans) {
                            val tagId = FinancialAnalyticsEngine.extractLoanIdFromTags(reviewTx.tags)
                            uiState.loans.firstOrNull { tagId != null && it.id == tagId }
                                ?: FinancialAnalyticsEngine.findBestMatchingLoan(reviewTx, uiState.loans)
                                ?: uiState.loans.singleOrNull()
                        }

                        FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = reviewTx.note.ifBlank { reviewTx.category },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${reviewTx.category} · ${MoneyUtils.formatDisplayDate(reviewTx.date)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                    }
                                    Text(
                                        text = MoneyUtils.displayMoney(reviewTx.amount, uiState.currency, uiState.hideBalances),
                                        style = MoneyTextStyles.rowAmount,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                AutoClassificationActionRow(
                                    tx = reviewTx,
                                    uiState = uiState,
                                    onConfirm = { cInfo ->
                                        onConfirmAutoClassification(reviewTx, cInfo.kind)
                                        if (cInfo.needsLoanLink && uiState.loans.isNotEmpty()) {
                                            pendingLinkLoanTx = reviewTx
                                        } else if (cInfo.needsCardLink && uiState.cards.isNotEmpty()) {
                                            pendingLinkCardTx = reviewTx
                                        }
                                    },
                                    onChangeClick = { pendingChangeTx = reviewTx },
                                    onLinkLoanClick = { pendingLinkLoanTx = reviewTx },
                                    onLinkCardClick = { pendingLinkCardTx = reviewTx },
                                    testTagPrefix = "inbox_tx"
                                )

                                if (missingInterest) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { pendingInterestTx = reviewTx },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Text("Enter interest", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (matchedLoan != null) {
                                            OutlinedButton(
                                                onClick = { onEstimateEmiInterest(reviewTx, matchedLoan) },
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                            ) {
                                                Text("Estimate split", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    }

    pendingInterestTx?.let { targetTx ->
        val netEmi = kotlin.math.max(0.0, MoneyUtils.subMoney(targetTx.amount, targetTx.chargesPart))
        var interestText by remember(targetTx.id) { mutableStateOf("") }
        var errText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingInterestTx = null },
            containerColor = mc.cardBackground,
            title = { Text("Enter Interest from Statement", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "EMI total: ${MoneyUtils.formatMoney(netEmi, uiState.currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    MoneyTextField(
                        value = interestText,
                        onValueChange = {
                            interestText = it
                            errText = ""
                        },
                        label = "Interest portion",
                        placeholder = "e.g. 12450",
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                    )
                    if (errText.isNotBlank()) {
                        Text(errText, style = MaterialTheme.typography.bodySmall, color = mc.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val v = MoneyUtils.parseDecimalInput(interestText)
                        if (v == null || v < 0.0 || v > netEmi) {
                            errText = "Enter an amount between 0 and ${MoneyUtils.formatMoney(netEmi, uiState.currency)}."
                        } else {
                            pendingInterestTx = null
                            onEnterEmiInterest(targetTx, MoneyUtils.round2(v))
                        }
                    }
                ) {
                    Text("Save split")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingInterestTx = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAskDataSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAskDataSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = mc.cardBackground
        ) {
            AskYourDataSheetContent(
                uiState = uiState,
                onOpenMatchingTransactions = onOpenMatchingTransactions,
                onClose = { showAskDataSheet = false }
            )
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
                contentDescription = label,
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
    val duePillText = when {
        item.isPostedForMonth -> "Paid"
        item.dueDateYmd.isNotBlank() -> "Due ${MoneyUtils.formatDueShortDate(item.dueDateYmd)}"
        else -> item.dueLabel
    }
    val formattedAmount = if (hideBalances) {
        "${currency}••••"
    } else {
        MoneyUtils.formatMoneyExact2(item.amount, currency)
    }

    Surface(
        modifier = Modifier
            .width(178.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPrimaryAction)
            .testTag("home_commitment_${item.key}"),
        shape = RoundedCornerShape(20.dp),
        color = mc.cardBackground,
        shadowElevation = if (mc.isDark) 0.dp else 2.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isPendingConfirmation) {
                mc.warning.copy(alpha = 0.60f)
            } else {
                mc.dividerLine.copy(alpha = if (mc.isDark) 0.72f else 0.95f)
            }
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
                Surface(
                    shape = CircleShape,
                    color = statusColor.copy(alpha = if (mc.isDark) 0.16f else 0.12f)
                ) {
                    Text(
                        text = duePillText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                    contentDescription = item.source.name.replace('_', ' '),
                    tint = mc.mutedText,
                    modifier = Modifier.size(16.dp)
                )
            }

            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = formattedAmount,
                style = MoneyTextStyles.rowAmount.copy(fontSize = 15.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(
                thickness = 0.75.dp,
                color = mc.dividerLine.copy(alpha = 0.6f)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (item.isPostedForMonth) Icons.Rounded.CheckCircle else Icons.Rounded.TaskAlt,
                    contentDescription = if (item.isPostedForMonth) "Paid ${item.name}" else "Mark ${item.name} as paid",
                    tint = if (item.isPostedForMonth) mc.income else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (item.isPostedForMonth) "Paid" else "Mark as paid",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.isPostedForMonth) mc.income else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeTransactionRow(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    onClick: () -> Unit,
    onConfirmAutoClassification: (FinancialAnalyticsEngine.TransactionClassificationInfo) -> Unit = {},
    onChangeClassification: () -> Unit = {},
    onLinkLoan: () -> Unit = {},
    onLinkCard: () -> Unit = {}
) {
    val mc = LocalMoneyColors.current
    val cat = uiState.categoryInfo(tx.category)
    val catColor = parseHexColor(cat.colorHex)
    val pmName = uiState.paymentModeName(tx.paymentMode)
    val txKind = remember(tx.id, tx.txKind, tx.tags, tx.note, tx.category, tx.isIncome) {
        FinancialAnalyticsEngine.classifyTransaction(tx)
    }
    // Phase 4: clean "Category · Account" subtitle on Home (no truncated dates)
    val subtitle = buildString {
        append(tx.category)
        if (txKind != TransactionKind.CONSUMPTION_EXPENSE && txKind != TransactionKind.INCOME) {
            append(" · ${txKind.label}")
        }
        if (pmName.isNotBlank()) append(" · $pmName")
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
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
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
                maxLines = 2,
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
            AutoClassificationActionRow(
                tx = tx,
                uiState = uiState,
                onConfirm = onConfirmAutoClassification,
                onChangeClick = onChangeClassification,
                onLinkLoanClick = onLinkLoan,
                onLinkCardClick = onLinkCard,
                testTagPrefix = "home_tx"
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = amountText,
                style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                color = amountColor,
                maxLines = 1
            )
            if (tx.isIncome) {
                Text(
                    text = "Income",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = mc.income
                )
            }
        }
    }
}
