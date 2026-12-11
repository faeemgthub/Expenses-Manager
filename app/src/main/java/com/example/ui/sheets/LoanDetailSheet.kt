package com.example.ui.sheets

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LoanEntity
import com.example.domain.MoneyUtils
import com.example.ui.components.AnimatedProgressBar
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PillChip
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanDetailSheetContent(
    loan: LoanEntity,
    currency: String,
    hideBalances: Boolean,
    onPayEmi: () -> Unit,
    onEditLoan: () -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val breakdown = remember(loan) {
        MoneyUtils.calculateLoanBreakdown(
            originalAmount = loan.originalAmount,
            outstanding = loan.outstanding,
            emi = loan.emi,
            annualRatePct = loan.interestRate
        )
    }
    val due = remember(loan.dueDay) { MoneyUtils.dueInfo(loan.dueDay) }

    // Prepayment simulator input
    var extraInput by remember(loan.id) { mutableStateOf("") }
    val extraVal = extraInput.trim().toDoubleOrNull() ?: 0.0
    val prepayImpact = remember(loan, extraVal) {
        if (extraVal > 0.0 && loan.outstanding > 0.0) {
            MoneyUtils.simulateLoanPrepayment(loan.outstanding, loan.emi, loan.interestRate, extraVal)
        } else null
    }

    val remPctStr = String.format(Locale.US, "%.1f%%", breakdown.remainingPct)
    val paidPctStr = String.format(Locale.US, "%.1f%%", breakdown.paidPct)
    val extraPctStr = String.format(Locale.US, "%.1f%%", breakdown.extraInterestPctOfRemaining)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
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
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalance,
                        contentDescription = "Loan details",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = loan.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("EMI ${MoneyUtils.displayMoney(loan.emi, currency, hideBalances)}")
                            if (loan.interestRate > 0.0) append(" · ${loan.interestRate}% p.a.")
                            if (loan.outstanding > 0.0) append(" · ${due.label}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }
        }

        // Remaining Outstanding Progress Hero Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = mc.surfacePill,
            border = BorderStroke(1.dp, mc.dividerLine)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Remaining outstanding",
                            style = MaterialTheme.typography.labelMedium,
                            color = mc.mutedText
                        )
                        Text(
                            text = MoneyUtils.displayMoney(loan.outstanding, currency, hideBalances),
                            style = MoneyTextStyles.kpiAmount,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (loan.outstanding <= 0.01) mc.income.copy(alpha = 0.18f) else mc.warning.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = if (loan.outstanding <= 0.01) "0% left" else "$remPctStr left",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = JetBrainsMono,
                            color = if (loan.outstanding <= 0.01) mc.income else mc.warning,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                if (breakdown.hasOriginalAmount) {
                    AnimatedProgressBar(
                        fraction = (breakdown.paidPct / 100.0).toFloat().coerceIn(0f, 1f),
                        color = mc.income,
                        height = 10.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Paid $paidPctStr (${MoneyUtils.displayMoney(breakdown.paidPrincipal, currency, hideBalances, compact = true)})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = mc.income
                        )
                        Text(
                            text = "Of ${MoneyUtils.displayMoney(breakdown.originalPrincipal, currency, hideBalances, compact = true)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                } else {
                    Text(
                        text = "Tip: Add the original loan amount in Edit Loan to track % paid vs % remaining.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }
        }

        // Warning if EMI doesn't cover monthly interest
        if (loan.outstanding > 0.01 && !breakdown.emiCoversInterest) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = mc.danger.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = mc.danger)
                    Text(
                        text = "Monthly interest (${MoneyUtils.displayMoney(breakdown.monthlyInterestNow, currency, hideBalances)}) exceeds your current EMI (${MoneyUtils.displayMoney(loan.emi, currency, hideBalances)}). Increase EMI or check rate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Principal vs Extra Interest Stacked Breakdown Bar
        if (loan.outstanding > 0.01 && breakdown.emiCoversInterest) {
            val totalRem = breakdown.totalRemainingPayable.coerceAtLeast(1.0)
            val prinShare = (breakdown.outstanding / totalRem).toFloat().coerceIn(0.05f, 1f)
            val intShare = (breakdown.remainingInterest / totalRem).toFloat().coerceIn(0f, 0.95f)
            val animPrin by animateFloatAsState(
                targetValue = prinShare,
                animationSpec = tween(550, easing = FastOutSlowInEasing),
                label = "loan_prin_share"
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = mc.surfacePill.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, mc.dividerLine)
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
                        Text(
                            text = "Remaining payout split",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = MoneyUtils.displayMoney(breakdown.totalRemainingPayable, currency, hideBalances),
                            style = MoneyTextStyles.rowAmount,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(animPrin.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        if (intShare > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .weight((1f - animPrin).coerceAtLeast(0.01f))
                                    .fillMaxHeight()
                                    .background(mc.danger)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = "Principal ${MoneyUtils.displayMoney(breakdown.outstanding, currency, hideBalances, compact = true)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(mc.danger)
                            )
                            Text(
                                text = "Extra Interest ${MoneyUtils.displayMoney(breakdown.remainingInterest, currency, hideBalances, compact = true)} (+$extraPctStr)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = mc.danger
                            )
                        }
                    }
                }
            }
        }

        // Key Loan Insights 2x3 Grid
        if (loan.outstanding > 0.01) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LoanInsightMetricTile(
                    icon = Icons.Rounded.TrendingUp,
                    label = "Extra interest left",
                    value = if (breakdown.emiCoversInterest) MoneyUtils.displayMoney(breakdown.remainingInterest, currency, hideBalances) else "—",
                    sub = if (breakdown.emiCoversInterest) "+$extraPctStr over principal" else "EMI below interest",
                    accent = mc.danger,
                    modifier = Modifier.weight(1f)
                )
                LoanInsightMetricTile(
                    icon = Icons.Rounded.EventAvailable,
                    label = "Est. payoff date",
                    value = breakdown.payoffDateLabel,
                    sub = if (breakdown.monthsRemaining != null) "${breakdown.monthsRemaining} EMIs (${breakdown.tenureLabel})" else "Adjust EMI",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LoanInsightMetricTile(
                    icon = Icons.Rounded.PieChart,
                    label = "Next EMI interest",
                    value = MoneyUtils.displayMoney(breakdown.nextEmiInterest, currency, hideBalances),
                    sub = "Principal: ${MoneyUtils.displayMoney(breakdown.nextEmiPrincipal, currency, hideBalances)}",
                    accent = mc.warning,
                    modifier = Modifier.weight(1f)
                )
                LoanInsightMetricTile(
                    icon = Icons.Rounded.LocalFireDepartment,
                    label = "Daily interest cost",
                    value = "${MoneyUtils.displayMoney(breakdown.dailyInterestCost, currency, hideBalances)}/day",
                    sub = "${MoneyUtils.displayMoney(breakdown.monthlyInterestNow, currency, hideBalances)} this month",
                    accent = mc.danger,
                    modifier = Modifier.weight(1f)
                )
            }

            if (breakdown.fullTenureTotalInterest != null && breakdown.fullTenureTotalPayable != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = mc.surfacePill.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Estimated full-tenure extra interest",
                                style = MaterialTheme.typography.labelMedium,
                                color = mc.mutedText
                            )
                            Text(
                                text = "Total paid over full loan: ${MoneyUtils.displayMoney(breakdown.fullTenureTotalPayable, currency, hideBalances)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Text(
                            text = MoneyUtils.displayMoney(breakdown.fullTenureTotalInterest, currency, hideBalances),
                            style = MoneyTextStyles.rowAmount,
                            color = mc.warning
                        )
                    }
                }
            }
        }

        // Interactive Prepayment Savings Simulator
        if (loan.outstanding > 0.01 && breakdown.emiCoversInterest && loan.interestRate > 0.0) {
            val quickPrepay = remember(loan.emi, loan.outstanding) {
                listOf(
                    "1× EMI" to MoneyUtils.round2(loan.emi),
                    "2× EMI" to MoneyUtils.round2(loan.emi * 2.0),
                    "10%" to MoneyUtils.round2(loan.outstanding * 0.10),
                    "25%" to MoneyUtils.round2(loan.outstanding * 0.25)
                ).filter { it.second > 0.0 && it.second <= loan.outstanding }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = mc.income.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, mc.income.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Savings,
                            contentDescription = null,
                            tint = mc.income,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Prepayment savings simulator",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "See how much extra interest & time a one-time prepayment saves you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    if (quickPrepay.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickPrepay.forEach { (lbl, amt) ->
                                PillChip(
                                    label = "$lbl (${MoneyUtils.displayMoney(amt, currency, hideBalances, compact = true)})",
                                    selected = extraVal == amt,
                                    onClick = { extraInput = amt.toLong().toString() }
                                )
                            }
                        }
                    }
                    MoneyTextField(
                        value = extraInput,
                        onValueChange = { extraInput = it },
                        label = "Extra lump-sum payment ($currency)",
                        placeholder = "e.g. 25000",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.testTag("loan_prepay_sim_input")
                    )
                    if (prepayImpact != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = mc.income.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "You save ${MoneyUtils.displayMoney(prepayImpact.interestSaved, currency, hideBalances)} in interest!",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = mc.income
                                )
                                Text(
                                    text = "${prepayImpact.monthsSaved} ${if (prepayImpact.monthsSaved == 1) "month" else "months"} cut off · New payoff: ${prepayImpact.newPayoffDateLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Upcoming 6-Month EMI Amortization Schedule Preview
        if (breakdown.upcomingSchedule.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = mc.surfacePill.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, mc.dividerLine)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Upcoming EMI breakdown (next ${breakdown.upcomingSchedule.size} months)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("Month", style = MaterialTheme.typography.labelSmall, color = mc.mutedText, modifier = Modifier.weight(1f))
                        Text("Principal", style = MaterialTheme.typography.labelSmall, color = mc.mutedText, modifier = Modifier.weight(1f))
                        Text("Interest", style = MaterialTheme.typography.labelSmall, color = mc.mutedText, modifier = Modifier.weight(1f))
                        Text("Left", style = MaterialTheme.typography.labelSmall, color = mc.mutedText, modifier = Modifier.weight(1.1f))
                    }
                    HorizontalDivider(color = mc.dividerLine, thickness = 0.7.dp)
                    breakdown.upcomingSchedule.forEachIndexed { idx, row ->
                        if (idx > 0) HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f), thickness = 0.6.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = row.monthLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = MoneyUtils.displayMoney(row.principalPart, currency, hideBalances, compact = true),
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.income,
                                fontFamily = JetBrainsMono,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = MoneyUtils.displayMoney(row.interestPart, currency, hideBalances, compact = true),
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.danger,
                                fontFamily = JetBrainsMono,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = MoneyUtils.displayMoney(row.endingBalance, currency, hideBalances, compact = true),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMono,
                                modifier = Modifier.weight(1.1f)
                            )
                        }
                    }
                }
            }
        }

        // Actions Footer
        if (loan.outstanding > 0.01) {
            PrimaryActionButton(
                text = "Pay EMI / Record Prepayment",
                onClick = onPayEmi,
                modifier = Modifier.testTag("loan_detail_pay_emi_btn")
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onEditLoan, modifier = Modifier.testTag("loan_detail_edit_btn")) {
                Text("Edit loan", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onClose) {
                Text("Close", color = mc.mutedText)
            }
        }
    }
}

@Composable
private fun LoanInsightMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = mc.surfacePill.copy(alpha = 0.72f),
        border = BorderStroke(0.8.dp, mc.dividerLine)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = OutfitDisplay,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = mc.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
