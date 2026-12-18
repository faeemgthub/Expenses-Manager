package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AssetEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.InsuranceUtils
import com.example.domain.LoanStrategyEngine
import com.example.domain.MoneyUtils
import com.example.domain.MoneyUtils.LoanBreakdown
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.sheets.DebtBottomSheetHost
import com.example.ui.sheets.insuranceTypeAccent
import com.example.ui.sheets.insuranceTypeIcon
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

sealed class DebtSheetState {
    data object ChooseType : DebtSheetState()
    data class EditAccount(val account: com.example.data.AccountEntity?) : DebtSheetState()
    data class EditAsset(val asset: AssetEntity?) : DebtSheetState()
    data class EditLoan(val loan: LoanEntity?) : DebtSheetState()
    data class LoanDetail(val loanId: Long) : DebtSheetState()
    data class EditCard(val card: CreditCardEntity?) : DebtSheetState()
    data class PayEmi(val loan: LoanEntity) : DebtSheetState()
    data class PayCard(val card: CreditCardEntity) : DebtSheetState()
    data class AddCardOutstanding(val card: CreditCardEntity) : DebtSheetState()
    data class CardDetail(val cardId: Long) : DebtSheetState()
    data object AddIou : DebtSheetState()
    data class SettleIou(val iou: IouEntity) : DebtSheetState()
    data class EditInsurance(val insurance: InsuranceEntity?, val presetType: String? = null) : DebtSheetState()
    data class PayInsurance(val insurance: InsuranceEntity) : DebtSheetState()
    data class InsuranceDetail(val insuranceId: Long) : DebtSheetState()
    data class EditSplitGroup(val group: com.example.data.SplitGroupEntity?) : DebtSheetState()
    data class SplitGroupDetail(val groupId: Long) : DebtSheetState()
}

