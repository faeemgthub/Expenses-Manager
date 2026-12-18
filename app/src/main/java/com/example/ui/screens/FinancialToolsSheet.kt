package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.domain.DataHealthFinding
import com.example.domain.DataHealthSeverity
import com.example.domain.DetectedRecurringSubscription
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.HealthTrafficLight
import com.example.domain.LoanStrategyEngine
import com.example.domain.MoneyUtils
import com.example.domain.SearchAndInsightsEngine
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class FinancialToolTab(val label: String) {
    HEALTH("Health"),
    FORECAST("Forecast (Est.)"),
    SUBSCRIPTIONS("Subscriptions"),
    DATA_QUALITY("Data Quality"),
    CALENDAR("Calendar"),
    EMERGENCY("Emergency Fund"),
    DEBT_FREE("Debt-Free"),
    MERCHANTS("Merchants"),
    YEARLY("Yearly"),
    NET_WORTH("Net Worth"),
    RECONCILIATIONS("Reconciliations")
}

/**
 * Unified Planning & Audit Tools Hub covering all Phase 9 advanced financial tools:
 * Financial Health Dashboard, Cash-Flow Forecasting (Estimates), Subscription & Recurring Analyser,
 * Data Quality & Duplicate Centre, Financial Calendar (EMIs, Cards, Bills, Insurance Renewals),
 * Emergency Fund Tracker, Debt-Free Avalanche vs Snowball Calculator, Merchant Analysis,
 * Yearly Comparison, Net Worth History, and Account Reconciliation History.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancialToolsSheet(
    uiState: ExpenseUiState,
    initialTab: FinancialToolTab = FinancialToolTab.DATA_QUALITY,
    onReclassifyTransaction: (TransactionEntity, TransactionKind) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit = {},
    onDismissDuplicateGroup: (String) -> Unit = {},
    onAdjustBalances: () -> Unit,
    onRecordNetWorthSnapshot: () -> Unit,
    onOpenYearlyPdf: (Int) -> Unit,
    onTrackDetectedSubscription: (DetectedRecurringSubscription) -> Unit = {},
    onRunHealthCheck: () -> Unit = {},
    onApplyHealthFix: (DataHealthFinding) -> Unit = {},
    onUndoHealthFix: () -> Unit = {},
    onDismissHealthFinding: (String) -> Unit = {},
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val mc = LocalMoneyColors.current
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    var targetEmergencyMonths by remember { mutableIntStateOf(6) }
    var extraMonthlyDebtPayment by remember { mutableStateOf("5000") }
    var prepayAdvisorAmount by remember { mutableStateOf("25000") }
    var prepayAdvisorIsMonthly by remember { mutableStateOf(false) }
    var prepayAdvisorForeclosurePct by remember { mutableStateOf("") }
    var prepayAdvisorProcFee by remember { mutableStateOf("") }
    var selectedYear by remember(uiState.viewYear) { mutableIntStateOf(uiState.viewYear) }
    var calendarFilterType by remember { mutableStateOf<String?>(null) }
    var pendingRemoveDuplicate by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingHealthFix by remember { mutableStateOf<DataHealthFinding?>(null) }

    val dataQuality = remember(uiState.transactions, uiState.accounts, uiState.loans, uiState.dismissedDuplicateKeys) {
        val raw = FinancialAnalyticsEngine.scanDataQuality(uiState.transactions, uiState.accounts, uiState.loans)
        raw.copy(duplicateGroups = raw.duplicateGroups.filter { it.key !in uiState.dismissedDuplicateKeys })
    }
    val dataHealthReport = remember(
        uiState.transactions, uiState.accounts, uiState.loans, uiState.cards,
        uiState.prefs.dismissedHealthKeys, uiState.dismissedDuplicateKeys,
        uiState.prefs.lastDataHealthCheckAtMs, uiState.prefs.lastDataHealthTrigger
    ) {
        uiState.dataHealthAudit()
    }
    val periodSummary = remember(uiState.transactions, uiState.transfers, uiState.accounts, uiState.loans, uiState.viewYear, uiState.viewMonth) {
        uiState.periodSummary()
    }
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
    val cashFlowForecast = remember(uiState.accounts, uiState.recurring, uiState.loans, uiState.cards, uiState.insurances, uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        FinancialAnalyticsEngine.computeCashFlowForecast(
            accounts = uiState.accounts,
            recurring = uiState.recurring,
            loans = uiState.loans,
            cards = uiState.cards,
            insurances = uiState.insurances,
            transactions = uiState.transactions,
            baseYear = uiState.viewYear,
            baseMonth = uiState.viewMonth,
            horizonMonths = 3
        )
    }
    val subscriptionAnalysis = remember(uiState.recurring, uiState.loans, uiState.cards, uiState.insurances, uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        FinancialAnalyticsEngine.computeSubscriptionRecurringAnalysis(
            recurring = uiState.recurring,
            loans = uiState.loans,
            cards = uiState.cards,
            insurances = uiState.insurances,
            transactions = uiState.transactions,
            year = uiState.viewYear,
            month = uiState.viewMonth
        )
    }
    val detectedSubscriptions = remember(uiState.transactions, uiState.recurring) {
        SearchAndInsightsEngine.detectRecurringMerchantsWithPriceChanges(
            transactions = uiState.transactions,
            trackedRecurring = uiState.recurring
        )
    }
    val calendarEvents = remember(
        uiState.loans, uiState.cards, uiState.recurring, uiState.insurances,
        uiState.transactions, uiState.viewYear, uiState.viewMonth
    ) {
        FinancialAnalyticsEngine.computeFinancialCalendarEvents(
            loans = uiState.loans,
            cards = uiState.cards,
            recurring = uiState.recurring,
            insurances = uiState.insurances,
            transactions = uiState.transactions,
            year = uiState.viewYear,
            month = uiState.viewMonth
        )
    }
    val emergencyStatus = remember(uiState.accounts, uiState.transactions, targetEmergencyMonths) {
        FinancialAnalyticsEngine.computeEmergencyFundStatus(
            accounts = uiState.accounts,
            transactions = uiState.transactions,
            targetMonths = targetEmergencyMonths
        )
    }
    val extraDebtAmt = MoneyUtils.parseDecimalInput(extraMonthlyDebtPayment)?.coerceAtLeast(0.0) ?: 0.0
    val debtPlan = remember(uiState.loans, uiState.cards, extraDebtAmt) {
        FinancialAnalyticsEngine.computeDebtFreePlan(
            loans = uiState.loans,
            cards = uiState.cards,
            extraMonthlyPayment = extraDebtAmt
        )
    }
    val prepayAdvAmt = MoneyUtils.parseDecimalInput(prepayAdvisorAmount)?.coerceAtLeast(0.0) ?: 0.0
    val prepayAdvFcOverride = MoneyUtils.parseDecimalInput(prepayAdvisorForeclosurePct)
    val prepayAdvFeeOverride = MoneyUtils.parseDecimalInput(prepayAdvisorProcFee)
    val prepayAdvice = remember(
        uiState.loans,
        uiState.loanRateChanges,
        prepayAdvAmt,
        prepayAdvisorIsMonthly,
        prepayAdvFcOverride,
        prepayAdvFeeOverride
    ) {
        LoanStrategyEngine.advisePrepayNext(
            loans = uiState.loans,
            rateChanges = uiState.loanRateChanges,
            extraAmount = prepayAdvAmt,
            isMonthly = prepayAdvisorIsMonthly,
            foreclosureChargePctOverride = prepayAdvFcOverride,
            processingFeeOverride = prepayAdvFeeOverride
        )
    }
    val merchantRows = remember(uiState.transactions) {
        FinancialAnalyticsEngine.computeMerchantAnalysis(uiState.transactions)
    }
    val yearlyRows = remember(uiState.transactions, selectedYear) {
        FinancialAnalyticsEngine.computeYearlyComparison(uiState.transactions, selectedYear)
    }

    val nwBreakdown = uiState.netWorthBreakdown
    val totalLiquid = nwBreakdown.liquidAssets
    val totalLiabilities = nwBreakdown.totalLiabilities
    val currentNetWorth = nwBreakdown.netWorth
    val timestampFmt = remember { SimpleDateFormat("dd-MM-yyyy, HH:mm", Locale.getDefault()) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Financial Planning & Audit Tools",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = OutfitDisplay,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = "100% on-device analytics · exact ledger data",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("financial_tools_close")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Horizontal Tab Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FinancialToolTab.entries.forEach { tab ->
                        val active = selectedTab == tab
                        val badgeCount = if (tab == FinancialToolTab.DATA_QUALITY) dataQuality.totalIssues else 0
                        FilterChip(
                            selected = active,
                            onClick = { selectedTab = tab },
                            label = {
                                Text(
                                    text = if (badgeCount > 0) "${tab.label} ($badgeCount)" else tab.label,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("tool_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        FinancialToolTab.HEALTH -> {
                            item(key = "health_hero") {
                                val scoreColor = when {
                                    !healthDashboard.hasEnoughData -> mc.mutedText
                                    healthDashboard.overallScore >= 80 -> mc.income
                                    healthDashboard.overallScore >= 60 -> MaterialTheme.colorScheme.primary
                                    healthDashboard.overallScore >= 40 -> mc.warning
                                    else -> mc.danger
                                }
                                FintechCard(
                                    contentPadding = 18.dp,
                                    cornerRadius = 22.dp,
                                    borderColor = scoreColor.copy(alpha = 0.38f),
                                    modifier = Modifier.testTag("financial_health_card")
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = "Financial Health Dashboard",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "5 core measures · tap any card for details & next steps",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            Surface(shape = CircleShape, color = scoreColor.copy(alpha = 0.16f)) {
                                                Text(
                                                    text = if (healthDashboard.hasEnoughData) "${healthDashboard.overallScore}/100 · ${healthDashboard.ratingLabel}" else "No Data",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Bold,
                                                    color = scoreColor,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { (healthDashboard.overallScore / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                                            color = scoreColor,
                                            trackColor = mc.surfacePill
                                        )
                                    }
                                }
                            }
                            items(healthDashboard.measures, key = { "health_measure_${it.key}" }) { measure ->
                                var expanded by remember(measure.key) { mutableStateOf(measure.light != HealthTrafficLight.GREEN) }
                                val lightColor = when (measure.light) {
                                    HealthTrafficLight.GREEN -> mc.income
                                    HealthTrafficLight.AMBER -> mc.warning
                                    HealthTrafficLight.RED -> mc.danger
                                }
                                FintechCard(
                                    contentPadding = 16.dp,
                                    cornerRadius = 18.dp,
                                    borderColor = lightColor.copy(alpha = 0.35f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { expanded = !expanded }
                                        .testTag("health_measure_card_${measure.key}")
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .clip(CircleShape)
                                                        .background(lightColor)
                                                )
                                                Column {
                                                    Text(
                                                        text = measure.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = measure.statusLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = lightColor
                                                    )
                                                }
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = lightColor.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = measure.valueLabel,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                        fontWeight = FontWeight.Bold,
                                                        color = lightColor,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                    )
                                                }
                                                Icon(
                                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = if (expanded) "Collapse ${measure.title}" else "Expand ${measure.title}",
                                                    tint = mc.mutedText,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        AnimatedVisibility(visible = expanded) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                                                Text(
                                                    text = "What this means",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = mc.mutedText
                                                )
                                                Text(
                                                    text = measure.whatThisMeans,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "What to do next",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = lightColor
                                                )
                                                Text(
                                                    text = measure.whatToDo,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (healthDashboard.observations.isNotEmpty()) {
                                item(key = "health_observations") {
                                    FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Key Observations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            healthDashboard.observations.forEach { obs ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                                    Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                                                    Text(obs, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.FORECAST -> {
                            item(key = "forecast_header") {
                                FintechCard(
                                    contentPadding = 16.dp,
                                    cornerRadius = 20.dp,
                                    borderColor = mc.warning.copy(alpha = 0.4f),
                                    modifier = Modifier.testTag("cashflow_forecast_card")
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Cash-Flow Forecast",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = mc.warning.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "ESTIMATED",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = mc.warning,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = cashFlowForecast.basisSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                        HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                                        ToolMetricRow("Starting Liquid Balance", MoneyUtils.displayMoney(cashFlowForecast.startingLiquidBalance, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Est. Avg Monthly Income", MoneyUtils.displayMoney(cashFlowForecast.averageMonthlyIncome, uiState.currency, uiState.hideBalances), mc.income)
                                        ToolMetricRow("Est. Avg Variable Spend", MoneyUtils.displayMoney(cashFlowForecast.averageMonthlyVariableSpend, uiState.currency, uiState.hideBalances))
                                    }
                                }
                            }
                            items(cashFlowForecast.months, key = { "fc_${it.year}_${it.month}" }) { fc ->
                                FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("${fc.monthLabel} · Estimated", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            val netSign = if (fc.estimatedNetCashFlow >= 0) "+" else "−"
                                            Text(
                                                text = "Est. Net $netSign${MoneyUtils.displayMoney(abs(fc.estimatedNetCashFlow), uiState.currency, uiState.hideBalances)}",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                color = if (fc.estimatedNetCashFlow >= 0) mc.income else mc.danger
                                            )
                                        }
                                        ToolMetricRow("Est. Inflow", MoneyUtils.displayMoney(fc.estimatedIncome, uiState.currency, uiState.hideBalances), mc.income)
                                        ToolMetricRow("Scheduled EMIs, Bills & Renewals", MoneyUtils.displayMoney(fc.scheduledCommitments, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Est. Variable Spend", MoneyUtils.displayMoney(fc.estimatedOtherSpend, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow(
                                            "Projected Liquid Balance (Est.)",
                                            "${if (fc.projectedClosingLiquidBalance < 0) "−" else ""}${MoneyUtils.displayMoney(abs(fc.projectedClosingLiquidBalance), uiState.currency, uiState.hideBalances)}",
                                            if (fc.projectedClosingLiquidBalance >= 0) MaterialTheme.colorScheme.primary else mc.danger
                                        )
                                    }
                                }
                            }
                        }

                        FinancialToolTab.SUBSCRIPTIONS -> {
                            item(key = "subs_summary") {
                                FintechCard(
                                    contentPadding = 18.dp,
                                    cornerRadius = 20.dp,
                                    modifier = Modifier.testTag("subscription_analyser_card")
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Subscription & Recurring Analyser", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        ToolMetricRow("Monthly Total Commitments", MoneyUtils.displayMoney(subscriptionAnalysis.totalMonthlyCommitment, uiState.currency, uiState.hideBalances), MaterialTheme.colorScheme.primary)
                                        ToolMetricRow("Annualized Commitment", MoneyUtils.displayMoney(subscriptionAnalysis.totalAnnualizedCommitment, uiState.currency, uiState.hideBalances))
                                        HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                                        ToolMetricRow("Bills & Subscriptions", MoneyUtils.displayMoney(subscriptionAnalysis.recurringBillsMonthly, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Loan EMIs", MoneyUtils.displayMoney(subscriptionAnalysis.loanEmisMonthly, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Credit Card Statements", MoneyUtils.displayMoney(subscriptionAnalysis.cardDuesMonthly, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Insurance (Monthly Eq.)", MoneyUtils.displayMoney(subscriptionAnalysis.insuranceMonthlyEq, uiState.currency, uiState.hideBalances))
                                        Text(
                                            text = "${subscriptionAnalysis.paidCount} paid · ${subscriptionAnalysis.pendingCount} upcoming this month",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.mutedText
                                        )
                                    }
                                }
                            }
                            if (detectedSubscriptions.isNotEmpty()) {
                                item(key = "subs_detected_header") {
                                    val hikeCount = detectedSubscriptions.count { it.hasPriceIncrease }
                                    FintechSectionHeader(
                                        title = "Auto-Detected Recurring & Price Alerts (${detectedSubscriptions.size})",
                                        subtitle = if (hikeCount > 0) "$hikeCount price increase(s) flagged from recent transactions"
                                        else "Detected automatically from repeated transaction intervals"
                                    )
                                }
                                items(detectedSubscriptions, key = { "det_sub_${it.merchantKey}" }) { det ->
                                    FintechCard(
                                        contentPadding = 14.dp,
                                        cornerRadius = 18.dp,
                                        borderColor = if (det.hasPriceIncrease) mc.warning.copy(alpha = 0.5f) else mc.dividerLine.copy(alpha = 0.72f)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(det.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        text = "${det.cadenceLabel} · ${det.occurrenceCount} charges · ~${MoneyUtils.displayMoney(det.monthlyEquivalent, uiState.currency, uiState.hideBalances)}/mo",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                        color = mc.mutedText
                                                    )
                                                }
                                                Text(
                                                    text = MoneyUtils.displayMoney(det.latestAmount, uiState.currency, uiState.hideBalances),
                                                    style = MoneyTextStyles.rowAmount
                                                )
                                            }
                                            if (det.hasPriceIncrease) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = mc.warning.copy(alpha = 0.14f),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    val pctStr = det.priceChangePct?.let { " (+${it.toInt()}%)" } ?: ""
                                                    Text(
                                                        text = "Price increase detected: ${MoneyUtils.displayMoney(det.previousAmount, uiState.currency, uiState.hideBalances)} → ${MoneyUtils.displayMoney(det.latestAmount, uiState.currency, uiState.hideBalances)} (+${MoneyUtils.displayMoney(det.priceDelta, uiState.currency, uiState.hideBalances)}$pctStr)",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = mc.warning,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Last: ${MoneyUtils.formatDisplayDate(det.lastDateYmd)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                                if (det.isTrackedInRecurring) {
                                                    Text("Tracked", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = mc.income)
                                                } else {
                                                    OutlinedButton(
                                                        onClick = { onTrackDetectedSubscription(det) },
                                                        shape = CircleShape,
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) {
                                                        Text("Track Bill", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (subscriptionAnalysis.items.isEmpty() && detectedSubscriptions.isEmpty()) {
                                item(key = "subs_empty") {
                                    FintechCard(contentPadding = 18.dp, cornerRadius = 18.dp) {
                                        Text("No active recurring bills, subscriptions, EMIs, or policies found.", color = mc.mutedText)
                                    }
                                }
                            } else if (subscriptionAnalysis.items.isNotEmpty()) {
                                items(subscriptionAnalysis.items, key = { it.id }) { item ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    text = "${item.group} · Day ${item.dueDay} · ${MoneyUtils.displayMoney(item.annualCost, uiState.currency, uiState.hideBalances)}/yr",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = MoneyUtils.displayMoney(item.monthlyCost, uiState.currency, uiState.hideBalances),
                                                    style = MoneyTextStyles.rowAmount
                                                )
                                                Text(
                                                    text = if (item.isPaidThisMonth) "Paid" else "Due",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (item.isPaidThisMonth) mc.income else mc.warning
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.DATA_QUALITY -> {
                            item(key = "dq_summary") {
                                FintechCard(
                                    contentPadding = 16.dp,
                                    cornerRadius = 20.dp,
                                    borderColor = if (dataHealthReport.isHealthy && dataQuality.totalIssues == 0) mc.income.copy(alpha = 0.4f) else mc.warning.copy(alpha = 0.45f),
                                    modifier = Modifier.testTag("data_health_status_card")
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (dataHealthReport.isHealthy && dataQuality.totalIssues == 0) Icons.Rounded.Verified else Icons.Rounded.HealthAndSafety,
                                                contentDescription = null,
                                                tint = if (dataHealthReport.isHealthy && dataQuality.totalIssues == 0) mc.income else mc.warning,
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (dataHealthReport.isHealthy && dataQuality.totalIssues == 0) {
                                                        "Data Health: All ${dataHealthReport.invariantsChecked} checks passed"
                                                    } else {
                                                        "Data Health: ${dataHealthReport.issueCount.coerceAtLeast(dataQuality.totalIssues)} item(s) to review"
                                                    },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "Last check: ${dataHealthReport.checkedAtDisplay()} (${dataHealthReport.triggerReason}). Auto-runs after migrations, restores, and weekly. Zero silent edits.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Invariants: ${dataHealthReport.invariantsPassed}/${dataHealthReport.invariantsChecked}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (dataHealthReport.invariantsPassed == dataHealthReport.invariantsChecked) mc.income else mc.warning
                                            )
                                            FilledTonalButton(
                                                onClick = onRunHealthCheck,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("data_health_run_btn")
                                            ) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Run Health Check", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }

                            val latestUndo = uiState.dataHealthUndoStack.lastOrNull()
                            if (latestUndo != null) {
                                item(key = "dq_undo_banner") {
                                    FintechCard(
                                        contentPadding = 14.dp,
                                        cornerRadius = 18.dp,
                                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        modifier = Modifier.testTag("data_health_undo_banner")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Last repair applied",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                                Text(
                                                    text = latestUndo.description,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            TextButton(
                                                onClick = onUndoHealthFix,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("data_health_undo_btn")
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Undo", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }

                            if (dataHealthReport.findings.isNotEmpty()) {
                                item(key = "dq_v2_findings_header") {
                                    FintechSectionHeader(
                                        title = "Health Findings & Repair Previews (${dataHealthReport.findings.size})",
                                        subtitle = "Every repair shows an exact preview first and can be undone"
                                    )
                                }
                                items(dataHealthReport.findings, key = { "dh_${it.id}" }) { finding ->
                                    val badgeColor = when (finding.severity) {
                                        DataHealthSeverity.HIGH -> mc.danger
                                        DataHealthSeverity.MEDIUM -> mc.warning
                                        DataHealthSeverity.LOW -> MaterialTheme.colorScheme.primary
                                    }
                                    FintechCard(
                                        contentPadding = 14.dp,
                                        cornerRadius = 18.dp,
                                        borderColor = badgeColor.copy(alpha = 0.35f)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = finding.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Surface(
                                                    shape = CircleShape,
                                                    color = badgeColor.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = finding.severity.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = badgeColor,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = finding.plainEnglishDetail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = mc.mutedText
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = mc.surfacePill,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Preview: ${finding.fixPreview}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = { onDismissHealthFinding(finding.id) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Dismiss", style = MaterialTheme.typography.labelMedium)
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                FilledTonalButton(
                                                    onClick = {
                                                        if (finding.canApplyDirectFix) {
                                                            pendingHealthFix = finding
                                                        } else if (finding.kind == com.example.domain.DataHealthFindingKind.UNRECONCILED_ACCOUNT) {
                                                            onAdjustBalances()
                                                        } else {
                                                            val tx = finding.primaryTxId?.let { id -> uiState.transactions.firstOrNull { it.id == id } }
                                                            if (tx != null) onEditTransaction(tx)
                                                        }
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text(finding.actionLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (dataQuality.duplicateGroups.isNotEmpty()) {
                                item(key = "dq_dup_header") {
                                    FintechSectionHeader(
                                        title = "Possible Duplicate Transactions (${dataQuality.duplicateGroups.size})",
                                        subtitle = "Same date, amount & account — tap any entry to inspect or edit"
                                    )
                                }
                                items(dataQuality.duplicateGroups, key = { it.key }) { group ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp, borderColor = mc.warning.copy(alpha = 0.35f)) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            val isEmiDup = group.key.startsWith("emi|")
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = (if (isEmiDup) "Duplicate EMI · " else "") +
                                                        "${group.transactions.size}× ${MoneyUtils.displayMoney(group.amount, uiState.currency, uiState.hideBalances)}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = mc.warning
                                                )
                                                Text(
                                                    text = MoneyUtils.formatDisplayDate(group.date),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            group.transactions.forEachIndexed { txIdx, tx ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(mc.surfacePill)
                                                        .clickable { onEditTransaction(tx) }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "#${txIdx + 1} · ${tx.note.ifBlank { tx.category }}",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${tx.category} · ${uiState.paymentModeName(tx.paymentMode).ifBlank { "No account" }}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = mc.mutedText
                                                        )
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        TextButton(
                                                            onClick = { onEditTransaction(tx) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                                        ) {
                                                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                                                        }
                                                        if (txIdx > 0) {
                                                            TextButton(
                                                                onClick = { pendingRemoveDuplicate = tx },
                                                                colors = ButtonDefaults.textButtonColors(contentColor = mc.danger),
                                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                                            ) {
                                                                Text("Remove", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                OutlinedButton(
                                                    onClick = { onDismissDuplicateGroup(group.key) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                ) {
                                                    Text("Keep Both (Intentional)", style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (dataQuality.misclassifiedInvestments.isNotEmpty()) {
                                item(key = "dq_inv_header") {
                                    FintechSectionHeader(
                                        title = "Possible Savings & Investments Logged as Expense (${dataQuality.misclassifiedInvestments.size})",
                                        subtitle = "Recategorise without deleting or changing any account balance"
                                    )
                                }
                                items(dataQuality.misclassifiedInvestments, key = { "misinv_${it.id}" }) { tx ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tx.note.ifBlank { tx.category },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${MoneyUtils.formatDisplayDate(tx.date)} · ${MoneyUtils.displayMoney(tx.amount, uiState.currency, uiState.hideBalances)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = { onReclassifyTransaction(tx, TransactionKind.INVESTMENT_CONTRIBUTION) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text("Savings & Inv.", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }

                            if (dataQuality.invalidAmountOrDate.isNotEmpty()) {
                                item(key = "dq_invalid_header") {
                                    FintechSectionHeader(
                                        title = "Invalid Amount or Date (${dataQuality.invalidAmountOrDate.size})",
                                        subtitle = "Tap an entry to correct its amount or date"
                                    )
                                }
                                items(dataQuality.invalidAmountOrDate, key = { "inv_${it.id}" }) { tx ->
                                    FintechCard(
                                        contentPadding = 14.dp,
                                        cornerRadius = 18.dp,
                                        modifier = Modifier.clickable { onEditTransaction(tx) }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(tx.note.ifBlank { tx.category }, fontWeight = FontWeight.SemiBold)
                                                Text("Date: ${tx.date} · Amt: ${tx.amount}", style = MaterialTheme.typography.labelSmall, color = mc.danger)
                                            }
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }

                            if (dataQuality.unreconciledAccounts.isNotEmpty()) {
                                item(key = "dq_recon_card") {
                                    FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "Unreconciled Accounts (${dataQuality.unreconciledAccounts.size})",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = dataQuality.unreconciledAccounts.joinToString(" · ") { it.name },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = mc.mutedText
                                            )
                                            PrimaryActionButton(
                                                text = "Reconcile Balances Now",
                                                onClick = onAdjustBalances
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.CALENDAR -> {
                            val filteredCalEvents = if (calendarFilterType == null) calendarEvents else calendarEvents.filter { it.type == calendarFilterType }
                            item(key = "cal_header") {
                                FintechSectionHeader(
                                    title = "Financial Calendar · ${MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth)}",
                                    subtitle = "${filteredCalEvents.size} scheduled EMIs, bills, card dues & renewals"
                                )
                            }
                            item(key = "cal_filters") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(null to "All", "Loan EMI" to "EMIs", "Credit Card" to "Cards", "Recurring Bill" to "Bills", "Insurance" to "Insurance").forEach { (typeKey, lbl) ->
                                        FilterChip(
                                            selected = calendarFilterType == typeKey,
                                            onClick = { calendarFilterType = typeKey },
                                            label = { Text(lbl) }
                                        )
                                    }
                                }
                            }
                            if (filteredCalEvents.isEmpty()) {
                                item(key = "cal_empty") {
                                    FintechCard(contentPadding = 18.dp, cornerRadius = 18.dp) {
                                        Text(
                                            text = "No scheduled EMIs, recurring bills, card dues, or renewals for this filter.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = mc.mutedText
                                        )
                                    }
                                }
                            } else {
                                items(filteredCalEvents, key = { it.id }) { ev ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = String.format(Locale.US, "%02d", ev.dayOfMonth),
                                                        style = MoneyTextStyles.kpiAmount.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = ev.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${ev.type} · ${MoneyUtils.formatDisplayDate(ev.dateYmd)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = MoneyUtils.displayMoney(ev.amount, uiState.currency, uiState.hideBalances),
                                                    style = MoneyTextStyles.rowAmount,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = if (ev.isPaid) "Paid" else "Due",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (ev.isPaid) mc.income else mc.warning
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.EMERGENCY -> {
                            item(key = "emg_card") {
                                val pct = if (emergencyStatus.targetAmount > 0.0) {
                                    (emergencyStatus.liquidCash / emergencyStatus.targetAmount).toFloat().coerceIn(0f, 1f)
                                } else 0f
                                val accent = if (emergencyStatus.shortfall <= 0.0) mc.income else if (pct >= 0.5f) mc.warning else mc.danger
                                FintechCard(contentPadding = 18.dp, cornerRadius = 22.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            text = "Emergency Fund Readiness",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(3, 6, 9, 12).forEach { m ->
                                                FilterChip(
                                                    selected = targetEmergencyMonths == m,
                                                    onClick = { targetEmergencyMonths = m },
                                                    label = { Text("${m}m") }
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (emergencyStatus.averageMonthlyEssentialBurn > 0.0) {
                                                String.format(Locale.US, "%.1f months covered", emergencyStatus.monthsCovered)
                                            } else {
                                                "Add expenses to compute monthly burn"
                                            },
                                            style = MoneyTextStyles.kpiAmount.copy(
                                                fontFamily = OutfitDisplay,
                                                fontSize = 26.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = accent
                                        )
                                        LinearProgressIndicator(
                                            progress = { pct },
                                            modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                                            color = accent,
                                            trackColor = mc.surfacePill
                                        )
                                        HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                                        ToolMetricRow("Liquid Bank & Cash", MoneyUtils.displayMoney(emergencyStatus.liquidCash, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Avg Monthly Essential Burn", MoneyUtils.displayMoney(emergencyStatus.averageMonthlyEssentialBurn, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow("Target (${targetEmergencyMonths} Months)", MoneyUtils.displayMoney(emergencyStatus.targetAmount, uiState.currency, uiState.hideBalances))
                                        ToolMetricRow(
                                            label = if (emergencyStatus.shortfall > 0.0) "Remaining Shortfall" else "Surplus Above Target",
                                            value = MoneyUtils.displayMoney(
                                                if (emergencyStatus.shortfall > 0.0) emergencyStatus.shortfall else (emergencyStatus.liquidCash - emergencyStatus.targetAmount),
                                                uiState.currency,
                                                uiState.hideBalances
                                            ),
                                            valueColor = if (emergencyStatus.shortfall > 0.0) mc.danger else mc.income
                                        )
                                    }
                                }
                            }
                        }

                        FinancialToolTab.DEBT_FREE -> {
                            item(key = "prepay_next_advisor") {
                                FintechCard(
                                    contentPadding = 16.dp,
                                    cornerRadius = 20.dp,
                                    modifier = Modifier.testTag("prepay_next_advisor_card")
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "\"Prepay Next\" Advisor",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Ranks active loans by effective interest rate and compares interest & months saved.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(
                                                selected = !prepayAdvisorIsMonthly,
                                                onClick = { prepayAdvisorIsMonthly = false },
                                                label = { Text("One-time lump sum") },
                                                modifier = Modifier.testTag("prepay_advisor_onetime_chip")
                                            )
                                            FilterChip(
                                                selected = prepayAdvisorIsMonthly,
                                                onClick = { prepayAdvisorIsMonthly = true },
                                                label = { Text("Monthly extra") },
                                                modifier = Modifier.testTag("prepay_advisor_monthly_chip")
                                            )
                                        }
                                        MoneyTextField(
                                            value = prepayAdvisorAmount,
                                            onValueChange = { prepayAdvisorAmount = it },
                                            label = if (prepayAdvisorIsMonthly) "Monthly extra (${uiState.currency})" else "One-time extra (${uiState.currency})",
                                            keyboardType = KeyboardType.Decimal,
                                            modifier = Modifier.testTag("prepay_advisor_amount_input")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            MoneyTextField(
                                                value = prepayAdvisorForeclosurePct,
                                                onValueChange = { prepayAdvisorForeclosurePct = it },
                                                label = "Foreclosure % (opt.)",
                                                keyboardType = KeyboardType.Decimal,
                                                modifier = Modifier.weight(1f)
                                            )
                                            MoneyTextField(
                                                value = prepayAdvisorProcFee,
                                                onValueChange = { prepayAdvisorProcFee = it },
                                                label = "Proc. fee (opt.)",
                                                keyboardType = KeyboardType.Decimal,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        if (prepayAdvice.rankedOptions.isEmpty()) {
                                            Text(
                                                text = prepayAdvice.summary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = mc.mutedText
                                            )
                                        } else {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = prepayAdvice.summary,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                                )
                                            }
                                            prepayAdvice.rankedOptions.forEach { opt ->
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = if (opt.isBestChoice) mc.income.copy(alpha = 0.10f) else mc.surfacePill,
                                                    border = if (opt.isBestChoice) BorderStroke(1.dp, mc.income.copy(alpha = 0.45f)) else null,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("prepay_advisor_option_${opt.loan.id}")
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(12.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = "#${opt.rankByRate} ${opt.loan.name} · ${String.format(Locale.US, "%.2f", opt.effectiveRatePct)}% p.a.",
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier.weight(1f),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            if (opt.isBestChoice) {
                                                                Surface(
                                                                    shape = CircleShape,
                                                                    color = mc.income.copy(alpha = 0.2f)
                                                                ) {
                                                                    Text(
                                                                        text = "Best Choice",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = mc.income,
                                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        ToolMetricRow(
                                                            "Interest saved",
                                                            MoneyUtils.displayMoney(opt.interestSaved, uiState.currency, uiState.hideBalances),
                                                            if (opt.interestSaved > 0.0) mc.income else mc.mutedText
                                                        )
                                                        if (opt.feesPaid > 0.0) {
                                                            ToolMetricRow(
                                                                "Prepayment / proc. fees",
                                                                "−${MoneyUtils.displayMoney(opt.feesPaid, uiState.currency, uiState.hideBalances)}",
                                                                mc.danger
                                                            )
                                                            ToolMetricRow(
                                                                "Net savings",
                                                                MoneyUtils.displayMoney(opt.netSavings, uiState.currency, uiState.hideBalances),
                                                                if (opt.netSavings >= 0.0) mc.income else mc.danger
                                                            )
                                                        }
                                                        ToolMetricRow("Months saved", "${opt.monthsSaved} mos · Payoff ${opt.newPayoffDateLabel}")
                                                        Text(opt.note, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "debt_free_controls") {
                                FintechCard(contentPadding = 16.dp, cornerRadius = 20.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Avalanche vs Snowball Simulator",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Total active debt: ${MoneyUtils.displayMoney(debtPlan.totalDebt, uiState.currency, uiState.hideBalances)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                        MoneyTextField(
                                            value = extraMonthlyDebtPayment,
                                            onValueChange = { extraMonthlyDebtPayment = it },
                                            label = "Extra monthly prepayment (${uiState.currency})",
                                            keyboardType = KeyboardType.Decimal
                                        )
                                    }
                                }
                            }

                            if (debtPlan.totalDebt <= 0.0) {
                                item(key = "debt_free_zero") {
                                    FintechCard(contentPadding = 18.dp, cornerRadius = 18.dp) {
                                        Text("You have zero active loan or credit card debt!", color = mc.income, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                item(key = "debt_free_results") {
                                    val interestSaved = (debtPlan.snowballTotalInterest - debtPlan.avalancheTotalInterest).coerceAtLeast(0.0)
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        FintechCard(
                                            contentPadding = 16.dp,
                                            cornerRadius = 18.dp,
                                            borderColor = mc.income.copy(alpha = 0.4f)
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("Avalanche (Highest Interest First)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = mc.income)
                                                ToolMetricRow("Payoff Time", "${debtPlan.avalancheMonths} months (${debtPlan.avalancheMonths / 12}y ${debtPlan.avalancheMonths % 12}m)")
                                                ToolMetricRow("Total Interest", MoneyUtils.displayMoney(debtPlan.avalancheTotalInterest, uiState.currency, uiState.hideBalances))
                                                if (debtPlan.avalancheOrder.isNotEmpty()) {
                                                    Text("Order: ${debtPlan.avalancheOrder.joinToString(" → ")}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                                }
                                            }
                                        }
                                        FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("Snowball (Smallest Balance First)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                ToolMetricRow("Payoff Time", "${debtPlan.snowballMonths} months (${debtPlan.snowballMonths / 12}y ${debtPlan.snowballMonths % 12}m)")
                                                ToolMetricRow("Total Interest", MoneyUtils.displayMoney(debtPlan.snowballTotalInterest, uiState.currency, uiState.hideBalances))
                                                if (debtPlan.snowballOrder.isNotEmpty()) {
                                                    Text("Order: ${debtPlan.snowballOrder.joinToString(" → ")}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                                }
                                            }
                                        }
                                        if (interestSaved > 0.0) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = mc.income.copy(alpha = 0.14f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Avalanche saves ${MoneyUtils.displayMoney(interestSaved, uiState.currency, uiState.hideBalances)} in interest vs Snowball.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = mc.income,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.MERCHANTS -> {
                            item(key = "merch_header") {
                                FintechSectionHeader(
                                    title = "Top Merchants & Payees (${merchantRows.size})",
                                    subtitle = "Ranked by total outflow across your ledger"
                                )
                            }
                            if (merchantRows.isEmpty()) {
                                item(key = "merch_empty") {
                                    FintechCard(contentPadding = 18.dp, cornerRadius = 18.dp) {
                                        Text("No expense transactions yet.", color = mc.mutedText)
                                    }
                                }
                            } else {
                                items(merchantRows.take(25), key = { it.merchant }) { row ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 16.dp) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = row.merchant,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${row.txCount} tx · Avg ${MoneyUtils.displayMoney(row.averageAmount, uiState.currency, uiState.hideBalances)} · ${row.topCategory}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            Text(
                                                text = MoneyUtils.displayMoney(row.totalSpent, uiState.currency, uiState.hideBalances),
                                                style = MoneyTextStyles.rowAmount,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.YEARLY -> {
                            item(key = "yearly_header") {
                                FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = { selectedYear -= 1 }) {
                                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous year")
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Year $selectedYear", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text("Month-by-month breakdown", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                        }
                                        IconButton(onClick = { selectedYear += 1 }) {
                                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next year")
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = { onOpenYearlyPdf(selectedYear) },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export yearly PDF report", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Export $selectedYear Yearly PDF Report")
                                    }
                                }
                            }
                            items(yearlyRows, key = { "${it.year}_${it.month}" }) { row ->
                                val hasData = row.income > 0.0 || row.consumption > 0.0 || row.loanRepayments > 0.0 || row.investments > 0.0
                                FintechCard(contentPadding = 12.dp, cornerRadius = 16.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(row.monthLabel, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = if (!hasData) "No entries" else "Net ${if (row.netCashFlow >= 0) "+" else "-"}${MoneyUtils.displayMoney(abs(row.netCashFlow), uiState.currency, uiState.hideBalances)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (!hasData) mc.mutedText else if (row.netCashFlow >= 0) mc.income else mc.danger
                                            )
                                        }
                                        if (hasData) {
                                            Text(
                                                text = "In ${MoneyUtils.formatCompactMoney(row.income, uiState.currency)} · Spend ${MoneyUtils.formatCompactMoney(row.consumption, uiState.currency)} · EMI ${MoneyUtils.formatCompactMoney(row.loanRepayments, uiState.currency)} · Inv ${MoneyUtils.formatCompactMoney(row.investments, uiState.currency)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.NET_WORTH -> {
                            item(key = "nw_current") {
                                FintechCard(contentPadding = 18.dp, cornerRadius = 20.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Current Net Worth", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                                        Text(
                                            text = "${if (currentNetWorth < 0) "-" else ""}${MoneyUtils.displayMoney(abs(currentNetWorth), uiState.currency, uiState.hideBalances)}",
                                            style = MoneyTextStyles.kpiAmount.copy(
                                                fontFamily = OutfitDisplay,
                                                fontSize = 28.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (currentNetWorth >= 0) mc.income else mc.danger
                                        )
                                        ToolMetricRow("Liquid Bank & Cash", MoneyUtils.displayMoney(totalLiquid, uiState.currency, uiState.hideBalances))
                                        if (nwBreakdown.goalsAssets > 0.0) {
                                            ToolMetricRow("Savings Goals", MoneyUtils.displayMoney(nwBreakdown.goalsAssets, uiState.currency, uiState.hideBalances))
                                        }
                                        if (nwBreakdown.receivables > 0.0) {
                                            ToolMetricRow("Lent IOUs (Receivables)", MoneyUtils.displayMoney(nwBreakdown.receivables, uiState.currency, uiState.hideBalances))
                                        }
                                        if (nwBreakdown.recordedAssets > 0.0) {
                                            ToolMetricRow("Tracked Assets", MoneyUtils.displayMoney(nwBreakdown.recordedAssets, uiState.currency, uiState.hideBalances))
                                        }
                                        if (nwBreakdown.vaultUnlinkedAssets > 0.0) {
                                            ToolMetricRow("Vault Investments & Assets", MoneyUtils.displayMoney(nwBreakdown.vaultUnlinkedAssets, uiState.currency, uiState.hideBalances))
                                        }
                                        ToolMetricRow("Total Assets", MoneyUtils.displayMoney(nwBreakdown.totalAssets, uiState.currency, uiState.hideBalances), mc.income)
                                        ToolMetricRow("Total Liabilities", MoneyUtils.displayMoney(totalLiabilities, uiState.currency, uiState.hideBalances), mc.danger)
                                        PrimaryActionButton(
                                            text = "Save Today's Net Worth Snapshot",
                                            onClick = onRecordNetWorthSnapshot,
                                            modifier = Modifier.testTag("save_net_worth_snapshot_btn")
                                        )
                                    }
                                }
                            }
                            if (uiState.netWorthSnapshots.isNotEmpty()) {
                                item(key = "nw_hist_header") {
                                    FintechSectionHeader(
                                        title = "Recorded Snapshots (${uiState.netWorthSnapshots.size})",
                                        subtitle = "Historical net worth checkpoints"
                                    )
                                }
                                items(uiState.netWorthSnapshots, key = { it.id }) { snap ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 16.dp) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(MoneyUtils.formatDisplayDate(snap.date), fontWeight = FontWeight.Bold)
                                                Text(
                                                    text = "Cash ${MoneyUtils.formatCompactMoney(snap.liquidAssets, uiState.currency)} · Debt ${MoneyUtils.formatCompactMoney(snap.totalLiabilities, uiState.currency)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            Text(
                                                text = "${if (snap.netWorth < 0) "-" else ""}${MoneyUtils.displayMoney(abs(snap.netWorth), uiState.currency, uiState.hideBalances)}",
                                                style = MoneyTextStyles.rowAmount,
                                                color = if (snap.netWorth >= 0) mc.income else mc.danger
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FinancialToolTab.RECONCILIATIONS -> {
                            item(key = "recon_header") {
                                FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Account Reconciliation Audit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Reconcile ledger balances against your bank statement or wallet cash without deleting past transactions.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                        PrimaryActionButton(
                                            text = "Reconcile Balances Now",
                                            onClick = onAdjustBalances
                                        )
                                    }
                                }
                            }
                            if (uiState.reconciliations.isEmpty()) {
                                item(key = "recon_empty") {
                                    FintechCard(contentPadding = 18.dp, cornerRadius = 18.dp) {
                                        Text("No reconciliation checkpoints recorded yet.", color = mc.mutedText)
                                    }
                                }
                            } else {
                                items(uiState.reconciliations, key = { it.id }) { rec ->
                                    FintechCard(contentPadding = 14.dp, cornerRadius = 16.dp) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(rec.accountName, fontWeight = FontWeight.Bold)
                                                Text(
                                                    text = "${if (rec.difference >= 0) "+" else "-"}${MoneyUtils.displayMoney(abs(rec.difference), uiState.currency, uiState.hideBalances)}",
                                                    style = MoneyTextStyles.rowAmount,
                                                    color = if (abs(rec.difference) < 0.01) mc.income else if (rec.difference > 0) mc.income else mc.danger
                                                )
                                            }
                                            Text(
                                                text = "Expected ${MoneyUtils.displayMoney(rec.expectedBalance, uiState.currency, uiState.hideBalances)} → Actual ${MoneyUtils.displayMoney(rec.actualBalance, uiState.currency, uiState.hideBalances)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText
                                            )
                                            Text(
                                                text = "${timestampFmt.format(Date(rec.createdAt))}" + if (rec.note.isNotBlank()) " · ${rec.note}" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText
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
    }

    pendingHealthFix?.let { fixFinding ->
        AlertDialog(
            onDismissRequest = { pendingHealthFix = null },
            title = { Text("Confirm Reversible Repair") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(fixFinding.title, fontWeight = FontWeight.Bold)
                    Text(fixFinding.plainEnglishDetail, style = MaterialTheme.typography.bodySmall)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = mc.surfacePill
                    ) {
                        Text(
                            text = fixFinding.fixPreview,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApplyHealthFix(fixFinding)
                        pendingHealthFix = null
                    },
                    modifier = Modifier.testTag("confirm_health_fix_btn")
                ) { Text("Apply Repair") }
            },
            dismissButton = {
                TextButton(onClick = { pendingHealthFix = null }) { Text("Cancel") }
            }
        )
    }

    pendingRemoveDuplicate?.let { dupTx ->
        AlertDialog(
            onDismissRequest = { pendingRemoveDuplicate = null },
            title = { Text("Remove Duplicate Entry?") },
            text = {
                Text(
                    "Remove \"${dupTx.note.ifBlank { dupTx.category }}\" of ${MoneyUtils.displayMoney(dupTx.amount, uiState.currency, uiState.hideBalances)} on ${MoneyUtils.formatDisplayDate(dupTx.date)}? Its account and loan balance effect will be safely reversed."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTransaction(dupTx)
                        pendingRemoveDuplicate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger)
                ) { Text("Remove Duplicate") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveDuplicate = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ToolMetricRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
        Text(value, style = MoneyTextStyles.rowAmount, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
