package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.domain.SearchAndInsightsEngine
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private sealed class GoalSheetState {
    data object NewGoal : GoalSheetState()
    data class AddFunds(val goal: SavingsGoalEntity) : GoalSheetState()
    data class DeleteGoal(val goal: SavingsGoalEntity) : GoalSheetState()
}

private data class MonthTrendPoint(
    val label: String,
    val income: Double,
    val expense: Double
) {
    val net: Double get() = MoneyUtils.subMoney(income, expense)
}

/**
 * Pure, testable helper computing integer Month-over-Month percentage change.
 * Returns null if previous month was zero (avoids meaningless infinity spikes).
 */
fun computeCategoryMoMChangePct(currentAmount: Double, previousAmount: Double): Int? {
    if (previousAmount <= 0.01) return null
    return (((currentAmount - previousAmount) / previousAmount) * 100.0).roundToInt()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    onPrevMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onOpenSpendingFlow: () -> Unit,
    onOpenPdfReport: (Int, Int) -> Unit,
    onExportExcel: () -> Unit = {},
    onExportAllCsv: () -> Unit = {},
    onTagFilterChange: (String, String, String) -> Unit,
    onExportFilteredCsv: (String, List<TransactionEntity>) -> Unit,
    onCreateGoal: (String, Double, String) -> Unit,
    onAddFundsToGoal: (SavingsGoalEntity, Double, String) -> Unit,
    onDeleteGoal: (SavingsGoalEntity, String) -> Unit,
    onShowToast: (String) -> Unit,
    onOpenFinancialTools: () -> Unit = {},
    onOpenHowNumbersCalculated: () -> Unit = {},
    onAddAsset: () -> Unit = {},
    onSetCategoryBudget: (String, Double, Boolean?, String?) -> Unit = { _, _, _, _ -> },
    onApplyStarter503020Budgets: (com.example.domain.StarterBudget503020Suggestion) -> Unit = {},
    onEditTransaction: (TransactionEntity) -> Unit = {},
    onOpenYearlyPdf: (Int) -> Unit = {},
    widgetReportFilter: Pair<Int, Boolean>? = null,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var goalSheet by remember { mutableStateOf<GoalSheetState?>(null) }
    var editingBudgetCategory by remember { mutableStateOf<com.example.data.CategoryEntity?>(null) }
    var showPickCategoryBudgetSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showIncomeBreakdown by remember { mutableStateOf(false) }
    var selectedTrendIdx by remember { mutableIntStateOf(5) }
    var reviewYear by remember(uiState.viewYear) { mutableIntStateOf(uiState.viewYear) }
    var showYearInReviewSheet by remember { mutableStateOf(false) }
    var showAskDataSheet by remember { mutableStateOf(false) }

    LaunchedEffect(widgetReportFilter) {
        if (widgetReportFilter != null) {
            showIncomeBreakdown = widgetReportFilter.second
        }
    }

    val yearInReview = remember(reviewYear, uiState.transactions, uiState.transfers, uiState.accounts, uiState.loans, uiState.categories) {
        SearchAndInsightsEngine.computeYearInReview(
            year = reviewYear,
            transactions = uiState.transactions,
            transfers = uiState.transfers,
            accounts = uiState.accounts,
            loans = uiState.loans,
            categories = uiState.categories
        )
    }
    val priceHikeAlerts = remember(uiState.transactions, uiState.recurring) {
        SearchAndInsightsEngine.detectRecurringMerchantsWithPriceChanges(
            transactions = uiState.transactions,
            trackedRecurring = uiState.recurring
        ).filter { it.hasPriceIncrease }
    }

    val curKey = MoneyUtils.yearMonthKey(uiState.viewYear, uiState.viewMonth)
    val monthShort = MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)

    val monthTxs = remember(uiState.transactions, curKey) {
        uiState.transactions.distinctBy { it.id }.filter { it.date.startsWith(curKey) }
    }
    val prevMonthTxs = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        uiState.transactionsForPrevMonth().distinctBy { it.id }
    }

    val monthSummary = remember(monthTxs, uiState.transfers, uiState.accounts, uiState.loans, uiState.viewYear, uiState.viewMonth) {
        uiState.periodSummary()
    }
    val curIncome = monthSummary.totalIncome
    val curExpense = monthSummary.totalRealExpenses
    val curNet = monthSummary.savingsAmount
    val savingsRatePct = monthSummary.savingsRatePercent?.roundToInt()
    val savingsTrust = remember(monthSummary) {
        FinancialAnalyticsEngine.formatSavingsRateTrust(monthSummary)
    }

    val breakdownItems = remember(monthTxs, uiState.categories, showIncomeBreakdown) {
        buildCategoryBreakdown(monthTxs, uiState, isIncome = showIncomeBreakdown)
    }
    val breakdownTotal = remember(breakdownItems) {
        breakdownItems.fold(0.0) { acc, it -> MoneyUtils.addMoney(acc, it.total) }
    }

    // Previous month category totals for MoM % badges (true spending only, excluding EMIs/investments)
    val prevCatMap = remember(prevMonthTxs, showIncomeBreakdown) {
        prevMonthTxs
            .filter { if (showIncomeBreakdown) it.isIncome else FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
            .groupBy { it.category }
            .mapValues { e -> e.value.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }
    }

    // 6-Month Income vs Real Expenses trend (using shared FinancialAnalyticsEngine)
    val sixMonths = remember(uiState.transactions, uiState.transfers, uiState.accounts, uiState.loans, uiState.viewYear, uiState.viewMonth) {
        (5 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                set(uiState.viewYear, uiState.viewMonth, 1)
                add(Calendar.MONTH, -offset)
            }
            val y = cal.get(Calendar.YEAR)
            val m = cal.get(Calendar.MONTH)
            val s = uiState.periodSummary(y, m)
            MonthTrendPoint(MoneyUtils.monthShortLabel(y, m), s.totalIncome, s.totalRealExpenses)
        }
    }
    val maxTrendVal = remember(sixMonths) {
        max(1.0, sixMonths.maxOf { max(it.income, it.expense) })
    }
    val selectedMonthPoint = sixMonths.getOrElse(selectedTrendIdx.coerceIn(0, sixMonths.lastIndex)) {
        sixMonths.last()
    }

    // Data-driven Financial Insights from FinancialAnalyticsEngine
    val smartInsights = remember(
        monthSummary,
        monthTxs,
        prevMonthTxs,
        uiState.prefs.monthlyBudget,
        uiState.currency,
        uiState.hideBalances
    ) {
        FinancialAnalyticsEngine.generatePeriodInsights(
            summary = monthSummary,
            periodTransactions = monthTxs,
            previousTransactions = prevMonthTxs,
            monthlyBudget = uiState.prefs.monthlyBudget,
            currency = uiState.currency,
            hideBalances = uiState.hideBalances
        ).map { item ->
            item.message to (if (item.isWarning) mc.danger else mc.income)
        }
    }

    // Tag & Date range filter state (hosted cleanly in modal sheet)
    val allTags = remember(uiState.transactions) {
        val set = sortedSetOf<String>()
        uiState.transactions.forEach { tx ->
            tx.tags.lowercase().split(Regex("""\s*,\s*""")).forEach { t ->
                if (t.isNotBlank() && !t.startsWith("card:")) set.add(t)
            }
        }
        set.toList()
    }
    val hasCustomFilter = uiState.tagFilter.isNotBlank() || uiState.tagFromDate.isNotBlank() || uiState.tagToDate.isNotBlank()

    // Unified Net Worth (single source of truth across Accounts, Reports, FinancialTools, PDF, and Vault)
    val nwBreakdown = uiState.netWorthBreakdown
    val totalAssets = nwBreakdown.totalAssets
    val totalLiabilities = nwBreakdown.totalLiabilities
    val currentNetWorth = nwBreakdown.netWorth
    val nwTrend = remember(currentNetWorth, uiState.netWorthSnapshots, uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        FinancialAnalyticsEngine.buildNetWorthTrend(
            currentNetWorth = currentNetWorth,
            snapshots = uiState.netWorthSnapshots,
            transactions = uiState.transactions,
            viewYear = uiState.viewYear,
            viewMonth = uiState.viewMonth
        )
    }
    val nwPoints = nwTrend.points
    val nwDelta = remember(nwPoints) {
        if (nwPoints.size >= 2) MoneyUtils.subMoney(nwPoints.last().second, nwPoints.first().second) else 0.0
    }

    val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTabletWidth = maxWidth >= 680.dp

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("reports_screen_list"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
        // ============================================================
        // A. CLEAN REPORT HEADER (Month Selector First + Single Export Button)
        // ============================================================
        item(key = "reports_header") {
            var showExportSheet by remember { mutableStateOf(false) }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.reports_title),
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { showAskDataSheet = true }
                                .testTag("reports_ask_data_btn"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = stringResource(R.string.cd_ask_your_data),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.ask_data_short),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { showFilterSheet = true }
                                .testTag("reports_filter_btn"),
                            shape = CircleShape,
                            color = if (hasCustomFilter) MaterialTheme.colorScheme.primary else mc.cardBackground,
                            border = BorderStroke(
                                1.dp,
                                if (hasCustomFilter) MaterialTheme.colorScheme.primary else mc.dividerLine.copy(alpha = 0.8f)
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "Tag and date range filter",
                                    tint = if (hasCustomFilter) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Controls row: Month selector FIRST, single Export button on the right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                                    .testTag("prev_month_btn")
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month", tint = mc.mutedText, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                text = monthShort,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = onNextMonth,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("next_month_btn")
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month", tint = mc.mutedText, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showExportSheet = true },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.85f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = mc.cardBackground,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("insights_export_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.IosShare,
                            contentDescription = stringResource(R.string.reports_export),
                            tint = mc.mutedText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.reports_export),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (showExportSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showExportSheet = false },
                    containerColor = mc.cardBackground
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.reports_and_export),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = OutfitDisplay,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                            FintechSettingsRow(
                                icon = Icons.Rounded.AccountTree,
                                iconTint = MaterialTheme.colorScheme.primary,
                                title = stringResource(R.string.reports_spending_flow),
                                subtitle = "Interactive Sankey flow from income to categories",
                                onClick = {
                                    showExportSheet = false
                                    onOpenSpendingFlow()
                                },
                                modifier = Modifier.testTag("insights_spending_flow_button")
                            )
                            FintechHairlineDivider()
                            FintechSettingsRow(
                                icon = Icons.Rounded.Description,
                                iconTint = mc.danger,
                                title = stringResource(R.string.reports_pdf_statement),
                                subtitle = "12 report templates with full paginated ledger",
                                onClick = {
                                    showExportSheet = false
                                    onOpenPdfReport(uiState.viewYear, uiState.viewMonth)
                                },
                                modifier = Modifier.testTag("insights_pdf_report_button")
                            )
                            FintechHairlineDivider()
                            FintechSettingsRow(
                                icon = Icons.Rounded.TableChart,
                                iconTint = mc.income,
                                title = stringResource(R.string.reports_export_excel),
                                subtitle = "Multi-sheet summary, accounts & transactions",
                                onClick = {
                                    showExportSheet = false
                                    onExportExcel()
                                },
                                modifier = Modifier.testTag("insights_excel_export_button")
                            )
                            FintechHairlineDivider()
                            FintechSettingsRow(
                                icon = Icons.Rounded.Download,
                                iconTint = mc.transfer,
                                title = stringResource(R.string.reports_export_csv),
                                subtitle = "Standard comma-separated file for spreadsheets",
                                onClick = {
                                    showExportSheet = false
                                    onExportAllCsv()
                                },
                                modifier = Modifier.testTag("insights_csv_export_button")
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // B. MAIN FINANCIAL SUMMARY (SIDE-BY-SIDE ON TABLETS WITH BREAKDOWN)
        // ============================================================
        item(key = "reports_kpi_summary") {
            val kpiCard: @Composable () -> Unit = {
                FintechCard(contentPadding = 18.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.reports_overview_suffix, monthShort),
                        style = MoneyTextStyles.sectionOverline,
                        color = mc.mutedText
                    )
                    val badgeLabel = savingsTrust.label
                    val badgeColor = when {
                        savingsTrust.isAmberWarning -> mc.warning
                        monthSummary.totalCount == 0 || savingsRatePct == null -> mc.mutedText
                        savingsRatePct < 0 -> mc.danger
                        savingsRatePct >= 20 -> mc.income
                        else -> mc.warning
                    }
                    Surface(
                        shape = CircleShape,
                        color = badgeColor.copy(alpha = 0.15f),
                        modifier = Modifier.testTag("reports_savings_rate_badge")
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                if (savingsTrust.note != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = savingsTrust.note,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = mc.warning,
                        modifier = Modifier.testTag("reports_missing_interest_note")
                    )
                }
                TextButton(
                    onClick = onOpenHowNumbersCalculated,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reports_how_calculated_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HelpOutline,
                        contentDescription = stringResource(R.string.how_numbers_calculated),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.how_numbers_calculated))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReportKpiCol(
                        label = stringResource(R.string.kpi_income),
                        amount = curIncome,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        color = mc.income,
                        align = Alignment.Start,
                        modifier = Modifier.weight(1f)
                    )
                    ReportKpiCol(
                        label = stringResource(R.string.kpi_real_expenses),
                        amount = curExpense,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        color = mc.danger,
                        align = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    )
                    ReportKpiCol(
                        label = stringResource(if (curNet >= 0.0) R.string.kpi_net_savings else R.string.kpi_net_deficit),
                        amount = curNet,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        signedPrefix = true,
                        color = if (curNet >= 0.0) mc.income else mc.danger,
                        align = Alignment.End,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (monthSummary.totalLoanRepayments > 0.0 || monthSummary.investmentContributions > 0.0 || monthSummary.insurancePremiums > 0.0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    FintechHairlineDivider(horizontalInset = 0.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (monthSummary.totalLoanRepayments > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Loan repayments",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Principal ${MoneyUtils.displayMoney(monthSummary.loanPrincipalPaid, uiState.currency, uiState.hideBalances)} (debt) · Interest ${MoneyUtils.displayMoney(monthSummary.loanInterestPaid, uiState.currency, uiState.hideBalances)} (expense)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = mc.mutedText
                                    )
                                }
                                Text(
                                    text = MoneyUtils.displayMoney(monthSummary.totalLoanRepayments, uiState.currency, uiState.hideBalances),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (monthSummary.investmentContributions > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Savings & investments",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = mc.income
                                    )
                                    Text(
                                        text = "Tracked as savings — excluded from spending",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                }
                                Text(
                                    text = MoneyUtils.displayMoney(monthSummary.investmentContributions, uiState.currency, uiState.hideBalances),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = mc.income
                                )
                            }
                        }
                        if (monthSummary.insurancePremiums > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Insurance premiums",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                                Text(
                                    text = MoneyUtils.displayMoney(monthSummary.insurancePremiums, uiState.currency, uiState.hideBalances),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenFinancialTools,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp).testTag("reports_open_tools_btn")
                ) {
                    Icon(Icons.Rounded.Analytics, contentDescription = "Open planning and audit tools", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Planning Tools, Merchants, Calendar & Data Quality", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            }

            if (isTabletWidth && monthSummary.totalCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("reports_tablet_overview_row"),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1f)) { kpiCard() }
                    Box(modifier = Modifier.weight(1f)) {
                        val useBarFallback = remember(breakdownItems) {
                            FinancialAnalyticsEngine.shouldUseBarFallback(breakdownItems.map { it.sharePct })
                        }
                        FintechCard(contentPadding = 18.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (showIncomeBreakdown) "Income Breakdown" else "Spending Breakdown",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(mc.surfacePill)
                                        .padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    listOf(false to "Expense", true to "Income").forEach { (isInc, lbl) ->
                                        val sel = showIncomeBreakdown == isInc
                                        Surface(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable { showIncomeBreakdown = isInc }
                                                .testTag(if (isInc) "reports_mode_income" else "reports_mode_expense"),
                                            shape = CircleShape,
                                            color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent
                                        ) {
                                            Text(
                                                text = lbl,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (sel) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            if (breakdownItems.isEmpty()) {
                                EmptyStateBox(
                                    icon = Icons.Rounded.DonutLarge,
                                    title = if (showIncomeBreakdown) "No income in $monthShort" else "No spending categories in $monthShort",
                                    subtitle = if (showIncomeBreakdown) "Record credits to see income mix." else "Loan EMIs and investments are shown separately."
                                )
                            } else if (useBarFallback) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    breakdownItems.forEach { item ->
                                        Text(
                                            text = "${item.emoji} ${item.name} · ${MoneyUtils.displayMoney(item.total, uiState.currency, uiState.hideBalances)}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        AnimatedProgressBar(
                                            fraction = (item.sharePct / 100.0).toFloat().coerceIn(0.02f, 1f),
                                            color = item.color,
                                            height = 8.dp
                                        )
                                    }
                                }
                            } else {
                                LargeFintechDonutChart(
                                    items = breakdownItems,
                                    centerLabel = if (showIncomeBreakdown) "TOTAL INCOME" else "TOTAL SPENT",
                                    centerAmount = MoneyUtils.displayMoney(breakdownTotal, uiState.currency, uiState.hideBalances, compact = abs(breakdownTotal) >= 100000),
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances
                                )
                            }
                        }
                    }
                }
            } else {
                kpiCard()
            }
        }

        // ============================================================
        // C. SPENDING BREAKDOWN (PHONES OR EMPTY MONTH)
        // ============================================================
        if (monthSummary.totalCount == 0) {
            item(key = "reports_empty_month_card") {
                FintechCard(
                    contentPadding = 20.dp,
                    modifier = Modifier.testTag("reports_empty_month_card")
                ) {
                    EmptyStateBox(
                        icon = Icons.Rounded.CalendarMonth,
                        title = "No activity in $monthShort",
                        subtitle = "Switch months above to review earlier statements, or add an entry to start tracking $monthShort."
                    )
                }
            }
        } else if (!isTabletWidth) {
            item(key = "reports_spending_breakdown") {
                val useBarFallback = remember(breakdownItems) {
                    FinancialAnalyticsEngine.shouldUseBarFallback(breakdownItems.map { it.sharePct })
                }
                FintechCard(contentPadding = 18.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showIncomeBreakdown) "Income Breakdown" else "Spending Breakdown",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(mc.surfacePill)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(false to "Expense", true to "Income").forEach { (isInc, lbl) ->
                                val sel = showIncomeBreakdown == isInc
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showIncomeBreakdown = isInc }
                                        .testTag(if (isInc) "reports_mode_income" else "reports_mode_expense"),
                                    shape = CircleShape,
                                    color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent
                                ) {
                                    Text(
                                        text = lbl,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (sel) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    when {
                        breakdownItems.isEmpty() -> {
                            EmptyStateBox(
                                icon = Icons.Rounded.DonutLarge,
                                title = if (showIncomeBreakdown) "No income in $monthShort" else "No spending categories in $monthShort",
                                subtitle = if (showIncomeBreakdown) {
                                    "Record salary or other credits to see your income mix."
                                } else {
                                    "Loan EMIs and savings transfers are shown separately above."
                                }
                            )
                        }
                        // Smart Fallback: 1–2 categories OR any category >90% -> horizontal bars instead of a single-color donut
                        useBarFallback -> {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                breakdownItems.forEach { item ->
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                CategoryIconTile(
                                                    categoryName = item.name,
                                                    emoji = item.emoji,
                                                    color = item.color,
                                                    size = 34.dp,
                                                    cornerRadius = 10.dp
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        item.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        "${String.format(Locale.US, "%.1f%%", item.sharePct)} · ${item.txCount} ${if (item.txCount == 1) "entry" else "entries"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = mc.mutedText
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            AdaptiveMoneyText(
                                                amount = item.total,
                                                currency = uiState.currency,
                                                hideBalances = uiState.hideBalances,
                                                style = MoneyTextStyles.rowAmount,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                labelForDialog = item.name
                                            )
                                        }
                                        AnimatedProgressBar(
                                            fraction = (item.sharePct / 100.0).toFloat().coerceIn(0.02f, 1f),
                                            color = item.color,
                                            height = 9.dp
                                        )
                                    }
                                }
                            }
                        }
                        // 3+ balanced categories -> Large Readable Donut with Center Total + Clean Legend
                        else -> {
                            LargeFintechDonutChart(
                                items = breakdownItems,
                                centerLabel = if (showIncomeBreakdown) "TOTAL INCOME" else "TOTAL SPENT",
                                centerAmount = MoneyUtils.displayMoney(breakdownTotal, uiState.currency, uiState.hideBalances, compact = abs(breakdownTotal) >= 100000),
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // D. MONTHLY TRENDS (LARGE 200dp INTERACTIVE BAR CHART)
        // ============================================================
        item(key = "reports_monthly_trends") {
            FintechCard(contentPadding = 18.dp, modifier = Modifier.testTag("reports_monthly_trends_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Monthly Trends",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap any month to inspect figures",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LegendDot("In", mc.income)
                        LegendDot("Out", mc.danger)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Interactive Selected Month Tooltip Banner
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = mc.surfacePill,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedMonthPoint.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "+${MoneyUtils.displayMoney(selectedMonthPoint.income, uiState.currency, uiState.hideBalances, compact = true)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = mc.income
                            )
                            Text(
                                text = "−${MoneyUtils.displayMoney(selectedMonthPoint.expense, uiState.currency, uiState.hideBalances, compact = true)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = mc.danger
                            )
                            Text(
                                text = "Net ${(if (selectedMonthPoint.net >= 0) "+" else "−")}${MoneyUtils.displayMoney(abs(selectedMonthPoint.net), uiState.currency, uiState.hideBalances, compact = true)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = mc.mutedText
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Large 196dp Chart with Y-axis guide labels + tappable month columns
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(196.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Y-Axis Ticks Column
                    Column(
                        modifier = Modifier
                            .width(44.dp)
                            .fillMaxHeight()
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = MoneyUtils.displayMoney(maxTrendVal, uiState.currency, uiState.hideBalances, compact = true),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                            color = mc.mutedText,
                            maxLines = 1
                        )
                        Text(
                            text = MoneyUtils.displayMoney(maxTrendVal / 2.0, uiState.currency, uiState.hideBalances, compact = true),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                            color = mc.mutedText,
                            maxLines = 1
                        )
                        Text(
                            text = "0",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                            color = mc.mutedText
                        )
                    }

                    // Bars Area
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val gridColor = mc.dividerLine.copy(alpha = 0.45f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 24.dp)
                        ) {
                            listOf(0f, 0.5f, 1f).forEach { frac ->
                                val y = size.height * frac
                                drawLine(
                                    color = gridColor,
                                    start = Offset(0f, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            sixMonths.forEachIndexed { idx, pt ->
                                val isSel = idx == selectedTrendIdx
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
                                        .clickable { selectedTrendIdx = idx }
                                        .padding(horizontal = 3.dp, vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        val incFrac = (pt.income / maxTrendVal).toFloat().coerceIn(0f, 1f)
                                        val expFrac = (pt.expense / maxTrendVal).toFloat().coerceIn(0f, 1f)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(if (pt.income > 0) incFrac.coerceAtLeast(0.03f) else 0.015f)
                                                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                                .background(if (isSel) mc.income else mc.income.copy(alpha = 0.72f))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(if (pt.expense > 0) expFrac.coerceAtLeast(0.03f) else 0.015f)
                                                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                                .background(if (isSel) mc.danger else mc.danger.copy(alpha = 0.72f))
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = pt.label.take(3),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) MaterialTheme.colorScheme.primary else mc.mutedText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // E. CATEGORY ANALYSIS (RANKED + MoM % CHANGE BADGES)
        // ============================================================
        if (breakdownItems.isNotEmpty()) {
            item(key = "reports_category_analysis") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FintechSectionHeader(
                        title = "Category Analysis",
                        subtitle = "Ranked with month-over-month change"
                    )
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                        breakdownItems.forEachIndexed { idx, item ->
                            if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                            val prevAmt = prevCatMap[item.name] ?: 0.0
                            val momPct = computeCategoryMoMChangePct(item.total, prevAmt)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CategoryIconTile(
                                    categoryName = item.name,
                                    emoji = item.emoji,
                                    color = item.color,
                                    size = 40.dp,
                                    cornerRadius = 12.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${String.format(Locale.US, "%.1f%%", item.sharePct)} · ${item.txCount} ${if (item.txCount == 1) "tx" else "txs"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.mutedText
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyUtils.displayMoney(item.total, uiState.currency, uiState.hideBalances),
                                        style = MoneyTextStyles.rowAmount
                                    )
                                    if (momPct != null) {
                                        val isUp = momPct > 0
                                        val momColor = when {
                                            showIncomeBreakdown -> if (isUp) mc.income else mc.danger
                                            else -> if (isUp) mc.danger else mc.income
                                        }
                                        Text(
                                            text = "${if (isUp) "+" else ""}$momPct% MoM",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = momColor
                                        )
                                    } else {
                                        Text(
                                            text = "New",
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

        // ============================================================
        // E2. HELPFUL BUDGETS (SPENT, LEFT, PROJECTED END, ROLLOVER, TOP DRIVERS & 50/30/20)
        // ============================================================
        item(key = "reports_helpful_budgets") {
            val budgetInsights = remember(uiState.categories, uiState.transactions, uiState.viewYear, uiState.viewMonth) {
                com.example.domain.BudgetPlannerEngine.evaluateCategoryBudgets(
                    categories = uiState.categories,
                    transactions = uiState.transactions,
                    year = uiState.viewYear,
                    monthZeroBased = uiState.viewMonth
                )
            }
            val starterPlan = remember(monthSummary.totalIncome, uiState.categories) {
                com.example.domain.BudgetPlannerEngine.suggestStarter503020Budget(
                    monthlyIncome = monthSummary.totalIncome,
                    categories = uiState.categories
                )
            }
            val overallPace = remember(uiState.prefs.monthlyBudget, monthSummary.totalRealExpenses, uiState.viewYear, uiState.viewMonth) {
                com.example.domain.BudgetPlannerEngine.evaluateOverallMonthPace(
                    monthlyBudget = uiState.prefs.monthlyBudget,
                    monthConsumptionSpent = monthSummary.totalRealExpenses,
                    year = uiState.viewYear,
                    monthZeroBased = uiState.viewMonth
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("reports_helpful_budgets")) {
                FintechSectionHeader(
                    title = "Budgets That Help",
                    subtitle = "Weekly/monthly caps, rollover headroom & run-rate forecast",
                    actionLabel = "+ Set limit",
                    onAction = { showPickCategoryBudgetSheet = true }
                )

                // Overall pace strip when monthly cap exists
                if (overallPace.budgetLimit > 0.0) {
                    val paceColor = when {
                        overallPace.percentUsed >= 100.0 -> mc.danger
                        overallPace.percentUsed >= 80.0 -> mc.warning
                        else -> mc.income
                    }
                    FintechCard(contentPadding = 16.dp, cornerRadius = 20.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Overall Monthly Budget", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${overallPace.percentUsed.roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = paceColor
                                )
                            }
                            AnimatedProgressBar(
                                fraction = (overallPace.percentUsed / 100.0).toFloat().coerceIn(0f, 1f),
                                color = paceColor,
                                height = 8.dp
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Spent ${MoneyUtils.displayMoney(overallPace.spent, uiState.currency, uiState.hideBalances, compact = true)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                                )
                                Text(
                                    text = if (overallPace.remaining >= 0.0)
                                        "Left ${MoneyUtils.displayMoney(overallPace.remaining, uiState.currency, uiState.hideBalances, compact = true)}"
                                    else
                                        "Over ${MoneyUtils.displayMoney(abs(overallPace.remaining), uiState.currency, uiState.hideBalances, compact = true)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = if (overallPace.remaining < 0.0) mc.danger else mc.income
                                )
                                Text(
                                    text = if (overallPace.isProjectionEstimate)
                                        "Est. end ${MoneyUtils.displayMoney(overallPace.projectedMonthEnd, uiState.currency, uiState.hideBalances, compact = true)}"
                                    else
                                        "Final ${MoneyUtils.displayMoney(overallPace.spent, uiState.currency, uiState.hideBalances, compact = true)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = mc.mutedText
                                )
                            }
                        }
                    }
                }

                // 50/30/20 Starter Suggestion from real logged monthly income
                FintechCard(contentPadding = 16.dp, cornerRadius = 20.dp, modifier = Modifier.testTag("starter_503020_card")) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("50 / 30 / 20 Starter Budget", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (!starterPlan.hasIncome) {
                            Text(
                                text = "Log income in $monthShort to compute personalised Needs (50%), Wants (30%), and Savings/Debt (20%) limits.",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        } else {
                            Text(
                                text = "From ${MoneyUtils.displayMoney(starterPlan.monthlyIncome, uiState.currency, uiState.hideBalances)} logged income in $monthShort:",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "Needs 50%" to starterPlan.needsTarget,
                                    "Wants 30%" to starterPlan.wantsTarget,
                                    "Save/Debt 20%" to starterPlan.savingsDebtTarget
                                ).forEach { (lbl, amt) ->
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                        color = mc.surfacePill
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(lbl, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                            Text(
                                                text = MoneyUtils.displayMoney(amt, uiState.currency, uiState.hideBalances, compact = true),
                                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                            if (starterPlan.categorySuggestions.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = { onApplyStarter503020Budgets(starterPlan) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("apply_starter_503020_btn")
                                ) {
                                    Text("Apply Suggested Category Limits", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Helpful Category Budget Cards
                if (budgetInsights.isEmpty()) {
                    FintechCard(contentPadding = 16.dp, cornerRadius = 20.dp) {
                        EmptyStateBox(
                            icon = Icons.Rounded.PieChartOutline,
                            title = "No category budgets configured",
                            subtitle = "Tap + Set limit above to configure Weekly or Monthly limits with optional unused-budget rollover."
                        )
                    }
                } else {
                    budgetInsights.forEach { ins ->
                        val cat = ins.category
                        val catColor = com.example.ui.theme.parseHexColor(cat.colorHex)
                        val statusColor = when {
                            ins.percentUsed >= 100.0 -> mc.danger
                            ins.percentUsed >= 80.0 -> mc.warning
                            else -> mc.income
                        }
                        FintechCard(
                            contentPadding = 16.dp,
                            cornerRadius = 20.dp,
                            modifier = Modifier.testTag("budget_insight_card_${cat.name}")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        CategoryIconTile(
                                            categoryName = cat.name,
                                            emoji = cat.emoji,
                                            color = catColor,
                                            size = 36.dp,
                                            cornerRadius = 10.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(cat.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = buildString {
                                                    append("${ins.period.label} (${ins.periodLabel})")
                                                    if (ins.rolloverCarryOver > 0.0) {
                                                        append(" · +${MoneyUtils.displayMoney(ins.rolloverCarryOver, uiState.currency, uiState.hideBalances, compact = true)} rollover")
                                                    } else if (cat.rolloverEnabled) {
                                                        append(" · Rollover on")
                                                    }
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { editingBudgetCategory = cat },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Edit", fontWeight = FontWeight.Bold)
                                    }
                                }

                                AnimatedProgressBar(
                                    fraction = (ins.percentUsed / 100.0).toFloat().coerceIn(0f, 1f),
                                    color = statusColor,
                                    height = 8.dp
                                )

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text("Spent", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                        Text(
                                            text = MoneyUtils.displayMoney(ins.spent, uiState.currency, uiState.hideBalances, compact = true),
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(if (ins.remaining >= 0.0) "Left" else "Over", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                        Text(
                                            text = MoneyUtils.displayMoney(abs(ins.remaining), uiState.currency, uiState.hideBalances, compact = true),
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = if (ins.remaining < 0.0) mc.danger else mc.income
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(if (ins.isProjectionEstimate) "Projected (Est.)" else "Effective Limit", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                        Text(
                                            text = if (ins.isProjectionEstimate) {
                                                MoneyUtils.displayMoney(ins.projectedPeriodEnd, uiState.currency, uiState.hideBalances, compact = true)
                                            } else {
                                                MoneyUtils.displayMoney(ins.effectiveBudget, uiState.currency, uiState.hideBalances, compact = true)
                                            },
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (ins.isProjectionEstimate && ins.projectedPeriodEnd > ins.effectiveBudget) mc.warning else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (ins.topDrivers.isNotEmpty()) {
                                    FintechHairlineDivider(horizontalInset = 0.dp)
                                    Text("Top driving entries", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = mc.mutedText)
                                    ins.topDrivers.forEach { tx ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onEditTransaction(tx) }
                                                .padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tx.note.ifBlank { tx.category },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = MoneyUtils.formatDisplayDate(tx.date),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                            Text(
                                                text = MoneyUtils.displayMoney(tx.amount, uiState.currency, uiState.hideBalances),
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold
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

        // ============================================================
        // F. FINANCIAL INSIGHTS
        // ============================================================
        item(key = "reports_insights") {
            FintechCard(contentPadding = 18.dp) {
                Text(
                    text = "Financial Insights",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (smartInsights.isEmpty()) {
                    Text(
                        text = "No transactions recorded in $monthShort yet. Add income or expenses to generate financial insights.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.mutedText
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        smartInsights.forEach { (msg, dotColor) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // G. SAVINGS ANALYSIS & GOALS
        // ============================================================
        item(key = "reports_savings_goals") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = "Savings & Goals",
                    subtitle = when {
                        savingsTrust.isAmberWarning && savingsTrust.note != null ->
                            "${savingsTrust.label} (${savingsTrust.note}) in $monthShort"
                        savingsRatePct != null -> "$savingsRatePct% savings rate in $monthShort"
                        else -> "Track target funds"
                    },
                    actionLabel = "+ New goal",
                    onAction = { goalSheet = GoalSheetState.NewGoal }
                )

                if (uiState.goals.isEmpty()) {
                    FintechCard {
                        EmptyStateBox(
                            icon = Icons.Rounded.Savings,
                            title = "No savings goals yet",
                            subtitle = "Create a target fund for emergencies, travel, or big purchases."
                        )
                    }
                } else {
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                        uiState.goals.forEachIndexed { idx, goal ->
                            if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                            val ratio = if (goal.targetAmount > 0.0) (goal.savedAmount / goal.targetAmount).toFloat().coerceIn(0f, 1f) else 0f
                            val need = MoneyUtils.goalMonthlyNeed(goal.savedAmount, goal.targetAmount, goal.targetDate, uiState.currency)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(goal.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${MoneyUtils.displayMoney(goal.savedAmount, uiState.currency, uiState.hideBalances, compact = true)} / ${MoneyUtils.displayMoney(goal.targetAmount, uiState.currency, uiState.hideBalances, compact = true)}",
                                        style = MoneyTextStyles.rowAmount
                                    )
                                }
                                AnimatedProgressBar(fraction = ratio, color = mc.income, height = 7.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${(ratio * 100f).roundToInt()}% reached" + if (goal.targetDate.isNotBlank()) " · ${MoneyUtils.formatDisplayDate(goal.targetDate)}$need" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Add funds",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.clickable { goalSheet = GoalSheetState.AddFunds(goal) }
                                        )
                                        Text(
                                            text = "Delete",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = mc.mutedText,
                                            modifier = Modifier.clickable { goalSheet = GoalSheetState.DeleteGoal(goal) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // H. NET WORTH TREND (LARGE 168dp READABLE LINE CHART)
        // ============================================================
        item(key = "reports_net_worth_trend") {
            val lineColor = MaterialTheme.colorScheme.primary
            val dotBg = mc.cardBackground
            val gridColor = mc.dividerLine.copy(alpha = 0.45f)
            val nwValues = nwPoints.map { it.second }
            val nwMin = nwValues.minOrNull() ?: 0.0
            val nwMax = nwValues.maxOrNull() ?: 1.0

            FintechCard(contentPadding = 18.dp, modifier = Modifier.testTag("insights_net_worth_trend_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Net Worth Trend", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        AdaptiveMoneyText(
                            amount = currentNetWorth,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            style = MoneyTextStyles.metricTileAmount,
                            color = if (currentNetWorth >= 0.0) MaterialTheme.colorScheme.onSurface else mc.danger,
                            compactThreshold = 100_000.0,
                            labelForDialog = "Current Net Worth"
                        )
                        Text(
                            text = nwTrend.historyStartLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                    if (nwTrend.hasEnoughHistory) {
                        Surface(
                            shape = CircleShape,
                            color = (if (nwDelta >= 0.0) mc.income else mc.danger).copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = (if (nwDelta >= 0.0) "+" else "−") + MoneyUtils.displayMoney(abs(nwDelta), uiState.currency, uiState.hideBalances, compact = true) + " (${nwPoints.size}m)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = if (nwDelta >= 0.0) mc.income else mc.danger,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = buildString {
                        append("Assets ")
                        append(MoneyUtils.displayMoney(nwBreakdown.totalAssets, uiState.currency, uiState.hideBalances, compact = true))
                        if (nwBreakdown.recordedAssets > 0.0) {
                            append(" (incl. ")
                            append(MoneyUtils.displayMoney(nwBreakdown.recordedAssets, uiState.currency, uiState.hideBalances, compact = true))
                            append(" tracked)")
                        }
                        append(" · Debt ")
                        append(MoneyUtils.displayMoney(nwBreakdown.totalLiabilities, uiState.currency, uiState.hideBalances, compact = true))
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = mc.mutedText
                )

                if (FinancialAnalyticsEngine.shouldPromptMissingAssets(
                        assets = uiState.assets,
                        loans = uiState.loans,
                        vaultAssets = uiState.vaultAssets,
                        vaultInvestments = uiState.vaultInvestments
                    )
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = mc.warning.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onAddAsset)
                            .testTag("reports_missing_assets_prompt")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Add assets for accurate net worth",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = mc.warning
                            )
                            Text(
                                text = "+ Add",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (!nwTrend.hasEnoughHistory) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = nwTrend.historyStartLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Monthly net worth snapshots are saved automatically. Your trend chart will appear once at least 2 months of history exist.",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(168.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .width(52.dp)
                                .fillMaxHeight()
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = MoneyUtils.displayMoney(nwMax, uiState.currency, uiState.hideBalances, compact = true),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                                color = mc.mutedText,
                                maxLines = 1
                            )
                            Text(
                                text = MoneyUtils.displayMoney(nwMin, uiState.currency, uiState.hideBalances, compact = true),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                                color = mc.mutedText,
                                maxLines = 1
                            )
                        }

                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            if (nwPoints.size < 2) return@Canvas
                            val span = (nwMax - nwMin).takeIf { it > 1.0 } ?: max(1.0, abs(nwMax) * 0.2 + 1.0)
                            val padX = 10.dp.toPx()
                            val padY = 12.dp.toPx()
                            val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                            val chartH = (size.height - padY * 2f).coerceAtLeast(1f)

                            listOf(padY, padY + chartH * 0.5f, padY + chartH).forEach { gy ->
                                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
                            }

                            val coords = nwValues.mapIndexed { idx, v ->
                                val x = padX + chartW * (idx.toFloat() / (nwValues.size - 1).toFloat())
                                val norm = ((v - nwMin) / span).toFloat().coerceIn(0f, 1f)
                                Offset(x, padY + chartH * (1f - norm))
                            }

                            val strokePath = Path().apply {
                                moveTo(coords.first().x, coords.first().y)
                                for (i in 1 until coords.size) {
                                    val prev = coords[i - 1]
                                    val curr = coords[i]
                                    val midX = (prev.x + curr.x) / 2f
                                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(strokePath)
                                lineTo(coords.last().x, size.height)
                                lineTo(coords.first().x, size.height)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent))
                            )
                            drawPath(
                                path = strokePath,
                                color = lineColor,
                                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            coords.forEach { pt ->
                                drawCircle(color = dotBg, radius = 5.dp.toPx(), center = pt)
                                drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = pt)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 52.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        nwPoints.forEach { (lbl, _) ->
                            Text(lbl.take(3), style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        }
                    }
                }
            }
        }

        // ============================================================
        // I. LOAN ANALYSIS (PRINCIPAL REPAID VS REMAINING & INTEREST)
        // ============================================================
        if (uiState.loans.isNotEmpty()) {
            item(key = "reports_loan_analysis") {
                val activeLoans = uiState.loans.filter { it.outstanding > 0.01 }
                val totalOutstanding = activeLoans.sumOf { it.outstanding }
                val totalOriginal = uiState.loans.sumOf { if (it.originalAmount > 0) it.originalAmount else it.outstanding }
                val totalRepaid = max(0.0, MoneyUtils.subMoney(totalOriginal, totalOutstanding))
                val repaidFrac = if (totalOriginal > 0.0) (totalRepaid / totalOriginal).toFloat().coerceIn(0f, 1f) else 0f
                val breakdowns = remember(activeLoans) {
                    activeLoans.map { loan ->
                        loan to MoneyUtils.calculateLoanBreakdown(
                            originalAmount = loan.originalAmount,
                            outstanding = loan.outstanding,
                            emi = loan.emi,
                            annualRatePct = loan.interestRate
                        )
                    }
                }
                val totalExtraInt = breakdowns.sumOf { it.second.remainingInterest ?: 0.0 }

                FintechCard(contentPadding = 18.dp, modifier = Modifier.testTag("insights_loan_reports_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Loan Analysis", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${activeLoans.size} active",
                            style = MaterialTheme.typography.labelMedium,
                            color = mc.mutedText
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    AnimatedProgressBar(fraction = repaidFrac, color = mc.income, height = 8.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReportKpiCol(
                            label = "Repaid",
                            amount = totalRepaid,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = mc.income,
                            align = Alignment.Start,
                            modifier = Modifier.weight(1f)
                        )
                        ReportKpiCol(
                            label = "Remaining",
                            amount = totalOutstanding,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = MaterialTheme.colorScheme.onSurface,
                            align = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        )
                        ReportKpiCol(
                            label = "Interest Left",
                            amount = totalExtraInt,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = mc.warning,
                            align = Alignment.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (breakdowns.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        FintechHairlineDivider(horizontalInset = 0.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        breakdowns.forEachIndexed { idx, (loan, bd) ->
                            if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(loan.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${String.format(Locale.US, "%.0f%%", bd.remainingPct)} left · ${bd.tenureLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                }
                                Text(
                                    text = MoneyUtils.displayMoney(loan.outstanding, uiState.currency, uiState.hideBalances),
                                    style = MoneyTextStyles.rowAmount
                                )
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // J. SUBSCRIPTION PRICE-INCREASE ALERTS (AUTO-DETECTED)
        // ============================================================
        if (priceHikeAlerts.isNotEmpty()) {
            item(key = "reports_subscription_price_alerts") {
                FintechCard(
                    contentPadding = 16.dp,
                    borderColor = mc.warning.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable { onOpenFinancialTools() }
                        .testTag("reports_sub_price_hike_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SUBSCRIPTION PRICE ALERTS",
                                style = MoneyTextStyles.sectionOverline,
                                color = mc.warning
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            priceHikeAlerts.take(3).forEach { sub ->
                                val pct = sub.priceChangePct?.let { " (+${it.toInt()}%)" } ?: ""
                                Text(
                                    text = "${sub.displayName}: ${MoneyUtils.displayMoney(sub.previousAmount, uiState.currency, uiState.hideBalances)} → ${MoneyUtils.displayMoney(sub.latestAmount, uiState.currency, uiState.hideBalances)}$pct",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Inspect subscriptions",
                            tint = mc.mutedText
                        )
                    }
                }
            }
        }

        // ============================================================
        // K. VISUAL YEAR IN REVIEW SUMMARY CARD
        // ============================================================
        item(key = "reports_year_in_review") {
            FintechCard(
                contentPadding = 18.dp,
                modifier = Modifier.testTag("reports_year_in_review_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "YEAR IN REVIEW",
                            style = MoneyTextStyles.sectionOverline,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${yearInReview.year} Annual Snapshot",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { reviewYear -= 1 },
                            modifier = Modifier.testTag("year_review_prev_btn")
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous year", tint = mc.mutedText)
                        }
                        Text(
                            text = reviewYear.toString(),
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { reviewYear += 1 },
                            modifier = Modifier.testTag("year_review_next_btn")
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next year", tint = mc.mutedText)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                if (!yearInReview.hasData) {
                    Text(
                        text = "No transactions recorded in ${yearInReview.year} yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReportKpiCol(
                            label = "Income",
                            amount = yearInReview.totalIncome,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = mc.income,
                            align = Alignment.Start,
                            modifier = Modifier.weight(1f)
                        )
                        ReportKpiCol(
                            label = "Real Expenses",
                            amount = yearInReview.totalRealExpenses,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = mc.danger,
                            align = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        )
                        ReportKpiCol(
                            label = "Invested",
                            amount = yearInReview.investmentContributions,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = MaterialTheme.colorScheme.primary,
                            align = Alignment.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (yearInReview.topCategories.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        val topCat = yearInReview.topCategories.first()
                        val highestM = yearInReview.highestSpendMonth
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = mc.surfacePill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Top category: ${topCat.emoji} ${topCat.category} · ${MoneyUtils.displayMoney(topCat.total, uiState.currency, uiState.hideBalances)} (${topCat.sharePct.roundToInt()}%)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (highestM != null) {
                                    Text(
                                        text = "Peak spend month: ${highestM.monthLabel} (${MoneyUtils.displayMoney(highestM.consumption, uiState.currency, uiState.hideBalances)})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = mc.mutedText
                                    )
                                }
                                if (yearInReview.missingInterestEmiCount > 0) {
                                    Text(
                                        text = "${yearInReview.missingInterestEmiCount} EMI(s) missing interest split — savings rate is an upper bound",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.warning
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showYearInReviewSheet = true },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_year_in_review_btn")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "Open full year in review", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Explore Full ${yearInReview.year} Review", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    }

    if (showAskDataSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAskDataSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = mc.cardBackground
        ) {
            AskYourDataSheetContent(
                uiState = uiState,
                onClose = { showAskDataSheet = false }
            )
        }
    }

    // Tag & Date Range Modal Filter Sheet (eliminates duplicate date sections on main canvas)
    if (showFilterSheet) {
        val tagFilteredItems = remember(uiState.transactions, uiState.tagFilter, uiState.tagFromDate, uiState.tagToDate) {
            uiState.transactions.filter { tx ->
                if (tx.isIncome) return@filter false
                val ts = tx.tags.lowercase().split(Regex("""\s*,\s*"""))
                if (uiState.tagFilter.isNotBlank() && uiState.tagFilter !in ts) return@filter false
                if (uiState.tagFromDate.isNotBlank() && tx.date < uiState.tagFromDate) return@filter false
                if (uiState.tagToDate.isNotBlank() && tx.date > uiState.tagToDate) return@filter false
                true
            }
        }
        val filteredTotal = tagFilteredItems.sumOf { it.amount }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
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
                Text("Custom Range & Tag Report", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val tagOptions = listOf("All tags") + allTags
                val selIdx = if (uiState.tagFilter.isBlank()) 0 else (allTags.indexOf(uiState.tagFilter) + 1).coerceAtLeast(0)
                MoneyDropdown(
                    label = "Filter by tag",
                    selectedLabel = tagOptions[selIdx],
                    options = tagOptions,
                    onSelect = { idx ->
                        val chosen = if (idx == 0) "" else allTags[idx - 1]
                        onTagFilterChange(chosen, uiState.tagFromDate, uiState.tagToDate)
                    }
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePickerField(
                        label = "From",
                        dateYmd = uiState.tagFromDate,
                        onDateSelected = { onTagFilterChange(uiState.tagFilter, it, uiState.tagToDate) },
                        allowClear = true,
                        modifier = Modifier.weight(1f)
                    )
                    DatePickerField(
                        label = "To",
                        dateYmd = uiState.tagToDate,
                        onDateSelected = { onTagFilterChange(uiState.tagFilter, uiState.tagFromDate, it) },
                        allowClear = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                FintechCard(contentPadding = 14.dp, containerColor = mc.surfacePill) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Filtered Total", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                        Text("${tagFilteredItems.size} entries", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = MoneyUtils.displayMoney(filteredTotal, uiState.currency, uiState.hideBalances),
                        style = MoneyTextStyles.kpiAmount
                    )
                }
                PrimaryActionButton(
                    text = "Export Filtered CSV",
                    onClick = {
                        val title = "Summary" + if (uiState.tagFilter.isNotBlank()) " #${uiState.tagFilter}" else ""
                        onExportFilteredCsv(title, tagFilteredItems)
                        showFilterSheet = false
                    }
                )
                if (hasCustomFilter) {
                    TextButton(
                        onClick = { onTagFilterChange("", "", "") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Filters", color = mc.mutedText)
                    }
                }
            }
        }
    }

    // Savings Goal Modal Sheets
    if (goalSheet != null) {
        ModalBottomSheet(
            onDismissRequest = { goalSheet = null },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val accOptions = uiState.accountOptions()
                when (val s = goalSheet!!) {
                    is GoalSheetState.NewGoal -> {
                        var name by remember { mutableStateOf("") }
                        var target by remember { mutableStateOf("") }
                        var targetDate by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("New savings goal", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name", placeholder = "Emergency fund")
                        MoneyTextField(target, { target = it }, "Target amount", keyboardType = KeyboardType.Decimal)
                        DatePickerField("Target date (optional)", targetDate, { targetDate = it }, allowClear = true)
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Create", onClick = {
                            val t = MoneyUtils.parseDecimalInput(target)
                            if (name.isBlank() || t == null || t <= 0) err = "Enter a name and target."
                            else {
                                onCreateGoal(name.trim(), t, targetDate)
                                goalSheet = null
                            }
                        })
                    }
                    is GoalSheetState.AddFunds -> {
                        var amount by remember { mutableStateOf("") }
                        var accKey by remember(accOptions) {
                            mutableStateOf(
                                if (accOptions.any { it.key == uiState.prefs.lastPaymentMode }) uiState.prefs.lastPaymentMode
                                else accOptions.firstOrNull()?.key ?: ""
                            )
                        }
                        var err by remember { mutableStateOf("") }
                        Text("Add funds to ${s.goal.name}", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(amount, { amount = it }, "Amount (math allowed)")
                        if (accOptions.isNotEmpty()) {
                            AccountSelectorButtons("Take from", accOptions, accKey, { accKey = it })
                        }
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Add", onClick = {
                            val a = MoneyUtils.evalMathExpression(amount)
                            if (a == null || a <= 0) err = "Enter an amount."
                            else {
                                onAddFundsToGoal(s.goal, a, accKey)
                                goalSheet = null
                            }
                        })
                    }
                    is GoalSheetState.DeleteGoal -> {
                        var accKey by remember(accOptions) {
                            mutableStateOf(
                                if (accOptions.any { it.key == uiState.prefs.lastPaymentMode }) uiState.prefs.lastPaymentMode
                                else accOptions.firstOrNull()?.key ?: ""
                            )
                        }
                        Text("Delete ${s.goal.name}", style = MaterialTheme.typography.headlineSmall)
                        if (accOptions.isNotEmpty()) {
                            AccountSelectorButtons(
                                label = "Return ${MoneyUtils.formatMoney(s.goal.savedAmount, uiState.currency)} to",
                                options = accOptions,
                                selectedKey = accKey,
                                onSelect = { accKey = it }
                            )
                        }
                        PrimaryActionButton("Delete goal", onClick = {
                            onDeleteGoal(s.goal, accKey)
                            goalSheet = null
                        })
                    }
                }
                TextButton(onClick = { goalSheet = null }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
        }
    }

    // Category picker for setting a budget directly from Reports
    if (showPickCategoryBudgetSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPickCategoryBudgetSheet = false },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Select Category to Budget", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                uiState.categories.forEach { cat ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showPickCategoryBudgetSheet = false
                                editingBudgetCategory = cat
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${cat.emoji}  ${cat.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (cat.budgetLimit > 0.0) MoneyUtils.formatMoney(cat.budgetLimit, uiState.currency) else "Set limit",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (cat.budgetLimit > 0.0) MaterialTheme.colorScheme.primary else mc.mutedText
                            )
                        }
                    }
                }
            }
        }
    }

    // Category budget limit + Weekly/Monthly + Rollover editor modal
    editingBudgetCategory?.let { cat ->
        var limitText by remember(cat.name) {
            mutableStateOf(
                if (cat.budgetLimit > 0.0) {
                    if (cat.budgetLimit % 1.0 == 0.0) cat.budgetLimit.toLong().toString() else cat.budgetLimit.toString()
                } else ""
            )
        }
        var period by remember(cat.name) { mutableStateOf(com.example.domain.BudgetPeriod.fromCode(cat.budgetPeriod)) }
        var rollover by remember(cat.name) { mutableStateOf(cat.rolloverEnabled) }
        ModalBottomSheet(
            onDismissRequest = { editingBudgetCategory = null },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Budget · ${cat.name}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Period", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.domain.BudgetPeriod.entries.forEach { p ->
                        PillChip(label = p.label, selected = period == p, onClick = { period = p })
                    }
                }
                MoneyTextField(
                    value = limitText,
                    onValueChange = { limitText = it },
                    label = "${period.label} limit (0 clears)",
                    keyboardType = KeyboardType.Decimal
                )
                FintechCard(contentPadding = 14.dp, cornerRadius = 16.dp, containerColor = mc.surfacePill) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Rollover unused headroom", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Carry unused positive balance into the next ${period.label.lowercase()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                        Switch(checked = rollover, onCheckedChange = { rollover = it })
                    }
                }
                PrimaryActionButton(
                    text = "Save Budget",
                    onClick = {
                        onSetCategoryBudget(cat.name, MoneyUtils.parseDecimalInput(limitText) ?: 0.0, rollover, period.code)
                        editingBudgetCategory = null
                    }
                )
                TextButton(onClick = { editingBudgetCategory = null }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
        }
    }

    if (showYearInReviewSheet) {
        val yrSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showYearInReviewSheet = false },
            sheetState = yrSheetState,
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "${yearInReview.year} Year in Review",
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = OutfitDisplay, fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "${yearInReview.txCount} ledger entries analyzed cleanly by consumption, EMI split, investments & transfers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        YearReviewRow("Total Income", MoneyUtils.displayMoney(yearInReview.totalIncome, uiState.currency, uiState.hideBalances), mc.income)
                        YearReviewRow("Consumption Spend", MoneyUtils.displayMoney(yearInReview.totalConsumption, uiState.currency, uiState.hideBalances), mc.danger)
                        if (yearInReview.loanInterestPaid > 0.0 || yearInReview.loanPrincipalPaid > 0.0) {
                            YearReviewRow("Loan Interest Paid", MoneyUtils.displayMoney(yearInReview.loanInterestPaid, uiState.currency, uiState.hideBalances), mc.warning)
                            YearReviewRow("Loan Principal Repaid", MoneyUtils.displayMoney(yearInReview.loanPrincipalPaid, uiState.currency, uiState.hideBalances), MaterialTheme.colorScheme.onSurface)
                        }
                        if (yearInReview.investmentContributions > 0.0) {
                            YearReviewRow("Investments Added", MoneyUtils.displayMoney(yearInReview.investmentContributions, uiState.currency, uiState.hideBalances), mc.income)
                        }
                        val srLabel = yearInReview.savingsRatePct?.let {
                            if (yearInReview.missingInterestEmiCount > 0) "up to ${it.roundToInt()}%" else "${it.roundToInt()}%"
                        } ?: "—"
                        YearReviewRow(
                            "Net Savings ($srLabel)",
                            MoneyUtils.displayMoney(yearInReview.netSavings, uiState.currency, uiState.hideBalances),
                            if (yearInReview.missingInterestEmiCount > 0) mc.warning else if (yearInReview.netSavings >= 0.0) mc.income else mc.danger
                        )
                    }
                }
                if (yearInReview.topCategories.isNotEmpty()) {
                    Text("Top Spending Categories", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            yearInReview.topCategories.forEach { row ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("${row.emoji} ${row.category}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "${MoneyUtils.displayMoney(row.total, uiState.currency, uiState.hideBalances)} (${row.sharePct.roundToInt()}%)",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                                        )
                                    }
                                    AnimatedProgressBar(fraction = (row.sharePct / 100.0).toFloat().coerceIn(0.03f, 1f), color = MaterialTheme.colorScheme.primary, height = 6.dp)
                                }
                            }
                        }
                    }
                }
                if (yearInReview.topMerchants.isNotEmpty()) {
                    Text("Top Merchants", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            yearInReview.topMerchants.forEach { m ->
                                YearReviewRow("${m.merchant} (${m.txCount}×)", MoneyUtils.displayMoney(m.totalSpent, uiState.currency, uiState.hideBalances), MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                yearInReview.biggestSingleExpense?.let { big ->
                    YearReviewRow(
                        "Biggest Expense (${big.note.ifBlank { big.category }})",
                        MoneyUtils.displayMoney(big.amount, uiState.currency, uiState.hideBalances),
                        mc.danger
                    )
                }
                yearInReview.mostFrugalActiveMonth?.let { frugal ->
                    YearReviewRow(
                        "Lowest Spend Month (${frugal.monthLabel})",
                        MoneyUtils.displayMoney(frugal.consumption, uiState.currency, uiState.hideBalances),
                        mc.income
                    )
                }
                PrimaryActionButton(
                    text = "Export ${yearInReview.year} Yearly PDF",
                    onClick = {
                        showYearInReviewSheet = false
                        onOpenYearlyPdf(yearInReview.year)
                    }
                )
            }
        }
    }
}

@Composable
private fun YearReviewRow(label: String, value: String, valueColor: Color) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = mc.mutedText, modifier = Modifier.weight(1f))
        Text(value, style = MoneyTextStyles.rowAmount, color = valueColor)
    }
}

@Composable
private fun ReportToolChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = mc.cardBackground,
        border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.78f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ReportKpiCol(
    label: String,
    amount: Double,
    currency: String,
    hideBalances: Boolean,
    color: Color,
    align: Alignment.Horizontal,
    modifier: Modifier = Modifier,
    signedPrefix: Boolean = false
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = mc.mutedText, maxLines = 1)
        AdaptiveMoneyText(
            amount = amount,
            currency = currency,
            hideBalances = hideBalances,
            style = MoneyTextStyles.rowAmount.copy(fontSize = 15.5.sp),
            color = color,
            compactThreshold = 100_000.0,
            signedPrefix = signedPrefix,
            labelForDialog = label
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    val mc = LocalMoneyColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
    }
}

@Composable
private fun LargeFintechDonutChart(
    items: List<CategoryBreakdownItem>,
    centerLabel: String,
    centerAmount: String,
    currency: String,
    hideBalances: Boolean
) {
    val mc = LocalMoneyColors.current
    val slices = remember(items) {
        if (items.size <= 6) items
        else {
            val top5 = items.take(5)
            val rest = items.drop(5)
            top5 + CategoryBreakdownItem(
                name = "Other",
                emoji = "📦",
                color = Color(0xFF78716C),
                total = rest.sumOf { it.total },
                txCount = rest.sumOf { it.txCount },
                sharePct = rest.sumOf { it.sharePct },
                subItems = emptyList()
            )
        }
    }
    val total = remember(slices) { max(0.01, slices.sumOf { it.total }) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Large 212dp Readable Ring with Centered Total
        Box(
            modifier = Modifier.size(212.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 24.dp.toPx()
                val pad = strokeW / 2f + 4.dp.toPx()
                val diameter = size.minDimension - pad * 2f
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)
                val gap = 4.5f
                var startAngle = -90f
                slices.forEach { slice ->
                    val sweep = ((slice.total / total) * 360.0).toFloat()
                    val drawn = (sweep - gap).coerceAtLeast(2f)
                    drawArc(
                        color = slice.color,
                        startAngle = startAngle + gap / 2f,
                        sweepAngle = drawn,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    startAngle += sweep
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 34.dp)
            ) {
                Text(
                    text = centerLabel,
                    style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                    color = mc.mutedText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = centerAmount,
                    style = MoneyTextStyles.metricTileAmount.copy(fontSize = 20.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Clean Readable Legend
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            slices.forEach { slice ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(slice.color)
                        )
                        Text(
                            text = slice.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${String.format(Locale.US, "%.1f%%", slice.sharePct)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = mc.mutedText
                        )
                        Text(
                            text = MoneyUtils.displayMoney(slice.total, currency, hideBalances, compact = abs(slice.total) >= 100000),
                            style = MoneyTextStyles.rowAmount
                        )
                    }
                }
            }
        }
    }
}