private val CARD_ACCENTS = listOf(
    Color(0xFFE99A70),
    Color(0xFF60A5FA),
    Color(0xFF36C98B),
    Color(0xFFA78BFA)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtsScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    activeSheet: DebtSheetState?,
    onOpenSheet: (DebtSheetState) -> Unit,
    onDismissSheet: () -> Unit,
    onSpendOnCard: (CreditCardEntity) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onSaveAccount: (Long?, String, Double) -> Unit,
    onSaveAccountFull: ((com.example.data.AccountEntity) -> Unit)? = null,
    onSaveLoan: (LoanEntity) -> Unit,
    onDeleteLoan: (Long) -> Unit,
    onPayEmi: (LoanEntity, Double, Double, String, String) -> Unit,
    onPayEmiDetailed: ((LoanEntity, Double, Double, String, String, Double, Double, Double?) -> Unit)? = null,
    onSaveCard: (CreditCardEntity) -> Unit,
    onDeleteCard: (Long) -> Unit,
    onPayCard: (CreditCardEntity, Double, Boolean, String, String) -> Unit,
    onAddCardOutstanding: (CreditCardEntity, Double, String, String, String, Boolean) -> Unit,
    onAddIou: (String, Double, Boolean, String, String, String) -> Unit,
    onSettleIou: (IouEntity, String) -> Unit,
    onDeleteIou: (IouEntity) -> Unit,
    onSaveInsurance: (InsuranceEntity) -> Unit = {},
    onDeleteInsurance: (Long) -> Unit = {},
    onPayInsurancePremium: (InsuranceEntity, Double, String, String) -> Unit = { _, _, _, _ -> },
    onSaveAsset: (AssetEntity) -> Unit = {},
    onDeleteAsset: (Long) -> Unit = {},
    onSaveLoanRateChange: (Long, String, Double, String) -> Unit = { _, _, _, _ -> },
    onDeleteLoanRateChange: (Long) -> Unit = {},
    onSaveSplitGroup: (Long?, String, String, List<String>, ((Long) -> Unit)?) -> Unit = { _, _, _, _, _ -> },
    onDeleteSplitGroup: (Long) -> Unit = {},
    onAddSplitExpense: (com.example.data.SplitGroupEntity, String, Double, String, String, String, com.example.domain.SplitMode, List<com.example.domain.ComputedSplitShare>, String) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onRecordSplitSettlement: (com.example.data.SplitGroupEntity, String, String, Double, String, String) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteSplitExpense: (com.example.data.SplitExpenseEntity) -> Unit = {},
    onExportSplitSettlementPdf: (com.example.data.SplitGroupEntity) -> Unit = {},
    onAdjustBalances: () -> Unit,
    onOpenHowNumbersCalculated: () -> Unit = {},
    focusedAccountGroup: String? = null,
    onClearAccountGroupFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }
    var expandedCardId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000)
            armedDeleteId = null
        }
    }

    val totalLoans = uiState.loans.sumOf { it.outstanding }
    val totalCards = uiState.cards.sumOf { it.outstanding }
    val monthlyEmi = uiState.loans.filter { it.outstanding > 0 }.sumOf { it.emi }
    val loanBreakdowns = remember(uiState.loans, uiState.loanRateChanges) {
        uiState.loans.associate { loan ->
            val effectiveRate = LoanStrategyEngine.resolveEffectiveRatePct(loan, uiState.loanRateChanges)
            loan.id to MoneyUtils.calculateLoanBreakdown(
                originalAmount = loan.originalAmount,
                outstanding = loan.outstanding,
                emi = loan.emi,
                annualRatePct = effectiveRate
            )
        }
    }
    val effectiveLoanRates = remember(uiState.loans, uiState.loanRateChanges) {
        uiState.loans.associate { loan ->
            loan.id to LoanStrategyEngine.resolveEffectiveRatePct(loan, uiState.loanRateChanges)
        }
    }
    val unsettledIous = uiState.ious.filter { !it.isSettled }
    val toReceive = unsettledIous.filter { it.isLent }.sumOf { it.amount }
    val toPay = unsettledIous.filter { !it.isLent }.sumOf { it.amount }
    val netIou = MoneyUtils.subMoney(toReceive, toPay)

    val nwBreakdown = uiState.netWorthBreakdown
    val totalLiquid = nwBreakdown.liquidAssets
    val totalGoalsSaved = nwBreakdown.goalsAssets
    val totalAssets = nwBreakdown.totalAssets
    val totalLiabilities = nwBreakdown.totalLiabilities
    val netWorth = nwBreakdown.netWorth

    val nwTrend = remember(netWorth, uiState.netWorthSnapshots, uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        com.example.domain.FinancialAnalyticsEngine.buildNetWorthTrend(
            currentNetWorth = netWorth,
            snapshots = uiState.netWorthSnapshots,
            transactions = uiState.transactions,
            viewYear = uiState.viewYear,
            viewMonth = uiState.viewMonth
        )
    }
    val netWorthSparkline = remember(nwTrend) {
        if (nwTrend.hasEnoughHistory) nwTrend.points.map { it.second } else emptyList()
    }

    val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTabletWidth = maxWidth >= 680.dp

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("accounts_screen_list"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
        // ============================================================
        // CLEAN HEADER
        // ============================================================
        item(key = "accounts_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.accounts_title),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = OutfitDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        letterSpacing = (-0.5).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onAdjustBalances)
                        .testTag("accounts_adjust_balances_btn"),
                    shape = CircleShape,
                    color = mc.cardBackground,
                    border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.8f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.accounts_reconcile),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.accounts_reconcile),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // ============================================================
        // SECTION 1: NET WORTH HERO (PAIRED WITH LIABILITIES ON TABLETS)
        // ============================================================
        item(key = "accounts_net_worth") {
            val accent = MaterialTheme.colorScheme.primary
            val cardBg = mc.cardBackground
            val heroDeep = mc.heroDeep
            val netWorthCard: @Composable () -> Unit = {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("accounts_net_worth_card"),
                    shape = RoundedCornerShape(20.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, accent.copy(alpha = if (mc.isDark) 0.28f else 0.18f))
                ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            if (mc.isDark) {
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(cardBg, heroDeep),
                                        start = Offset.Zero,
                                        end = Offset(size.width, size.height)
                                    )
                                )
                            }
                        }
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.accounts_net_worth_overline),
                                    style = MoneyTextStyles.sectionOverline.copy(letterSpacing = 1.2.sp),
                                    color = mc.mutedText
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                AdaptiveMoneyText(
                                    amount = netWorth,
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances,
                                    style = MoneyTextStyles.heroWhole.copy(fontSize = 32.sp, lineHeight = 36.sp),
                                    color = if (netWorth < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface,
                                    compactThreshold = 10_000_000.0,
                                    labelForDialog = "Net Worth",
                                    minFontSize = 18.sp,
                                    modifier = Modifier.testTag("accounts_net_worth_amount")
                                )
                            }
                            FintechSparkline(
                                points = netWorthSparkline,
                                lineColor = if (netWorth >= 0.0) mc.income else mc.danger,
                                modifier = Modifier
                                    .width(84.dp)
                                    .height(38.dp)
                            )
                        }

                        val gross = max(0.0, totalAssets) + max(0.0, totalLiabilities)
                        if (gross > 0.01) {
                            val assetFrac = (max(0.0, totalAssets) / gross).toFloat().coerceIn(0f, 1f)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(mc.surfacePill),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (assetFrac > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(assetFrac)
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(mc.income)
                                    )
                                }
                                if (1f - assetFrac > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .weight((1f - assetFrac).coerceAtLeast(0.01f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(mc.danger)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.accounts_assets), style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                AdaptiveMoneyText(
                                    amount = totalAssets,
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances,
                                    style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                                    color = mc.income,
                                    compactThreshold = 1_000_000.0,
                                    labelForDialog = stringResource(R.string.accounts_assets)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.accounts_liabilities), style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                AdaptiveMoneyText(
                                    amount = totalLiabilities,
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances,
                                    style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                                    color = if (totalLiabilities > 0.0) mc.danger else mc.mutedText,
                                    compactThreshold = 1_000_000.0,
                                    labelForDialog = stringResource(R.string.accounts_liabilities)
                                )
                            }
                        }
                        TextButton(
                            onClick = onOpenHowNumbersCalculated,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("accounts_how_calculated_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HelpOutline,
                                contentDescription = stringResource(R.string.how_numbers_calculated),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.how_numbers_calculated))
                        }
                    }
                }
            }
            }

            if (isTabletWidth) {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("accounts_tablet_summary_row"),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1.1f)) { netWorthCard() }
                    Box(modifier = Modifier.weight(0.9f)) {
                        FintechCard(contentPadding = 16.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "LIABILITIES SUMMARY",
                                    style = MoneyTextStyles.sectionOverline,
                                    color = mc.mutedText
                                )
                                if (monthlyEmi > 0.0) {
                                    Text(
                                        text = "EMI ${MoneyUtils.displayMoney(monthlyEmi, uiState.currency, uiState.hideBalances, compact = true)}/mo",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = mc.warning
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                LiabilityStatCol(
                                    label = "Loans",
                                    amount = totalLoans,
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances,
                                    color = if (totalLoans > 0.0) mc.danger else mc.mutedText
                                )
                                LiabilityStatCol(
                                    label = "Credit Cards",
                                    amount = totalCards,
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances,
                                    color = if (totalCards > 0.0) mc.warning else mc.mutedText
                                )
                                LiabilityStatCol(
                                    label = "Borrowed IOUs",
                                    amount = toPay,
                                    currency = uiState.currency,
                                    hideBalances = uiState.hideBalances,
                                    color = if (toPay > 0.0) mc.danger else mc.mutedText
                                )
                            }
                        }
                    }
                }
            } else {
                netWorthCard()
            }
        }

        // ============================================================
        // SECTION 2: ASSETS (Bank, Cash, Savings Goals)
        // ============================================================
        item(key = "accounts_assets") {
            val isCashAccount: (com.example.data.AccountEntity) -> Boolean = { acc ->
                val lower = acc.name.lowercase(Locale.getDefault())
                lower.contains("cash") || lower.contains("wallet")
            }
            val displayedAccounts = when (focusedAccountGroup) {
                "BANK" -> uiState.accounts.filter { !isCashAccount(it) }.ifEmpty { uiState.accounts }
                "CASH" -> uiState.accounts.filter { isCashAccount(it) }.ifEmpty { uiState.accounts }
                else -> uiState.accounts
            }
            val sectionTitle = stringResource(
                when (focusedAccountGroup) {
                    "BANK" -> R.string.accounts_bank_accounts
                    "CASH" -> R.string.accounts_cash_accounts
                    else -> R.string.accounts_assets
                }
            )
            val sectionTotal = when (focusedAccountGroup) {
                "BANK", "CASH" -> MoneyUtils.round2(displayedAccounts.sumOf { it.balance })
                else -> totalAssets
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = sectionTitle,
                    subtitle = MoneyUtils.displayMoney(sectionTotal, uiState.currency, uiState.hideBalances),
                    actionLabel = if (focusedAccountGroup != null) "Show all" else "+ Add",
                    onAction = {
                        if (focusedAccountGroup != null) {
                            onClearAccountGroupFocus()
                        } else {
                            onOpenSheet(DebtSheetState.EditAccount(null))
                        }
                    }
                )

                FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                    val reconDateFmt = remember { java.text.SimpleDateFormat("dd-MM-yyyy", Locale.US) }
                    displayedAccounts.forEachIndexed { idx, acc ->
                        if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                        val isCash = isCashAccount(acc)
                        val accSub = buildList {
                            add(acc.accountType.ifBlank { if (isCash) "Cash wallet" else "Bank account" })
                            if (acc.institutionName.isNotBlank()) add(acc.institutionName)
                            if (acc.accountLast4.isNotBlank()) add("••${acc.accountLast4}")
                            if (acc.lastReconciledAt > 0L) add("Reconciled ${reconDateFmt.format(java.util.Date(acc.lastReconciledAt))}")
                        }.joinToString(" · ")
                        FintechSettingsRow(
                            icon = if (isCash) Icons.Rounded.Payments else Icons.Rounded.AccountBalance,
                            iconTint = if (isCash) mc.income else MaterialTheme.colorScheme.primary,
                            title = acc.name,
                            subtitle = accSub,
                            trailingText = MoneyUtils.displayMoney(acc.balance, uiState.currency, uiState.hideBalances),
                            trailingTextColor = if (acc.balance < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface,
                            onClick = { onOpenSheet(DebtSheetState.EditAccount(acc)) },
                            modifier = Modifier.testTag("account_row_${acc.id}")
                        )
                    }
                    if (uiState.goals.isNotEmpty()) {
                        if (uiState.accounts.isNotEmpty()) FintechHairlineDivider(horizontalInset = 16.dp)
                        FintechSettingsRow(
                            icon = Icons.Rounded.Savings,
                            iconTint = mc.income,
                            title = "Savings Goals",
                            subtitle = "${uiState.goals.size} ${if (uiState.goals.size == 1) "goal" else "goals"} active",
                            trailingText = MoneyUtils.displayMoney(totalGoalsSaved, uiState.currency, uiState.hideBalances),
                            trailingTextColor = mc.income,
                            showChevron = false
                        )
                    }
                }
            }
        }

        // Missing-assets prompt when active loans exist without any tracked physical/investment assets
        if (FinancialAnalyticsEngine.shouldPromptMissingAssets(
                assets = uiState.assets,
                loans = uiState.loans,
                vaultAssets = uiState.vaultAssets,
                vaultInvestments = uiState.vaultInvestments
            )
        ) {
            item(key = "accounts_missing_assets_prompt") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenSheet(DebtSheetState.EditAsset(null)) }
                        .testTag("accounts_missing_assets_prompt"),
                    shape = RoundedCornerShape(18.dp),
                    color = mc.warning.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = "Add assets for accurate net worth",
                            tint = mc.warning,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Add assets for accurate net worth",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "You track active loans — add your home, vehicle, gold, FD, PPF, or funds so net worth reflects true equity.",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                        TextButton(
                            onClick = { onOpenSheet(DebtSheetState.EditAsset(null)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("accounts_missing_assets_add_btn")
                        ) {
                            Text(
                                text = "Add asset",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // SECTION 2B: TRACKED ASSETS (Property, Vehicle, Gold, FD, PPF, EPF, NPS, MF)
        // ============================================================
        item(key = "accounts_tracked_assets") {
            val loansById = remember(uiState.loans) { uiState.loans.associateBy { it.id } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = stringResource(R.string.accounts_tracked_assets),
                    subtitle = if (uiState.assets.isEmpty()) {
                        "Property, gold, FD, PPF, EPF, NPS & mutual funds"
                    } else {
                        "${uiState.assets.size} ${if (uiState.assets.size == 1) "asset" else "assets"} · ${MoneyUtils.displayMoney(nwBreakdown.recordedAssets, uiState.currency, uiState.hideBalances)}"
                    },
                    actionLabel = "+ Add",
                    onAction = { onOpenSheet(DebtSheetState.EditAsset(null)) }
                )

                if (uiState.assets.isEmpty()) {
                    FintechCard(contentPadding = 16.dp) {
                        EmptyStateBox(
                            icon = Icons.Rounded.Apartment,
                            title = "No tracked assets yet",
                            subtitle = "Add property, vehicles, gold, fixed deposits, PPF, EPF, NPS, or mutual funds."
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = { onOpenSheet(DebtSheetState.EditAsset(null)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("add_asset_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Asset", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                        uiState.assets.forEachIndexed { idx, asset ->
                            if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                            val linkedLoan = asset.linkedLoanId?.let { loansById[it] }
                            val sub = buildList {
                                add(asset.category.ifBlank { "Other" })
                                if (asset.lastUpdatedDate.isNotBlank()) {
                                    add("Updated ${MoneyUtils.formatDisplayDate(asset.lastUpdatedDate)}")
                                }
                                if (linkedLoan != null) {
                                    add("Linked: ${linkedLoan.name}")
                                }
                            }.joinToString(" · ")
                            val icon = when (asset.category) {
                                "Property" -> Icons.Rounded.HomeWork
                                "Vehicle" -> Icons.Rounded.DirectionsCar
                                "Gold" -> Icons.Rounded.Diamond
                                "Fixed Deposit", "PPF", "EPF", "NPS" -> Icons.Rounded.Savings
                                "Mutual Funds" -> Icons.Rounded.ShowChart
                                else -> Icons.Rounded.Category
                            }
                            FintechSettingsRow(
                                icon = icon,
                                iconTint = mc.income,
                                title = asset.name,
                                subtitle = sub,
                                trailingText = MoneyUtils.displayMoney(asset.currentValue, uiState.currency, uiState.hideBalances),
                                trailingTextColor = mc.income,
                                onClick = { onOpenSheet(DebtSheetState.EditAsset(asset)) },
                                modifier = Modifier.testTag("asset_row_${asset.id}")
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // SECTION 3: LIABILITIES SUMMARY STRIP (PHONES)
        // ============================================================
        if (!isTabletWidth) {
            item(key = "accounts_liabilities_summary") {
                FintechCard(contentPadding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIABILITIES SUMMARY",
                            style = MoneyTextStyles.sectionOverline,
                            color = mc.mutedText
                        )
                        if (monthlyEmi > 0.0) {
                            Text(
                                text = "EMI ${MoneyUtils.displayMoney(monthlyEmi, uiState.currency, uiState.hideBalances, compact = true)}/mo",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = mc.warning
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiabilityStatCol(
                            label = "Loans",
                            amount = totalLoans,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = if (totalLoans > 0.0) mc.danger else mc.mutedText,
                            modifier = Modifier.weight(1f)
                        )
                        LiabilityStatCol(
                            label = "Credit Cards",
                            amount = totalCards,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = if (totalCards > 0.0) mc.warning else mc.mutedText,
                            modifier = Modifier.weight(1f)
                        )
                        LiabilityStatCol(
                            label = "Borrowed IOUs",
                            amount = toPay,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = if (toPay > 0.0) mc.danger else mc.mutedText,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // ============================================================
        // SECTION 4: LOANS (CLEAN TYPOGRAPHIC HIERARCHY & 4 ACTIONS)
        // ============================================================
        item(key = "loans_header") {
            FintechSectionHeader(
                title = stringResource(R.string.accounts_loans),
                subtitle = if (uiState.loans.isEmpty()) "Track EMIs & prepayment savings"
                else "${uiState.loans.count { it.outstanding > 0.01 }} active · ${MoneyUtils.displayMoney(totalLoans, uiState.currency, uiState.hideBalances)} left",
                actionLabel = "+ Add",
                onAction = { onOpenSheet(DebtSheetState.EditLoan(null)) }
            )
        }

        if (uiState.loans.isEmpty()) {
            item(key = "no_loans") {
                FintechCard {
                    EmptyStateBox(
                        icon = Icons.Rounded.AccountBalance,
                        title = "No loans tracked",
                        subtitle = "Add home, car, or personal loans to monitor EMIs and simulate prepayments."
                    )
                }
            }
        } else {
            items(uiState.loans, key = { "loan_${it.id}" }) { loan ->
                val bd = loanBreakdowns[loan.id]
                val effectiveRate = effectiveLoanRates[loan.id] ?: loan.interestRate
                FintechLoanCard(
                    loan = loan,
                    effectiveRatePct = effectiveRate,
                    breakdown = bd,
                    currency = uiState.currency,
                    hideBalances = uiState.hideBalances,
                    onPayEmi = { onOpenSheet(DebtSheetState.PayEmi(loan)) },
                    onPrepay = { onOpenSheet(DebtSheetState.LoanDetail(loan.id)) },
                    onDetails = { onOpenSheet(DebtSheetState.LoanDetail(loan.id)) },
                    onEdit = { onOpenSheet(DebtSheetState.EditLoan(loan)) }
                )
            }
        }

        // ============================================================
        // SECTION 4B: INSURANCES (Health, Term, Home Loan, Vehicle, Life)
        // ============================================================
        item(key = "insurances_header") {
            val insSummary = remember(uiState.insurances) {
                InsuranceUtils.summarizePortfolio(uiState.insurances)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = stringResource(R.string.accounts_insurances),
                    subtitle = if (uiState.insurances.isEmpty()) {
                        "Health, Term & Home Loan cover"
                    } else {
                        "${insSummary.policyCount} ${if (insSummary.policyCount == 1) "policy" else "policies"} · Cover ${MoneyUtils.displayMoney(insSummary.totalCoverage, uiState.currency, uiState.hideBalances, compact = true)}"
                    },
                    actionLabel = "+ Add",
                    onAction = { onOpenSheet(DebtSheetState.EditInsurance(null)) }
                )

                if (uiState.insurances.isNotEmpty()) {
                    FintechCard(contentPadding = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiabilityStatCol(
                                label = "Total Cover",
                                amount = insSummary.totalCoverage,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                color = mc.income,
                                modifier = Modifier.weight(1f)
                            )
                            LiabilityStatCol(
                                label = "Annual Prem.",
                                amount = insSummary.annualPremium,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            LiabilityStatCol(
                                label = "Monthly Eq.",
                                amount = insSummary.monthlyEquivalent,
                                currency = uiState.currency,
                                hideBalances = uiState.hideBalances,
                                color = if (insSummary.dueSoonCount > 0) mc.warning else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (uiState.insurances.isEmpty()) {
            item(key = "no_insurances") {
                FintechCard(contentPadding = 16.dp) {
                    EmptyStateBox(
                        icon = Icons.Rounded.VerifiedUser,
                        title = "No insurances tracked",
                        subtitle = "Track Health, Term, Home Loan, and Vehicle policies, coverage, and renewal dates."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Health", "Term", "Home Loan").forEach { preset ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenSheet(DebtSheetState.EditInsurance(null, presetType = preset)) }
                                    .testTag("quick_add_ins_${preset.lowercase(Locale.US).replace(" ", "_")}"),
                                shape = RoundedCornerShape(12.dp),
                                color = mc.surfacePill,
                                border = BorderStroke(1.dp, mc.dividerLine)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "+ $preset",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(uiState.insurances, key = { "insurance_${it.id}" }) { ins ->
                FintechInsuranceCard(
                    insurance = ins,
                    currency = uiState.currency,
                    hideBalances = uiState.hideBalances,
                    isDeleteArmed = armedDeleteId == -ins.id,
                    onPayPremium = { onOpenSheet(DebtSheetState.PayInsurance(ins)) },
                    onDetails = { onOpenSheet(DebtSheetState.InsuranceDetail(ins.id)) },
                    onEdit = { onOpenSheet(DebtSheetState.EditInsurance(ins)) },
                    onDeleteClick = {
                        val armedKey = -ins.id
                        if (armedDeleteId == armedKey) {
                            armedDeleteId = null
                            onDeleteInsurance(ins.id)
                        } else {
                            armedDeleteId = armedKey
                        }
                    }
                )
            }
        }

        // ============================================================
        // SECTION 5: CREDIT CARDS (COMPACT EXPANDABLE CARDS)
        // ============================================================
        item(key = "cards_header") {
            FintechSectionHeader(
                title = stringResource(R.string.accounts_credit_cards),
                subtitle = if (uiState.cards.isEmpty()) "Utilization & billing due dates"
                else "${uiState.cards.size} ${if (uiState.cards.size == 1) "card" else "cards"} · ${MoneyUtils.displayMoney(totalCards, uiState.currency, uiState.hideBalances)} due",
                actionLabel = "+ Add",
                onAction = { onOpenSheet(DebtSheetState.EditCard(null)) }
            )
        }

        if (uiState.cards.isEmpty()) {
            item(key = "no_cards") {
                FintechCard {
                    EmptyStateBox(
                        icon = Icons.Rounded.CreditCard,
                        title = "No credit cards added",
                        subtitle = "Track statement dues, utilization, and pay bills directly from your bank."
                    )
                }
            }
        } else {
            itemsIndexed(uiState.cards, key = { _, c -> "card_${c.id}" }) { idx, card ->
                ExpandableFintechCreditCard(
                    card = card,
                    accentColor = CARD_ACCENTS[idx % CARD_ACCENTS.size],
                    currency = uiState.currency,
                    hideBalances = uiState.hideBalances,
                    expanded = expandedCardId == card.id,
                    isDeleteArmed = armedDeleteId == card.id,
                    onToggleExpand = {
                        expandedCardId = if (expandedCardId == card.id) null else card.id
                    },
                    onSpend = { onSpendOnCard(card) },
                    onPayBill = { onOpenSheet(DebtSheetState.PayCard(card)) },
                    onAddDue = { onOpenSheet(DebtSheetState.AddCardOutstanding(card)) },
                    onDetails = { onOpenSheet(DebtSheetState.CardDetail(card.id)) },
                    onEdit = { onOpenSheet(DebtSheetState.EditCard(card)) },
                    onDeleteClick = {
                        if (armedDeleteId == card.id) {
                            armedDeleteId = null
                            onDeleteCard(card.id)
                        } else {
                            armedDeleteId = card.id
                        }
                    }
                )
            }
        }

        // ============================================================
        // SECTION 6: IOUs (COMPACT SUMMARY + HAIRLINE LIST)
        // ============================================================
        item(key = "ious_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = stringResource(R.string.accounts_ious),
                    subtitle = "${unsettledIous.size} unsettled",
                    actionLabel = "+ Add IOU",
                    onAction = { onOpenSheet(DebtSheetState.AddIou) }
                )

                FintechCard(contentPadding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiabilityStatCol(
                            label = "To receive",
                            amount = toReceive,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = mc.income,
                            modifier = Modifier.weight(1f)
                        )
                        LiabilityStatCol(
                            label = "To pay",
                            amount = toPay,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            color = if (toPay > 0.0) mc.danger else mc.mutedText,
                            modifier = Modifier.weight(1f)
                        )
                        LiabilityStatCol(
                            label = "Net",
                            amount = netIou,
                            currency = uiState.currency,
                            hideBalances = uiState.hideBalances,
                            signedPrefix = true,
                            color = if (netIou >= 0.0) mc.income else mc.danger,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (unsettledIous.isNotEmpty()) {
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                        unsettledIous.forEachIndexed { idx, iou ->
                            if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("iou_row_${iou.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background((if (iou.isLent) mc.income else mc.danger).copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (iou.isLent) Icons.Rounded.CallReceived else Icons.Rounded.CallMade,
                                        contentDescription = null,
                                        tint = if (iou.isLent) mc.income else mc.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = iou.person,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = (if (iou.isLent) "Owes you" else "You owe") +
                                            if (iou.note.isNotBlank()) " · ${iou.note}" else " · ${MoneyUtils.formatDisplayDate(iou.date)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyUtils.displayMoney(iou.amount, uiState.currency, uiState.hideBalances),
                                        style = MoneyTextStyles.rowAmount,
                                        color = if (iou.isLent) mc.income else mc.danger
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Settle",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clickable { onOpenSheet(DebtSheetState.SettleIou(iou)) }
                                                .padding(vertical = 2.dp)
                                        )
                                        Text(
                                            text = "Remove",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.mutedText,
                                            modifier = Modifier
                                                .clickable { onDeleteIou(iou) }
                                                .padding(vertical = 2.dp)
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
        // SECTION 7: TRIP & HOUSEHOLD SPLITS
        // ============================================================
        item(key = "split_groups_section") {
            val groupSummaries = remember(uiState.splitGroups, uiState.splitExpenses, uiState.splitShares) {
                uiState.splitGroups.associate { g ->
                    g.id to com.example.domain.SplitGroupEngine.summarizeGroup(
                        g,
                        uiState.splitExpenses,
                        uiState.splitShares
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FintechSectionHeader(
                    title = stringResource(R.string.accounts_split_groups),
                    subtitle = if (uiState.splitGroups.isEmpty()) {
                        "Split bills with friends or roommates"
                    } else {
                        "${uiState.splitGroups.size} ${if (uiState.splitGroups.size == 1) "group" else "groups"} active"
                    },
                    actionLabel = "+ New Group",
                    onAction = { onOpenSheet(DebtSheetState.EditSplitGroup(null)) }
                )

                if (uiState.splitGroups.isEmpty()) {
                    FintechCard(contentPadding = 16.dp) {
                        EmptyStateBox(
                            icon = Icons.Rounded.Groups,
                            title = "No split groups yet",
                            subtitle = "Create a Trip or Household group to split equal, %, exact, or itemized bills with minimum settle-up transfers."
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = { onOpenSheet(DebtSheetState.EditSplitGroup(null)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("create_split_group_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New Split Group", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
                        uiState.splitGroups.forEachIndexed { idx, group ->
                            if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                            val sum = groupSummaries[group.id]
                            val myNet = sum?.myNetBalance ?: 0.0
                            val typeLabel = com.example.domain.SplitGroupType.fromCode(group.groupType).label
                            val sub = buildString {
                                append("$typeLabel · ${sum?.members?.size ?: 1} members")
                                if ((sum?.totalGroupSpend ?: 0.0) > 0.0) {
                                    append(" · Total ${MoneyUtils.displayMoney(sum!!.totalGroupSpend, uiState.currency, uiState.hideBalances, compact = true)}")
                                }
                                val transferCount = sum?.suggestedTransfers?.size ?: 0
                                if (transferCount > 0) {
                                    append(" · $transferCount to settle")
                                }
                            }
                            val trailing = when {
                                myNet > 0.005 -> "+${MoneyUtils.displayMoney(myNet, uiState.currency, uiState.hideBalances)}"
                                myNet < -0.005 -> "-${MoneyUtils.displayMoney(-myNet, uiState.currency, uiState.hideBalances)}"
                                else -> "Settled"
                            }
                            FintechSettingsRow(
                                icon = if (group.groupType == "HOUSEHOLD") Icons.Rounded.Home else Icons.Rounded.Luggage,
                                iconTint = when {
                                    myNet > 0.005 -> mc.income
                                    myNet < -0.005 -> mc.danger
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                title = group.name,
                                subtitle = sub,
                                trailingText = trailing,
                                trailingTextColor = when {
                                    myNet > 0.005 -> mc.income
                                    myNet < -0.005 -> mc.danger
                                    else -> mc.mutedText
                                },
                                onClick = { onOpenSheet(DebtSheetState.SplitGroupDetail(group.id)) },
                                modifier = Modifier.testTag("split_group_row_${group.id}")
                            )
                        }
                    }
                }
            }
        }
    }
    }

    if (activeSheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissSheet,
            sheetState = sheetState,
            containerColor = mc.cardBackground
        ) {
            DebtBottomSheetHost(
                sheet = activeSheet,
                uiState = uiState,
                onSelectType = onOpenSheet,
                onSpendOnCard = { card ->
                    onDismissSheet()
                    onSpendOnCard(card)
                },
                onEditTransaction = { tx ->
                    onDismissSheet()
                    onEditTransaction(tx)
                },
                onDeleteTransaction = onDeleteTransaction,
                onSaveAccount = { id, name, bal -> onSaveAccount(id, name, bal); onDismissSheet() },
                onSaveAccountFull = onSaveAccountFull?.let { cb -> { acc -> cb(acc); onDismissSheet() } },
                onSaveLoan = { onSaveLoan(it); onDismissSheet() },
                onDeleteLoan = { id -> onDeleteLoan(id); onDismissSheet() },
                onPayEmi = { loan, emi, extra, dt, fromAcc -> onPayEmi(loan, emi, extra, dt, fromAcc); onDismissSheet() },
                onPayEmiDetailed = onPayEmiDetailed?.let { cb ->
                    { loan, emi, extra, dt, fromAcc, ch, ins, manualInt ->
                        cb(loan, emi, extra, dt, fromAcc, ch, ins, manualInt)
                        onDismissSheet()
                    }
                },
                onSaveCard = { onSaveCard(it); onDismissSheet() },
                onPayCard = { card, amt, log, fromAcc, dt -> onPayCard(card, amt, log, fromAcc, dt); onDismissSheet() },
                onAddCardOutstanding = { card, amt, note, cat, dt, recTx ->
                    onAddCardOutstanding(card, amt, note, cat, dt, recTx)
                    onDismissSheet()
                },
                onAddIou = { who, amt, lent, note, dt, acc -> onAddIou(who, amt, lent, note, dt, acc); onDismissSheet() },
                onSettleIou = { iou, acc -> onSettleIou(iou, acc); onDismissSheet() },
                onSaveInsurance = { onSaveInsurance(it); onDismissSheet() },
                onPayInsurancePremium = { ins, amt, dt, pm -> onPayInsurancePremium(ins, amt, dt, pm); onDismissSheet() },
                onSaveAsset = { onSaveAsset(it); onDismissSheet() },
                onDeleteAsset = { id -> onDeleteAsset(id); onDismissSheet() },
                onAddLoanRateChange = onSaveLoanRateChange,
                onDeleteLoanRateChange = onDeleteLoanRateChange,
                onSaveSplitGroup = { id, name, type, members ->
                    onSaveSplitGroup(id, name, type, members) { savedId ->
                        onOpenSheet(DebtSheetState.SplitGroupDetail(savedId))
                    }
                },
                onDeleteSplitGroup = { groupId ->
                    onDeleteSplitGroup(groupId)
                    onDismissSheet()
                },
                onAddSplitExpense = onAddSplitExpense,
                onRecordSplitSettlement = onRecordSplitSettlement,
                onDeleteSplitExpense = onDeleteSplitExpense,
                onExportSplitSettlementPdf = onExportSplitSettlementPdf,
                onDismiss = onDismissSheet
            )
        }
    }
}

@Composable
private fun LiabilityStatCol(
    label: String,
    amount: Double,
    currency: String,
    hideBalances: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    signedPrefix: Boolean = false
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = mc.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        AdaptiveMoneyText(
            amount = amount,
            currency = currency,
            hideBalances = hideBalances,
            style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
            color = color,
            compactThreshold = 100_000.0,
            signedPrefix = signedPrefix,
            labelForDialog = label
        )
    }
}

@Composable
private fun FintechLoanCard(
    loan: LoanEntity,
    effectiveRatePct: Double,
    breakdown: LoanBreakdown?,
    currency: String,
    hideBalances: Boolean,
    onPayEmi: () -> Unit,
    onPrepay: () -> Unit,
    onDetails: () -> Unit,
    onEdit: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val isPaidOff = loan.outstanding <= 0.01
    val due = remember(loan.dueDay) { MoneyUtils.dueInfo(loan.dueDay) }
    val paidFraction = when {
        isPaidOff -> 1f
        breakdown != null && breakdown.hasOriginalAmount -> (breakdown.paidPct / 100.0).toFloat().coerceIn(0f, 1f)
        else -> 0f
    }
    val paidPctText = if (isPaidOff) "100% paid" else if (breakdown?.hasOriginalAmount == true) {
        "${String.format(Locale.US, "%.0f%%", breakdown.paidPct)} repaid · ${String.format(Locale.US, "%.0f%%", breakdown.remainingPct)} left"
    } else {
        "Active loan"
    }

    FintechCard(
        contentPadding = 18.dp,
        modifier = Modifier.testTag("loan_card_${loan.id}")
    ) {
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
                Text(
                    text = loan.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (effectiveRatePct > 0.0) {
                    Surface(
                        shape = CircleShape,
                        color = mc.surfacePill
                    ) {
                        Text(
                            text = "${String.format(Locale.US, "%.1f", effectiveRatePct)}% p.a.",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = mc.mutedText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "REMAINING PRINCIPAL",
                    style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                AdaptiveMoneyText(
                    amount = loan.outstanding,
                    currency = currency,
                    hideBalances = hideBalances,
                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 22.sp),
                    color = if (isPaidOff) mc.income else MaterialTheme.colorScheme.onSurface,
                    compactThreshold = 100_000.0,
                    labelForDialog = "${loan.name} — Remaining Principal",
                    minFontSize = 15.sp
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                AdaptiveMoneyText(
                    amount = loan.emi,
                    currency = currency,
                    hideBalances = hideBalances,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    compactThreshold = 100_000.0,
                    prefix = "EMI ",
                    suffix = "/mo",
                    textAlign = TextAlign.End,
                    labelForDialog = "${loan.name} — Monthly EMI"
                )
                if (isPaidOff) {
                    Text(
                        text = "Completed",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.income,
                        textAlign = TextAlign.End,
                        maxLines = 1
                    )
                } else {
                    val tenure = breakdown?.tenureLabel
                    if (!tenure.isNullOrBlank()) {
                        Text(
                            text = "$tenure left",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                            textAlign = TextAlign.End,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = due.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (due.daysUntil <= 3) mc.warning else mc.mutedText,
                        textAlign = TextAlign.End,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        AnimatedProgressBar(
            fraction = paidFraction,
            color = if (isPaidOff) mc.income else MaterialTheme.colorScheme.primary,
            height = 7.dp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = paidPctText,
                style = MaterialTheme.typography.labelSmall,
                color = mc.mutedText
            )
            val extraInt = breakdown?.remainingInterest ?: 0.0
            if (!isPaidOff && extraInt > 0.0) {
                Text(
                    text = "+${MoneyUtils.displayMoney(extraInt, currency, hideBalances, compact = true)} interest left",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = mc.warning
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Phase 4: Pay EMI is the ONLY filled primary button; secondary actions are neutral text buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isPaidOff) {
                Button(
                    onClick = onPayEmi,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("loan_pay_emi_${loan.id}")
                ) {
                    Text(
                        text = "Pay EMI",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            LoanSecondaryActionChip(
                label = "Prepay",
                onClick = onPrepay,
                modifier = Modifier
                    .weight(1f)
                    .testTag("loan_prepay_${loan.id}")
            )
            LoanSecondaryActionChip(
                label = "Details",
                onClick = onDetails,
                modifier = Modifier
                    .weight(1f)
                    .testTag("loan_details_${loan.id}")
            )
            LoanSecondaryActionChip(
                label = "Edit",
                onClick = onEdit,
                modifier = Modifier
                    .weight(0.85f)
                    .testTag("loan_edit_${loan.id}")
            )
        }
    }
}

@Composable
private fun LoanSecondaryActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = mc.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExpandableFintechCreditCard(
    card: CreditCardEntity,
    accentColor: Color,
    currency: String,
    hideBalances: Boolean,
    expanded: Boolean,
    isDeleteArmed: Boolean,
    onToggleExpand: () -> Unit,
    onSpend: () -> Unit,
    onPayBill: () -> Unit,
    onAddDue: () -> Unit,
    onDetails: () -> Unit,
    onEdit: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val due = remember(card.dueDay) { MoneyUtils.dueInfo(card.dueDay) }
    val utilRatio = if (card.creditLimit > 0.0) (card.outstanding / card.creditLimit).toFloat().coerceIn(0f, 1f) else 0f
    val utilColor = when {
        utilRatio >= 0.75f -> mc.danger
        utilRatio >= 0.35f -> mc.warning
        else -> mc.income
    }

    FintechCard(
        contentPadding = 0.dp,
        modifier = Modifier
            .animateContentSize()
            .testTag("credit_card_${card.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreditCard,
                    contentDescription = card.name,
                    tint = accentColor,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = card.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (card.last4.isNotBlank()) {
                        Text(
                            text = "••${card.last4}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = mc.mutedText
                        )
                    }
                }
                if (card.creditLimit > 0.0) {
                    AnimatedProgressBar(
                        fraction = utilRatio,
                        color = utilColor,
                        height = 5.dp
                    )
                }
                Text(
                    text = buildString {
                        if (card.creditLimit > 0.0) {
                            append("${(utilRatio * 100f).roundToInt()}% of ${MoneyUtils.displayMoney(card.creditLimit, currency, hideBalances, compact = true)} · ")
                        }
                        append("Due ${due.label}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (card.outstanding > 0.0 && due.daysUntil <= 3) mc.warning else mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                AdaptiveMoneyText(
                    amount = card.outstanding,
                    currency = currency,
                    hideBalances = hideBalances,
                    style = MoneyTextStyles.rowAmount.copy(fontSize = 15.sp),
                    color = if (card.outstanding > 0.0) mc.danger else mc.income,
                    compactThreshold = 100_000.0,
                    labelForDialog = "${card.name} — Outstanding Due"
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse card" else "Expand card",
                    tint = mc.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(mc.surfacePill.copy(alpha = 0.55f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onSpend)
                            .testTag("card_spend_${card.id}"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Spend",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    LoanSecondaryActionChip(
                        label = "Pay Bill",
                        onClick = onPayBill,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("card_pay_${card.id}")
                    )
                    LoanSecondaryActionChip(
                        label = "Add Due",
                        onClick = onAddDue,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LoanSecondaryActionChip(
                        label = "Details",
                        onClick = onDetails,
                        modifier = Modifier.weight(1f)
                    )
                    LoanSecondaryActionChip(
                        label = "Edit",
                        onClick = onEdit,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onDeleteClick),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDeleteArmed) mc.danger else mc.danger.copy(alpha = 0.14f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (isDeleteArmed) "Confirm?" else "Delete",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isDeleteArmed) Color.White else mc.danger
                            )
                        }
                    }
                }
            }
        }
    }
}
