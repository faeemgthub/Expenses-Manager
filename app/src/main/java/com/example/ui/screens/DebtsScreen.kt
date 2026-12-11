package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CreditCardEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.sheets.LoanDetailSheetContent
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

sealed class DebtSheetState {
    data object ChooseType : DebtSheetState()
    data class EditAccount(val account: com.example.data.AccountEntity?) : DebtSheetState()
    data class EditLoan(val loan: LoanEntity?) : DebtSheetState()
    data class LoanDetail(val loanId: Long) : DebtSheetState()
    data class EditCard(val card: CreditCardEntity?) : DebtSheetState()
    data class PayEmi(val loan: LoanEntity) : DebtSheetState()
    data class PayCard(val card: CreditCardEntity) : DebtSheetState()
    data class AddCardOutstanding(val card: CreditCardEntity) : DebtSheetState()
    data class CardDetail(val cardId: Long) : DebtSheetState()
    data object AddIou : DebtSheetState()
    data class SettleIou(val iou: IouEntity) : DebtSheetState()
}

private val CARD_GRADIENTS = listOf(
    listOf(Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF2C5364)),
    listOf(Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF4338CA)),
    listOf(Color(0xFF1F1C2C), Color(0xFF3A2D46), Color(0xFF594157)),
    listOf(Color(0xFF064E3B), Color(0xFF0F766E), Color(0xFF115E59))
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
    onSaveLoan: (LoanEntity) -> Unit,
    onDeleteLoan: (Long) -> Unit,
    onPayEmi: (LoanEntity, Double, Double, String) -> Unit,
    onSaveCard: (CreditCardEntity) -> Unit,
    onDeleteCard: (Long) -> Unit,
    onPayCard: (CreditCardEntity, Double, Boolean, String) -> Unit,
    onAddCardOutstanding: (CreditCardEntity, Double, String, String, String, Boolean) -> Unit,
    onAddIou: (String, Double, Boolean, String, String, String) -> Unit,
    onSettleIou: (IouEntity, String) -> Unit,
    onDeleteIou: (IouEntity) -> Unit,
    onAdjustBalances: () -> Unit,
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

    val totalLoans = uiState.loans.sumOf { it.outstanding }
    val totalCards = uiState.cards.sumOf { it.outstanding }
    val totalCardLimit = uiState.cards.sumOf { it.creditLimit }
    val monthlyEmi = uiState.loans.filter { it.outstanding > 0 }.sumOf { it.emi }
    val loanBreakdowns = remember(uiState.loans) {
        uiState.loans.associate { loan ->
            loan.id to MoneyUtils.calculateLoanBreakdown(
                originalAmount = loan.originalAmount,
                outstanding = loan.outstanding,
                emi = loan.emi,
                annualRatePct = loan.interestRate
            )
        }
    }
    val totalLoanOriginal = uiState.loans.filter { it.originalAmount > 0.0 }.sumOf { it.originalAmount }
    val totalLoanOutstandingWithOrig = uiState.loans.filter { it.originalAmount > 0.0 }.sumOf { it.outstanding }
    val overallLoanRemainingPct = if (totalLoanOriginal > 0.0) {
        (totalLoanOutstandingWithOrig / totalLoanOriginal * 100.0).coerceIn(0.0, 100.0)
    } else null
    val totalExtraInterestLeft = loanBreakdowns.values.sumOf { it.remainingInterest ?: 0.0 }
    val unsettledIous = uiState.ious.filter { !it.isSettled }
    val toReceive = unsettledIous.filter { it.isLent }.sumOf { it.amount }
    val toPay = unsettledIous.filter { !it.isLent }.sumOf { it.amount }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (alerts.isNotEmpty()) {
            item(key = "alerts") {
                Column { alerts.forEach { AlertBanner(it) } }
            }
        }

        // Bank & Cash Wallets Section
        item(key = "wallets_overview") {
            val totalLiquid = uiState.accounts.sumOf { it.balance }
            MoneyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bank & cash balances", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                        Text(
                            text = MoneyUtils.displayMoney(totalLiquid, uiState.currency, uiState.hideBalances),
                            style = com.example.ui.theme.MoneyTextStyles.kpiAmount,
                            color = if (totalLiquid < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onAdjustBalances,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("accounts_adjust_balances_btn")
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Adjust", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = { onOpenSheet(DebtSheetState.EditAccount(null)) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("accounts_add_wallet_btn")
                        ) {
                            Text("+ Add", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                uiState.accounts.forEachIndexed { idx, acc ->
                    if (idx > 0) HorizontalDivider(color = mc.dividerLine, modifier = Modifier.padding(vertical = 6.dp))
                    val isCash = acc.name.contains("cash", ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenSheet(DebtSheetState.EditAccount(acc)) }
                            .padding(vertical = 4.dp),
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
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(mc.surfacePill),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isCash) Icons.Rounded.Payments else Icons.Rounded.AccountBalance,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(acc.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = MoneyUtils.displayMoney(acc.balance, uiState.currency, uiState.hideBalances),
                            style = com.example.ui.theme.MoneyTextStyles.rowAmount
                        )
                    }
                }
            }
        }

        // Total Owed Summary
        item(key = "summary") {
            MoneyCard {
                Text("Total owed", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = MoneyUtils.displayMoney(totalLoans + totalCards, uiState.currency, uiState.hideBalances),
                    style = com.example.ui.theme.MoneyTextStyles.kpiAmount,
                    modifier = Modifier.testTag("total_owed_amount")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Loans", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                if (overallLoanRemainingPct != null && totalLoans > 0.0) {
                                    Text(
                                        text = "${String.format(Locale.US, "%.0f%%", overallLoanRemainingPct)} left",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Text(
                                MoneyUtils.displayMoney(totalLoans, uiState.currency, uiState.hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.metricTileAmount
                            )
                            Text(
                                "EMI ${MoneyUtils.displayMoney(monthlyEmi, uiState.currency, uiState.hideBalances)}/mo",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (totalExtraInterestLeft > 0.5) {
                                Text(
                                    text = "+${MoneyUtils.displayMoney(totalExtraInterestLeft, uiState.currency, uiState.hideBalances)} extra int.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF59E0B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Credit Cards", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            Text(
                                MoneyUtils.displayMoney(totalCards, uiState.currency, uiState.hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.metricTileAmount
                            )
                            val utilText = if (totalCardLimit > 0) "${(totalCards / totalCardLimit * 100).roundToInt()}% of limit" else "${uiState.cards.size} card(s)"
                            Text(utilText, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        }
                    }
                }
            }
        }

        // Credit Cards Section (Promoted with sleek visual bank card design!)
        item(key = "cards_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Credit cards",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = com.example.ui.theme.OutfitDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.86f),
                    modifier = Modifier.padding(start = 6.dp)
                )
                TextButton(
                    onClick = { onOpenSheet(DebtSheetState.EditCard(null)) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("debts_add_card_inline")
                ) {
                    Text("+ Add card", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (uiState.cards.isEmpty()) {
            item(key = "cards_empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.CreditCard,
                    title = "No credit cards yet.",
                    subtitle = "Add a card to log card spends, track outstanding, utilisation, and bill due dates."
                )
            }
        } else {
            itemsIndexed(uiState.cards, key = { _, c -> "card_${c.id}" }) { idx, card ->
                VisualCreditCardItem(
                    card = card,
                    currency = uiState.currency,
                    hideBalances = uiState.hideBalances,
                    txCount = uiState.transactionsForCard(card.id).size,
                    gradientColors = CARD_GRADIENTS[idx % CARD_GRADIENTS.size],
                    isArmedDelete = armedDeleteId == card.id,
                    onCardTap = { onOpenSheet(DebtSheetState.CardDetail(card.id)) },
                    onSpend = { onSpendOnCard(card) },
                    onAddOutstanding = { onOpenSheet(DebtSheetState.AddCardOutstanding(card)) },
                    onPayBill = { onOpenSheet(DebtSheetState.PayCard(card)) },
                    onEdit = { onOpenSheet(DebtSheetState.EditCard(card)) },
                    onDelete = {
                        if (armedDeleteId == card.id) {
                            armedDeleteId = null
                            onDeleteCard(card.id)
                        } else armedDeleteId = card.id
                    }
                )
            }
        }

        // Loans Header & List
        item(key = "loans_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Loans",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = com.example.ui.theme.OutfitDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.86f),
                    modifier = Modifier.padding(start = 6.dp)
                )
                TextButton(
                    onClick = { onOpenSheet(DebtSheetState.EditLoan(null)) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("+ Add loan", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (uiState.loans.isEmpty()) {
            item(key = "loans_empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.AccountBalance,
                    title = "No loans added.",
                    subtitle = "Track EMIs, interest rates, and remaining payoff months."
                )
            }
        } else {
            items(uiState.loans, key = { "loan_${it.id}" }) { loan ->
                val breakdown = loanBreakdowns[loan.id] ?: MoneyUtils.calculateLoanBreakdown(
                    originalAmount = loan.originalAmount,
                    outstanding = loan.outstanding,
                    emi = loan.emi,
                    annualRatePct = loan.interestRate
                )
                val due = MoneyUtils.dueInfo(loan.dueDay)
                val isArmed = armedDeleteId == loan.id
                val remPctLabel = String.format(Locale.US, "%.1f%%", breakdown.remainingPct)
                val paidPctLabel = String.format(Locale.US, "%.1f%%", breakdown.paidPct)
                val extraPctLabel = String.format(Locale.US, "%.1f%%", breakdown.extraInterestPctOfRemaining)
                val warmAmber = Color(0xFFF59E0B)

                MoneyCard(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onOpenSheet(DebtSheetState.LoanDetail(loan.id)) }
                        .testTag("loan_card_${loan.id}")
                ) {
                    // Header: Name + Rate/EMI + Outstanding & Remaining % Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = loan.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "EMI ${MoneyUtils.displayMoney(loan.emi, uiState.currency, uiState.hideBalances)}" +
                                    if (loan.interestRate > 0) " · ${loan.interestRate}% p.a." else " · 0% interest",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                            Text(
                                text = if (loan.outstanding > 0) due.label else "Fully repaid 🎉",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (loan.outstanding > 0 && due.daysUntil <= 3) mc.danger else mc.mutedText
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = MoneyUtils.displayMoney(loan.outstanding, uiState.currency, uiState.hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.metricTileAmount
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (loan.outstanding <= 0.0) {
                                Surface(
                                    shape = CircleShape,
                                    color = mc.income.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "0% left · Paid",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = mc.income,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            } else if (breakdown.hasOriginalAmount) {
                                val remTint = when {
                                    breakdown.remainingPct > 70.0 -> warmAmber
                                    breakdown.remainingPct > 35.0 -> MaterialTheme.colorScheme.primary
                                    else -> mc.income
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = remTint.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "$remPctLabel remaining",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = remTint,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Progress details of Remaining Outstanding vs Repaid
                    if (breakdown.hasOriginalAmount) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$paidPctLabel repaid",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (loan.outstanding <= 0.0) mc.income else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "$remPctLabel outstanding left",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = mc.mutedText
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        AnimatedProgressBar(
                            fraction = (breakdown.paidPct / 100.0).toFloat(),
                            color = if (loan.outstanding <= 0.0) mc.income else MaterialTheme.colorScheme.primary,
                            height = 8.dp
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Paid ${MoneyUtils.displayMoney(breakdown.paidPrincipal, uiState.currency, uiState.hideBalances)} of ${MoneyUtils.displayMoney(loan.originalAmount, uiState.currency, uiState.hideBalances)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (loan.outstanding > 0.0 && breakdown.payoffDateLabel != null && breakdown.tenureLabel != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${breakdown.tenureLabel} · ${breakdown.payoffDateLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    } else if (loan.outstanding > 0.0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Set original amount in Edit for % progress",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText,
                                modifier = Modifier.weight(1f)
                            )
                            if (breakdown.payoffDateLabel != null && breakdown.tenureLabel != null) {
                                Text(
                                    text = "${breakdown.tenureLabel} · ${breakdown.payoffDateLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // Key Loan Interest & Payoff Insights Strip
                    if (loan.outstanding > 0.0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        if (!breakdown.emiCoversInterest && loan.interestRate > 0.0 && loan.emi > 0.0) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = mc.danger.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.30f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = "EMI warning",
                                        tint = mc.danger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "EMI doesn't cover monthly interest (${MoneyUtils.displayMoney(breakdown.monthlyInterestNow, uiState.currency, uiState.hideBalances)}/mo). Tap Details to review.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.danger
                                    )
                                }
                            }
                        } else if (breakdown.remainingInterest != null && breakdown.totalRemainingPayable != null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = mc.surfacePill
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Extra interest",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText
                                            )
                                            Text(
                                                text = MoneyUtils.displayMoney(breakdown.remainingInterest, uiState.currency, uiState.hideBalances),
                                                style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                                                color = if (breakdown.remainingInterest > 0.0) warmAmber else mc.income,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "+$extraPctLabel of balance",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Total to pay",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText
                                            )
                                            Text(
                                                text = MoneyUtils.displayMoney(breakdown.totalRemainingPayable, uiState.currency, uiState.hideBalances),
                                                style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val emisLeftLabel = breakdown.monthsRemaining?.let { "$it EMIs left" } ?: ""
                                            if (emisLeftLabel.isNotEmpty()) {
                                                Text(
                                                    text = emisLeftLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    if (loan.interestRate > 0.0) {
                                        HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.7f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Next EMI: ${MoneyUtils.displayMoney(breakdown.nextEmiInterest, uiState.currency, uiState.hideBalances)} int · ${MoneyUtils.displayMoney(breakdown.nextEmiPrincipal, uiState.currency, uiState.hideBalances)} prin",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${MoneyUtils.displayMoney(breakdown.dailyInterestCost, uiState.currency, uiState.hideBalances)}/day",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMono,
                                                fontWeight = FontWeight.SemiBold,
                                                color = warmAmber
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (loan.outstanding > 0) {
                            FilledTonalButton(
                                onClick = { onOpenSheet(DebtSheetState.PayEmi(loan)) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("loan_pay_emi_btn_${loan.id}")
                            ) {
                                Text("Pay EMI", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        OutlinedButton(
                            onClick = { onOpenSheet(DebtSheetState.LoanDetail(loan.id)) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("loan_details_btn_${loan.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Insights,
                                contentDescription = "View loan details",
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Details", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = { onOpenSheet(DebtSheetState.EditLoan(loan)) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                if (isArmed) {
                                    armedDeleteId = null
                                    onDeleteLoan(loan.id)
                                } else armedDeleteId = loan.id
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isArmed) "Sure?" else "Delete",
                                color = if (isArmed) mc.danger else mc.mutedText,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        // IOUs Section
        item(key = "ious_hdr") { SectionHeading("IOUs") }
        item(key = "iou_summary") {
            MoneyCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("To receive", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                    Text(
                        MoneyUtils.displayMoney(toReceive, uiState.currency, uiState.hideBalances),
                        style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                        color = mc.income
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("To pay", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                    Text(
                        MoneyUtils.displayMoney(toPay, uiState.currency, uiState.hideBalances),
                        style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                        color = mc.danger
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = mc.dividerLine)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Net", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                    Text(
                        MoneyUtils.displayMoney(toReceive - toPay, uiState.currency, uiState.hideBalances),
                        style = com.example.ui.theme.MoneyTextStyles.rowAmount
                    )
                }
            }
        }

        items(unsettledIous, key = { "iou_${it.id}" }) { iou ->
            MoneyCard(contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(iou.person, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = (if (iou.isLent) "Lent" else "Borrowed") +
                                (if (iou.note.isNotBlank()) " · ${iou.note}" else "") + " · ${iou.date}",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Text(
                        text = MoneyUtils.displayMoney(iou.amount, uiState.currency, uiState.hideBalances),
                        style = com.example.ui.theme.MoneyTextStyles.rowAmount
                    )
                    TextButton(onClick = { onOpenSheet(DebtSheetState.SettleIou(iou)) }) {
                        Text("Settle")
                    }
                    TextButton(onClick = { onDeleteIou(iou) }) {
                        Text("✕", color = mc.mutedText)
                    }
                }
            }
        }

        item(key = "add_iou_btn") {
            FilledTonalButton(
                onClick = { onOpenSheet(DebtSheetState.AddIou) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier.testTag("add_iou_button")
            ) {
                Text("+ Add IOU", fontWeight = FontWeight.SemiBold)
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
                onSaveLoan = { onSaveLoan(it); onDismissSheet() },
                onPayEmi = { loan, emi, extra, dt -> onPayEmi(loan, emi, extra, dt); onDismissSheet() },
                onSaveCard = { onSaveCard(it); onDismissSheet() },
                onPayCard = { card, amt, log, fromAcc -> onPayCard(card, amt, log, fromAcc); onDismissSheet() },
                onAddCardOutstanding = { card, amt, note, cat, dt, recTx ->
                    onAddCardOutstanding(card, amt, note, cat, dt, recTx)
                    onDismissSheet()
                },
                onAddIou = { who, amt, lent, note, dt, acc -> onAddIou(who, amt, lent, note, dt, acc); onDismissSheet() },
                onSettleIou = { iou, acc -> onSettleIou(iou, acc); onDismissSheet() },
                onDismiss = onDismissSheet
            )
        }
    }
}

@Composable
private fun VisualCreditCardItem(
    card: CreditCardEntity,
    currency: String,
    hideBalances: Boolean,
    txCount: Int,
    gradientColors: List<Color>,
    isArmedDelete: Boolean,
    onCardTap: () -> Unit,
    onSpend: () -> Unit,
    onAddOutstanding: () -> Unit,
    onPayBill: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val util = if (card.creditLimit > 0) (card.outstanding / card.creditLimit).toFloat() else null
    val due = MoneyUtils.dueInfo(card.dueDay)
    val utilColor = when {
        util == null -> Color(0xFF2DD4BF)
        util > 0.7f -> Color(0xFFF87171)
        util > 0.35f -> Color(0xFFFBBF24)
        else -> Color(0xFF34D399)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = mc.cardBackground,
        shadowElevation = if (mc.isDark) 6.dp else 4.dp
    ) {
        Column {
            // Bank-card metallic upper visual
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(Brush.linearGradient(gradientColors))
                    .clickable(onClick = onCardTap)
                    .drawBehind {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.08f),
                            radius = size.width * 0.36f,
                            center = Offset(size.width * 0.92f, size.height * 0.12f),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.05f),
                            radius = size.width * 0.22f,
                            center = Offset(size.width * 0.86f, size.height * 0.85f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    .padding(18.dp)
                    .testTag("credit_card_visual_${card.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // EMV Metallic Chip
                        Box(
                            modifier = Modifier
                                .size(width = 34.dp, height = 24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    Brush.linearGradient(listOf(Color(0xFFFDE68A), Color(0xFFD97706)))
                                )
                        )
                        Column {
                            Text(
                                text = card.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (card.last4.isNotBlank()) "•••• •••• •••• ${card.last4}" else "CREDIT CARD",
                                fontFamily = JetBrainsMono,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }

                    // Due Date Badge
                    Surface(
                        shape = CircleShape,
                        color = if (card.outstanding > 0 && due.daysUntil <= 3) Color(0xFFEF4444) else Color.White.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (card.outstanding > 0) due.label.substringBefore(" ·") else "Paid",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = "OUTSTANDING BALANCE",
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        Text(
                            text = MoneyUtils.displayMoney(card.outstanding, currency, hideBalances),
                            style = com.example.ui.theme.MoneyTextStyles.kpiAmount,
                            color = Color.White
                        )
                    }
                    if (card.creditLimit > 0) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "AVAILABLE",
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                            Text(
                                text = MoneyUtils.displayMoney(max(0.0, card.creditLimit - card.outstanding), currency, hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                                color = Color(0xFFA7F3D0)
                            )
                        }
                    }
                }

                if (util != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AnimatedProgressBar(
                        fraction = util.coerceAtMost(1f),
                        color = utilColor,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        height = 7.dp
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${(util * 100).roundToInt()}% of ${MoneyUtils.displayMoney(card.creditLimit, currency, hideBalances)} used",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        Text(
                            text = "$txCount txns · Tap for history →",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            // 4 Quick Action Buttons Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CardMiniActionButton(
                    icon = Icons.Rounded.ShoppingBag,
                    label = "Spend",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = onSpend,
                    modifier = Modifier.weight(1f).testTag("card_spend_${card.id}")
                )
                CardMiniActionButton(
                    icon = Icons.Rounded.AddCircleOutline,
                    label = "+ Due",
                    accent = Color(0xFFF59E0B),
                    onClick = onAddOutstanding,
                    modifier = Modifier.weight(1f).testTag("card_add_due_${card.id}")
                )
                CardMiniActionButton(
                    icon = Icons.Rounded.CheckCircleOutline,
                    label = "Pay Bill",
                    accent = mc.income,
                    onClick = onPayBill,
                    modifier = Modifier.weight(1f).testTag("card_pay_${card.id}")
                )
                CardMiniActionButton(
                    icon = Icons.Rounded.History,
                    label = "Txns",
                    accent = mc.transfer,
                    onClick = onCardTap,
                    modifier = Modifier.weight(1f).testTag("card_txns_${card.id}")
                )
            }

            // Edit / Delete subtle footer
            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = 14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onEdit) {
                    Text("Edit card", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onDelete) {
                    Text(
                        text = if (isArmedDelete) "Tap again to delete" else "Delete",
                        color = if (isArmedDelete) mc.danger else mc.mutedText,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun CardMiniActionButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DebtBottomSheetHost(
    sheet: DebtSheetState,
    uiState: ExpenseUiState,
    onSelectType: (DebtSheetState) -> Unit,
    onSpendOnCard: (CreditCardEntity) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onSaveAccount: (Long?, String, Double) -> Unit,
    onSaveLoan: (LoanEntity) -> Unit,
    onPayEmi: (LoanEntity, Double, Double, String) -> Unit,
    onSaveCard: (CreditCardEntity) -> Unit,
    onPayCard: (CreditCardEntity, Double, Boolean, String) -> Unit,
    onAddCardOutstanding: (CreditCardEntity, Double, String, String, String, Boolean) -> Unit,
    onAddIou: (String, Double, Boolean, String, String, String) -> Unit,
    onSettleIou: (IouEntity, String) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (sheet) {
            is DebtSheetState.ChooseType -> {
                Text("Add Account, Card or Loan", style = MaterialTheme.typography.headlineSmall)
                PrimaryActionButton(
                    text = "Add a credit card",
                    onClick = { onSelectType(DebtSheetState.EditCard(null)) },
                    modifier = Modifier.testTag("choose_add_card")
                )
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditAccount(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_account")
                ) {
                    Text("Add a bank / cash account", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditLoan(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_loan")
                ) {
                    Text("Add a loan", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
            is DebtSheetState.EditAccount -> {
                var name by remember(sheet.account) { mutableStateOf(sheet.account?.name ?: "") }
                var bal by remember(sheet.account) { mutableStateOf(sheet.account?.balance?.toString() ?: "0") }
                var err by remember { mutableStateOf("") }
                Text(
                    text = if (sheet.account == null) "New account" else "Edit account",
                    style = MaterialTheme.typography.headlineSmall
                )
                MoneyTextField(name, { name = it }, "Account name", placeholder = "Main Bank, Savings, Cash")
                MoneyTextField(bal, { bal = it }, "Current balance", keyboardType = KeyboardType.Decimal)
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val b = bal.toDoubleOrNull()
                    if (name.isBlank() || b == null) err = "Enter an account name and valid balance."
                    else onSaveAccount(sheet.account?.id, name.trim(), b)
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
            is DebtSheetState.LoanDetail -> {
                val loan = uiState.loans.firstOrNull { it.id == sheet.loanId }
                if (loan == null) {
                    Text("Loan not found", color = mc.mutedText)
                } else {
                    LoanDetailSheetContent(
                        loan = loan,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        onPayEmi = { onSelectType(DebtSheetState.PayEmi(loan)) },
                        onEditLoan = { onSelectType(DebtSheetState.EditLoan(loan)) },
                        onClose = onDismiss
                    )
                }
            }
            is DebtSheetState.CardDetail -> {
                val card = uiState.cards.firstOrNull { it.id == sheet.cardId }
                if (card == null) {
                    Text("Card not found", color = mc.mutedText)
                } else {
                    val cardTxs = uiState.transactionsForCard(card.id)
                    val curMonthKey = MoneyUtils.yearMonthKey(uiState.viewYear, uiState.viewMonth)
                    val monthCardSpend = cardTxs.filter { it.paymentMode == "c:${card.id}" && it.date.startsWith(curMonthKey) }
                        .sumOf { it.amount }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = card.name + if (card.last4.isNotBlank()) " ••${card.last4}" else "",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Due ${MoneyUtils.formatMoney(card.outstanding, uiState.currency)} · This month ${MoneyUtils.formatMoney(monthCardSpend, uiState.currency)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onSpendOnCard(card) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Spend") }
                        OutlinedButton(
                            onClick = { onSelectType(DebtSheetState.AddCardOutstanding(card)) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Due") }
                        OutlinedButton(
                            onClick = { onSelectType(DebtSheetState.PayCard(card)) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("Pay") }
                    }

                    HorizontalDivider(color = mc.dividerLine)
                    Text(
                        text = "Card transactions (${cardTxs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = mc.mutedText
                    )

                    if (cardTxs.isEmpty()) {
                        EmptyStateBox(
                            icon = Icons.Rounded.ReceiptLong,
                            title = "No transactions on this card yet.",
                            subtitle = "Tap + Spend to log an expense directly to this card."
                        )
                    } else {
                        cardTxs.forEach { tx ->
                            val cat = uiState.categoryInfo(tx.category)
                            val isPayment = tx.tags.contains("card-payment")
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onEditTransaction(tx) },
                                shape = RoundedCornerShape(16.dp),
                                color = mc.surfacePill
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(parseHexColor(cat.colorHex).copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(if (isPayment) "✅" else cat.emoji, fontSize = 18.sp)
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
                                            text = "${tx.date} · ${if (isPayment) "Bill payment" else tx.category}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                    }
                                    Text(
                                        text = (if (isPayment) "−" else "+") + MoneyUtils.formatMoney(tx.amount, uiState.currency),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPayment) mc.income else mc.danger
                                    )
                                    IconButton(
                                        onClick = { onDeleteTransaction(tx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Delete",
                                            tint = mc.mutedText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Close", color = mc.mutedText)
                    }
                }
            }
            is DebtSheetState.AddCardOutstanding -> {
                val catNames = uiState.categories.map { it.name }
                var amountText by remember { mutableStateOf("") }
                var note by remember { mutableStateOf("") }
                var recordAsTx by remember { mutableStateOf(true) }
                var selectedCat by remember { mutableStateOf(catNames.firstOrNull() ?: "Shopping") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var err by remember { mutableStateOf("") }

                Text("Add to ${sheet.card.name}", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Current outstanding: ${MoneyUtils.formatMoney(sheet.card.outstanding, uiState.currency)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                MoneyTextField(
                    value = amountText,
                    onValueChange = { amountText = it; err = "" },
                    label = "Amount to add (math allowed)",
                    placeholder = "e.g. 2450"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(checked = recordAsTx, onCheckedChange = { recordAsTx = it })
                    Column {
                        Text("Record as an expense transaction", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Uncheck to only increase card outstanding (e.g. fees or previous due)",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
                if (recordAsTx) {
                    MoneyTextField(note, { note = it }, "Merchant / Note", placeholder = "e.g. Amazon, Annual fee")
                    MoneyDropdown(
                        label = "Category",
                        selectedLabel = selectedCat,
                        options = catNames,
                        onSelect = { selectedCat = catNames[it] }
                    )
                    QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton(
                    text = if (recordAsTx) "Add Card Charge" else "Increase Outstanding",
                    onClick = {
                        val a = MoneyUtils.evalMathExpression(amountText)
                        if (a == null || a <= 0) err = "Enter an amount greater than 0."
                        else onAddCardOutstanding(sheet.card, a, note.trim(), selectedCat, date, recordAsTx)
                    },
                    modifier = Modifier.testTag("confirm_add_card_due")
                )
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.EditLoan -> {
                val o = sheet.loan
                var name by remember { mutableStateOf(o?.name ?: "") }
                var orig by remember { mutableStateOf(o?.originalAmount?.takeIf { it > 0 }?.toString() ?: "") }
                var out by remember { mutableStateOf(o?.outstanding?.toString() ?: "") }
                var emi by remember { mutableStateOf(o?.emi?.toString() ?: "") }
                var rate by remember { mutableStateOf(o?.interestRate?.takeIf { it > 0 }?.toString() ?: "") }
                var day by remember { mutableStateOf(o?.dueDay?.toString() ?: "") }
                var err by remember { mutableStateOf("") }

                Text(if (o != null) "Edit loan" else "Add loan", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(name, { name = it }, "Loan name", placeholder = "Home loan")
                MoneyTextField(orig, { orig = it }, "Original amount (optional)", keyboardType = KeyboardType.Decimal)
                MoneyTextField(out, { out = it }, "Outstanding amount", keyboardType = KeyboardType.Decimal)
                MoneyTextField(emi, { emi = it }, "Monthly EMI", keyboardType = KeyboardType.Decimal)
                MoneyTextField(rate, { rate = it }, "Interest rate % per year (optional)", keyboardType = KeyboardType.Decimal)
                MoneyTextField(day, { day = it }, "EMI day of month (1–31)", keyboardType = KeyboardType.Number)
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val outVal = out.toDoubleOrNull()
                    val emiVal = emi.toDoubleOrNull()
                    val dayVal = day.toIntOrNull()
                    when {
                        name.isBlank() || outVal == null || outVal < 0 -> err = "Enter a name and the outstanding amount."
                        dayVal == null || dayVal !in 1..31 -> err = "Day must be between 1 and 31."
                        emiVal == null || emiVal <= 0 -> err = "Enter the monthly EMI."
                        else -> onSaveLoan(
                            LoanEntity(
                                id = o?.id ?: System.currentTimeMillis(),
                                name = name.trim(),
                                originalAmount = orig.toDoubleOrNull() ?: 0.0,
                                outstanding = outVal,
                                emi = emiVal,
                                interestRate = rate.toDoubleOrNull() ?: 0.0,
                                dueDay = dayVal
                            )
                        )
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.EditCard -> {
                val o = sheet.card
                var name by remember { mutableStateOf(o?.name ?: "") }
                var last4 by remember { mutableStateOf(o?.last4 ?: "") }
                var limit by remember { mutableStateOf(o?.creditLimit?.takeIf { it > 0 }?.toString() ?: "") }
                var out by remember { mutableStateOf(o?.outstanding?.toString() ?: "0") }
                var day by remember { mutableStateOf(o?.dueDay?.toString() ?: "15") }
                var err by remember { mutableStateOf("") }

                Text(if (o != null) "Edit credit card" else "Add credit card", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(name, { name = it }, "Card name", placeholder = "HDFC Regalia")
                MoneyTextField(last4, { last4 = it.filter(Char::isDigit).take(4) }, "Last 4 digits (optional)", placeholder = "1234", keyboardType = KeyboardType.Number)
                MoneyTextField(limit, { limit = it }, "Credit limit", placeholder = "100000", keyboardType = KeyboardType.Decimal)
                MoneyTextField(out, { out = it }, "Current outstanding amount", placeholder = "0", keyboardType = KeyboardType.Decimal)
                MoneyTextField(day, { day = it }, "Bill due day of month (1–31)", placeholder = "15", keyboardType = KeyboardType.Number)
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val outVal = out.toDoubleOrNull()
                    val dayVal = day.toIntOrNull()
                    when {
                        name.isBlank() || outVal == null || outVal < 0 -> err = "Enter a name and the outstanding amount."
                        dayVal == null || dayVal !in 1..31 -> err = "Day must be between 1 and 31."
                        else -> onSaveCard(
                            CreditCardEntity(
                                id = o?.id ?: System.currentTimeMillis(),
                                name = name.trim(),
                                last4 = last4,
                                creditLimit = limit.toDoubleOrNull() ?: 0.0,
                                outstanding = outVal,
                                dueDay = dayVal
                            )
                        )
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.PayEmi -> {
                var emiAmt by remember { mutableStateOf(sheet.loan.emi.toString()) }
                var extraAmt by remember { mutableStateOf("0") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var err by remember { mutableStateOf("") }

                Text("Pay EMI: ${sheet.loan.name}", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(emiAmt, { emiAmt = it }, "EMI amount", keyboardType = KeyboardType.Decimal)
                MoneyTextField(extraAmt, { extraAmt = it }, "Extra prepayment (optional)", keyboardType = KeyboardType.Decimal)
                QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Confirm payment", onClick = {
                    val a = emiAmt.toDoubleOrNull()
                    val x = extraAmt.toDoubleOrNull() ?: 0.0
                    if (a == null || a <= 0) err = "Enter the EMI amount."
                    else onPayEmi(sheet.loan, a, max(0.0, x), date.ifBlank { MoneyUtils.todayYmd() })
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.PayCard -> {
                val bankOptions = remember(uiState.accounts) { uiState.bankAccountOptionsOnly() }
                var payAmt by remember { mutableStateOf(sheet.card.outstanding.toString()) }
                var paidFromKey by remember(bankOptions) { mutableStateOf(bankOptions.firstOrNull()?.key ?: "") }
                var logLedger by remember { mutableStateOf(true) }
                var err by remember { mutableStateOf("") }

                Text("Pay ${sheet.card.name}", style = MaterialTheme.typography.headlineSmall)
                Text("Outstanding ${MoneyUtils.formatMoney(sheet.card.outstanding, uiState.currency)}", color = mc.mutedText)
                MoneyTextField(payAmt, { payAmt = it }, "Payment amount", keyboardType = KeyboardType.Decimal)
                if (bankOptions.isNotEmpty()) {
                    AccountSelectorButtons(
                        label = "Pay from account",
                        options = bankOptions,
                        selectedKey = paidFromKey,
                        onSelect = { paidFromKey = it }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = logLedger, onCheckedChange = { logLedger = it })
                    Text("Also log this payment in the ledger as a Bills entry", style = MaterialTheme.typography.bodyMedium)
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Record payment", onClick = {
                    val a = payAmt.toDoubleOrNull()
                    if (a == null || a <= 0) err = "Enter an amount greater than 0."
                    else onPayCard(sheet.card, a, logLedger, paidFromKey)
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.AddIou -> {
                val options = uiState.accountOptions()
                var isLent by remember { mutableStateOf(true) }
                var person by remember { mutableStateOf("") }
                var amount by remember { mutableStateOf("") }
                var note by remember { mutableStateOf("") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var accKey by remember(options) {
                    mutableStateOf(
                        if (options.any { it.key == uiState.prefs.lastPaymentMode }) uiState.prefs.lastPaymentMode
                        else options.firstOrNull()?.key ?: ""
                    )
                }
                var err by remember { mutableStateOf("") }

                Text("New IOU", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillChip("Lent (they owe me)", isLent, { isLent = true })
                    PillChip("Borrowed (I owe)", !isLent, { isLent = false })
                }
                MoneyTextField(person, { person = it }, "Person", placeholder = "Alex")
                MoneyTextField(amount, { amount = it }, "Amount (math allowed)")
                MoneyTextField(note, { note = it }, "Note (optional)")
                QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                if (options.isNotEmpty()) {
                    AccountSelectorButtons("Account used", options, accKey, { accKey = it })
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Add", onClick = {
                    val a = MoneyUtils.evalMathExpression(amount)
                    if (person.isBlank() || a == null || a <= 0) err = "Enter a name and amount."
                    else onAddIou(
                        person.trim(),
                        a,
                        isLent,
                        note.trim(),
                        date.ifBlank { MoneyUtils.todayYmd() },
                        accKey
                    )
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.SettleIou -> {
                val options = uiState.accountOptions()
                var accKey by remember(options) {
                    mutableStateOf(
                        if (options.any { it.key == sheet.iou.accountKey }) sheet.iou.accountKey
                        else options.firstOrNull()?.key ?: ""
                    )
                }
                Text("Settle with ${sheet.iou.person}", style = MaterialTheme.typography.headlineSmall)
                if (options.isNotEmpty()) {
                    AccountSelectorButtons(
                        label = if (sheet.iou.isLent) "Received into" else "Paid from",
                        options = options,
                        selectedKey = accKey,
                        onSelect = { accKey = it }
                    )
                }
                PrimaryActionButton("Settle", onClick = { onSettleIou(sheet.iou, accKey) })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
        }
    }
}
