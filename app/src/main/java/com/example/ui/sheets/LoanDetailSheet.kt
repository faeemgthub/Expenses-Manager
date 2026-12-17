package com.example.ui.sheets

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LoanEntity
import com.example.data.LoanRateChangeEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.LoanStrategyEngine
import com.example.domain.MoneyUtils
import com.example.ui.components.AnimatedProgressBar
import com.example.ui.components.DatePickerField
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PillChip
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanDetailSheetContent(
    loan: LoanEntity,
    currency: String,
    hideBalances: Boolean,
    transactions: List<TransactionEntity> = emptyList(),
    rateChanges: List<LoanRateChangeEntity> = emptyList(),
    onAddRateChange: (effectiveDateYmd: String, newRatePct: Double, note: String) -> Unit = { _, _, _ -> },
    onDeleteRateChange: (Long) -> Unit = {},
    onPayEmi: () -> Unit,
    onEditLoan: () -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val loanRateChanges = remember(rateChanges, loan.id) {
        rateChanges.filter { it.loanId == loan.id }
            .sortedWith(compareBy<LoanRateChangeEntity> { it.effectiveDateYmd }.thenBy { it.id })
    }
    val effectiveRate = remember(loan, loanRateChanges) {
        LoanStrategyEngine.resolveEffectiveRatePct(loan, loanRateChanges)
    }
    val futureScheduleSim = remember(loan, loanRateChanges) {
        LoanStrategyEngine.simulateFutureSchedule(loan, loanRateChanges)
    }
    val breakdown = remember(loan, effectiveRate, futureScheduleSim) {
        val base = MoneyUtils.calculateLoanBreakdown(
            originalAmount = loan.originalAmount,
            outstanding = loan.outstanding,
            emi = loan.emi,
            annualRatePct = effectiveRate
        )
        if (loan.outstanding > 0.01 && futureScheduleSim.emiCoversInterest) {
            base.copy(
                monthsRemaining = futureScheduleSim.months,
                remainingInterest = futureScheduleSim.totalInterest,
                totalRemainingPayable = MoneyUtils.addMoney(loan.outstanding, futureScheduleSim.totalInterest),
                payoffDateLabel = futureScheduleSim.payoffDateLabel,
                tenureLabel = MoneyUtils.formatMonthsAsYearsMonths(futureScheduleSim.months)
            )
        } else base
    }
    val due = remember(loan.dueDay) { MoneyUtils.dueInfo(loan.dueDay) }

    // Side-by-side prepayment simulator + optional fees
    var extraInput by remember(loan.id) { mutableStateOf("") }
    var foreclosurePctInput by remember(loan.id, loan.foreclosureChargePct) {
        mutableStateOf(if (loan.foreclosureChargePct > 0.0) loan.foreclosureChargePct.toString() else "")
    }
    var processingFeeInput by remember(loan.id, loan.processingFee) {
        mutableStateOf(if (loan.processingFee > 0.0) loan.processingFee.toString() else "")
    }
    val extraVal = MoneyUtils.parseDecimalInput(extraInput) ?: 0.0
    val foreclosurePctVal = MoneyUtils.parseDecimalInput(foreclosurePctInput)?.coerceAtLeast(0.0) ?: 0.0
    val processingFeeVal = MoneyUtils.parseDecimalInput(processingFeeInput)?.coerceAtLeast(0.0) ?: 0.0
    val sideBySidePrepay = remember(loan, loanRateChanges, extraVal, foreclosurePctVal, processingFeeVal) {
        if (extraVal > 0.0 && loan.outstanding > 0.0) {
            LoanStrategyEngine.comparePrepaymentModes(
                loan = loan,
                extraAmount = extraVal,
                rateChanges = loanRateChanges,
                foreclosureChargePct = foreclosurePctVal,
                processingFee = processingFeeVal
            )
        } else null
    }
    val overlaySchedule = remember(loan, transactions, loanRateChanges) {
        LoanStrategyEngine.buildAmortizationOverlay(loan, transactions, loanRateChanges)
    }
    var showFullAmortization by remember(loan.id) { mutableStateOf(false) }
    var showAddRateForm by remember(loan.id) { mutableStateOf(false) }
    var rateChangeDate by remember(loan.id) { mutableStateOf(MoneyUtils.todayYmd()) }
    var rateChangeValue by remember(loan.id, effectiveRate) { mutableStateOf(effectiveRate.toString()) }
    var rateChangeNote by remember(loan.id) { mutableStateOf("") }
    var rateChangeErr by remember { mutableStateOf("") }

    val remPctStr = String.format(Locale.US, "%.1f%%", breakdown.remainingPct)
    val paidPctStr = String.format(Locale.US, "%.1f%%", breakdown.paidPct)
    val extraPctStr = String.format(Locale.US, "%.1f%%", breakdown.extraInterestPctOfRemaining)
    val warmAmber = Color(0xFFF59E0B)

    val chargeLevel = when {
        loan.outstanding <= 0.01 -> 0.92f
        breakdown.hasOriginalAmount -> (breakdown.paidPct / 100.0).toFloat().coerceIn(0.18f, 0.88f)
        else -> 0.42f
    }
    val animCharge by animateFloatAsState(
        targetValue = chargeLevel,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "detail_loan_charge"
    )
    val waveTransition = rememberInfiniteTransition(label = "detail_loan_wave")
    val wavePhase1 by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2900, easing = LinearEasing), RepeatMode.Restart),
        label = "detail_w1"
    )
    val wavePhase2 by waveTransition.animateFloat(
        initialValue = (2.0 * PI).toFloat(),
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "detail_w2"
    )
    val shimmerPos by waveTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(3400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "detail_shimmer"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Expressive Sheet Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalance,
                    contentDescription = "Loan details",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(23.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = loan.name,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = OutfitDisplay,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append("EMI ${MoneyUtils.displayMoney(loan.emi, currency, hideBalances)}")
                        if (effectiveRate > 0.0) append(" · $effectiveRate% p.a.")
                        if (loan.outstanding > 0.01) append(" · ${due.label.substringBefore(" ·")}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Animated Battery-Charging Remaining Outstanding Hero Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = mc.heroDeep,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(mc.heroDeep, mc.heroPrimary.copy(alpha = 0.72f))
                            )
                        )
                        val liquidTopY = h * (1f - animCharge)
                        val step = (w / 28f).coerceAtLeast(8f)
                        val backWave = Path().apply {
                            moveTo(0f, h)
                            lineTo(0f, liquidTopY)
                            var x = 0f
                            while (x <= w + step) {
                                val cx = x.coerceAtMost(w)
                                val y = (liquidTopY + sin((cx / w) * 2f * PI.toFloat() * 1.35f + wavePhase2) * 5.dp.toPx()).coerceIn(0f, h)
                                lineTo(cx, y)
                                x += step
                            }
                            lineTo(w, h)
                            close()
                        }
                        drawPath(backWave, color = mc.heroSecondary.copy(alpha = 0.42f))

                        val frontWave = Path().apply {
                            moveTo(0f, h)
                            lineTo(0f, liquidTopY)
                            var x = 0f
                            while (x <= w + step) {
                                val cx = x.coerceAtMost(w)
                                val y = (liquidTopY + sin((cx / w) * 2f * PI.toFloat() * 1.1f + wavePhase1) * 7.dp.toPx()).coerceIn(0f, h)
                                lineTo(cx, y)
                                x += step
                            }
                            lineTo(w, h)
                            close()
                        }
                        drawPath(
                            frontWave,
                            brush = Brush.verticalGradient(
                                colors = listOf(mc.heroSecondary.copy(alpha = 0.85f), mc.heroPrimary),
                                startY = liquidTopY,
                                endY = h
                            )
                        )

                        val sx = w * shimmerPos
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent),
                                start = Offset(sx - w * 0.2f, 0f),
                                end = Offset(sx + w * 0.2f, h)
                            )
                        )
                    }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "REMAINING OUTSTANDING",
                            style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        Text(
                            text = MoneyUtils.displayMoney(loan.outstanding, currency, hideBalances),
                            style = MoneyTextStyles.kpiAmount.copy(fontSize = 30.sp, lineHeight = 34.sp),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.28f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (loan.outstanding <= 0.01) "0%" else remPctStr,
                                style = MoneyTextStyles.pctGaugeValue,
                                color = if (loan.outstanding <= 0.01) Color(0xFF86EFAC) else Color(0xFFFDE68A)
                            )
                            Text(
                                text = if (loan.outstanding <= 0.01) "PAID OFF" else "REMAINING",
                                style = MoneyTextStyles.sectionOverline.copy(fontSize = 8.5.sp),
                                color = Color.White.copy(alpha = 0.80f)
                            )
                        }
                    }
                }

                if (breakdown.hasOriginalAmount) {
                    AnimatedProgressBar(
                        fraction = (breakdown.paidPct / 100.0).toFloat().coerceIn(0f, 1f),
                        color = Color(0xFF86EFAC),
                        trackColor = Color.White.copy(alpha = 0.22f),
                        height = 10.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "PAID ($paidPctStr)",
                                style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                                color = Color(0xFF86EFAC)
                            )
                            Text(
                                text = MoneyUtils.displayMoney(breakdown.paidPrincipal, currency, hideBalances),
                                style = MoneyTextStyles.rowAmount,
                                color = Color.White
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "ORIGINAL LOAN",
                                style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                                color = Color.White.copy(alpha = 0.72f)
                            )
                            Text(
                                text = MoneyUtils.displayMoney(breakdown.originalPrincipal, currency, hideBalances),
                                style = MoneyTextStyles.rowAmount,
                                color = Color.White
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Tip: Add the original loan amount in Edit Loan to track % paid vs % remaining.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.84f)
                    )
                }
            }
        }

        // Warning if EMI doesn't cover monthly interest
        if (loan.outstanding > 0.01 && !breakdown.emiCoversInterest) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = mc.danger.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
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

        // Principal vs Extra Interest Stacked Breakdown Card (Clean Equal-Width Aligned Legend)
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
                shape = RoundedCornerShape(22.dp),
                color = mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Remaining payout split",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = OutfitDisplay,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = MoneyUtils.displayMoney(breakdown.totalRemainingPayable, currency, hideBalances),
                            style = MoneyTextStyles.loanMetricValue,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                            .clip(CircleShape),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(animPrin.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        if (intShare > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .weight((1f - animPrin).coerceAtLeast(0.01f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(warmAmber)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            color = mc.cardBackground
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Text(
                                        text = "Principal",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                }
                                Text(
                                    text = MoneyUtils.displayMoney(breakdown.outstanding, currency, hideBalances),
                                    style = MoneyTextStyles.rowAmount,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(14.dp),
                            color = mc.cardBackground
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(warmAmber)
                                    )
                                    Text(
                                        text = "Extra Interest (+$extraPctStr)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = warmAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = MoneyUtils.displayMoney(breakdown.remainingInterest, currency, hideBalances),
                                    style = MoneyTextStyles.rowAmount,
                                    color = warmAmber,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Key Loan Insights 2x2 Equal-Height Grid
        if (loan.outstanding > 0.01) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LoanInsightMetricTile(
                    icon = Icons.Rounded.TrendingUp,
                    label = "Extra interest left",
                    value = if (breakdown.emiCoversInterest) MoneyUtils.displayMoney(breakdown.remainingInterest, currency, hideBalances) else "—",
                    sub = if (breakdown.emiCoversInterest) "+$extraPctStr over principal" else "EMI below interest",
                    accent = warmAmber,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LoanInsightMetricTile(
                    icon = Icons.Rounded.EventAvailable,
                    label = "Est. payoff date",
                    value = breakdown.payoffDateLabel,
                    sub = if (breakdown.monthsRemaining != null) "${breakdown.monthsRemaining} EMIs · ${breakdown.tenureLabel}" else "Adjust EMI",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LoanInsightMetricTile(
                    icon = Icons.Rounded.PieChart,
                    label = "Next EMI interest",
                    value = MoneyUtils.displayMoney(breakdown.nextEmiInterest, currency, hideBalances),
                    sub = "Principal ${MoneyUtils.displayMoney(breakdown.nextEmiPrincipal, currency, hideBalances)}",
                    accent = warmAmber,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LoanInsightMetricTile(
                    icon = Icons.Rounded.LocalFireDepartment,
                    label = "Daily interest cost",
                    value = "${MoneyUtils.displayMoney(breakdown.dailyInterestCost, currency, hideBalances)}/day",
                    sub = "${MoneyUtils.displayMoney(breakdown.monthlyInterestNow, currency, hideBalances)}/mo now",
                    accent = mc.danger,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            if (breakdown.fullTenureTotalInterest != null && breakdown.fullTenureTotalPayable != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = mc.surfacePill,
                    border = BorderStroke(0.8.dp, mc.dividerLine.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Estimated full-tenure extra interest",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Total paid over full loan: ${MoneyUtils.displayMoney(breakdown.fullTenureTotalPayable, currency, hideBalances)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = MoneyUtils.displayMoney(breakdown.fullTenureTotalInterest, currency, hideBalances),
                            style = MoneyTextStyles.loanMetricValue,
                            color = warmAmber
                        )
                    }
                }
            }
        }

        // Interactive Side-by-Side Prepayment Choice Simulator (Reduce Tenure vs Reduce EMI + Fees)
        if (loan.outstanding > 0.01 && breakdown.emiCoversInterest && effectiveRate >= 0.0) {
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
                shape = RoundedCornerShape(22.dp),
                color = mc.income.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, mc.income.copy(alpha = 0.30f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(mc.income.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Savings,
                                contentDescription = null,
                                tint = mc.income,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "Prepayment strategy: Reduce Tenure vs Reduce EMI",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = OutfitDisplay,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Compare keeping EMI constant (cuts tenure) vs lowering EMI (keeps payoff date), including fees.",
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MoneyTextField(
                            value = foreclosurePctInput,
                            onValueChange = { foreclosurePctInput = it },
                            label = "Foreclosure %",
                            placeholder = "0",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f).testTag("loan_foreclosure_pct_input")
                        )
                        MoneyTextField(
                            value = processingFeeInput,
                            onValueChange = { processingFeeInput = it },
                            label = "Processing fee ($currency)",
                            placeholder = "0",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f).testTag("loan_processing_fee_input")
                        )
                    }
                    if (sideBySidePrepay != null) {
                        val rt = sideBySidePrepay.reduceTenure
                        val re = sideBySidePrepay.reduceEmi
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max)
                                .testTag("prepay_side_by_side_row"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = RoundedCornerShape(16.dp),
                                color = mc.cardBackground,
                                border = BorderStroke(1.dp, mc.income.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Reduce Tenure",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = mc.income
                                    )
                                    Text(
                                        text = "${rt.monthsSaved} mo cut · ${rt.newPayoffDateLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "EMI stays ${MoneyUtils.displayMoney(rt.newEmi, currency, hideBalances, compact = true)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                                    Text(
                                        text = "Gross saved: ${MoneyUtils.displayMoney(rt.grossInterestSaved, currency, hideBalances, compact = true)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                    if (rt.totalFees > 0.0) {
                                        Text(
                                            text = "Fees: -${MoneyUtils.displayMoney(rt.totalFees, currency, hideBalances, compact = true)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.danger
                                        )
                                    }
                                    Text(
                                        text = "Net: ${MoneyUtils.displayMoney(rt.netSavings, currency, hideBalances)}",
                                        style = MoneyTextStyles.rowAmount.copy(fontSize = 14.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = if (rt.netSavings >= 0.0) mc.income else mc.danger
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = RoundedCornerShape(16.dp),
                                color = mc.cardBackground,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Reduce EMI",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "New EMI ${MoneyUtils.displayMoney(re.newEmi, currency, hideBalances, compact = true)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "-${MoneyUtils.displayMoney(re.monthlyEmiReduction, currency, hideBalances, compact = true)}/mo · ${re.newMonths} mo",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                                    Text(
                                        text = "Gross saved: ${MoneyUtils.displayMoney(re.grossInterestSaved, currency, hideBalances, compact = true)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                    if (re.totalFees > 0.0) {
                                        Text(
                                            text = "Fees: -${MoneyUtils.displayMoney(re.totalFees, currency, hideBalances, compact = true)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.danger
                                        )
                                    }
                                    Text(
                                        text = "Net: ${MoneyUtils.displayMoney(re.netSavings, currency, hideBalances)}",
                                        style = MoneyTextStyles.rowAmount.copy(fontSize = 14.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = if (re.netSavings >= 0.0) MaterialTheme.colorScheme.primary else mc.danger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Interest Rate History Card
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("loan_rate_history_card"),
            shape = RoundedCornerShape(22.dp),
            color = mc.surfacePill,
            border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Floating Rate History",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = OutfitDisplay,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = "Active rate: $effectiveRate% p.a. (base ${loan.interestRate}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                    TextButton(
                        onClick = { showAddRateForm = !showAddRateForm },
                        modifier = Modifier.testTag("toggle_add_rate_change_btn")
                    ) {
                        Icon(
                            imageVector = if (showAddRateForm) Icons.Rounded.Close else Icons.Rounded.Add,
                            contentDescription = "Add rate change",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (showAddRateForm) "Close" else "Add change")
                    }
                }
                if (showAddRateForm) {
                    DatePickerField(
                        dateYmd = rateChangeDate,
                        onDateSelected = { rateChangeDate = it; rateChangeErr = "" },
                        label = "Effective date",
                        placeholder = "DD-MM-YYYY"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MoneyTextField(
                            value = rateChangeValue,
                            onValueChange = { rateChangeValue = it; rateChangeErr = "" },
                            label = "New rate % p.a.",
                            placeholder = "8.75",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f).testTag("rate_change_value_input")
                        )
                        MoneyTextField(
                            value = rateChangeNote,
                            onValueChange = { rateChangeNote = it },
                            label = "Note (optional)",
                            placeholder = "Repo cut",
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                    if (rateChangeErr.isNotBlank()) {
                        Text(rateChangeErr, style = MaterialTheme.typography.labelSmall, color = mc.danger)
                    }
                    Button(
                        onClick = {
                            val parsedRate = MoneyUtils.parseDecimalInput(rateChangeValue)
                            if (parsedRate == null || parsedRate < 0.0 || parsedRate > 100.0) {
                                rateChangeErr = "Enter a valid rate between 0% and 100%."
                            } else {
                                onAddRateChange(rateChangeDate.ifBlank { MoneyUtils.todayYmd() }, parsedRate, rateChangeNote.trim())
                                showAddRateForm = false
                                rateChangeNote = ""
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().testTag("save_rate_change_btn")
                    ) {
                        Text("Save Rate Change (Recomputes Future Only)")
                    }
                }
                if (loanRateChanges.isEmpty()) {
                    Text(
                        text = "No floating rate changes logged. Past EMI transactions are never modified when rates change.",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                } else {
                    loanRateChanges.forEach { rc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(mc.cardBackground.copy(alpha = 0.6f))
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${rc.newAnnualRatePct}% p.a. from ${MoneyUtils.formatDisplayDate(rc.effectiveDateYmd)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (rc.note.isNotBlank()) {
                                    Text(rc.note, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                }
                            }
                            IconButton(
                                onClick = { onDeleteRateChange(rc.id) },
                                modifier = Modifier.testTag("delete_rate_change_${rc.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete rate change",
                                    tint = mc.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Amortization View: Planned Schedule Overlaid with Actual Payments (Current Month Highlighted)
        if (overlaySchedule.isNotEmpty()) {
            val displayRows = remember(overlaySchedule, showFullAmortization) {
                if (showFullAmortization) overlaySchedule
                else {
                    val curIdx = overlaySchedule.indexOfFirst { it.isCurrentMonth }.coerceAtLeast(0)
                    val from = (curIdx - 3).coerceAtLeast(0)
                    val to = (from + 12).coerceAtMost(overlaySchedule.size)
                    overlaySchedule.subList(from, to)
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("loan_amortization_overlay_card"),
                shape = RoundedCornerShape(22.dp),
                color = mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Amortization (Planned vs Actual)",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = OutfitDisplay,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Current month highlighted · Actual EMIs overlaid",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        if (overlaySchedule.size > 12) {
                            TextButton(onClick = { showFullAmortization = !showFullAmortization }) {
                                Text(if (showFullAmortization) "Compact" else "All (${overlaySchedule.size})")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MONTH",
                            style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                            color = mc.mutedText,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.weight(1.05f)
                        )
                        Text(
                            text = "PRINCIPAL",
                            style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                            color = mc.mutedText,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "INTEREST",
                            style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                            color = mc.mutedText,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "BALANCE",
                            style = MoneyTextStyles.sectionOverline.copy(fontSize = 9.5.sp),
                            color = mc.mutedText,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.05f)
                        )
                    }
                    HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                    displayRows.forEachIndexed { idx, row ->
                        val hasActual = row.actualPayment != null
                        val prinDisplay = row.actualPrincipal ?: row.plannedPrincipal
                        val intDisplay = row.actualInterest ?: row.plannedInterest
                        val rowBg = when {
                            row.isCurrentMonth -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            hasActual -> mc.income.copy(alpha = 0.08f)
                            idx % 2 == 0 -> mc.cardBackground.copy(alpha = 0.55f)
                            else -> Color.Transparent
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (row.isCurrentMonth) Modifier.testTag("amortization_current_month_row") else Modifier
                                ),
                            shape = RoundedCornerShape(10.dp),
                            color = rowBg,
                            border = if (row.isCurrentMonth) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1.05f)) {
                                        Text(
                                            text = row.monthLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (row.isCurrentMonth) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (row.isCurrentMonth) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        val tagText = when {
                                            row.isCurrentMonth && hasActual -> "NOW · PAID"
                                            row.isCurrentMonth -> "CURRENT"
                                            hasActual -> "PAID"
                                            else -> "${row.appliedRatePct}%"
                                        }
                                        Text(
                                            text = tagText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = when {
                                                row.isCurrentMonth -> MaterialTheme.colorScheme.primary
                                                hasActual -> mc.income
                                                else -> mc.mutedText
                                            }
                                        )
                                    }
                                    Text(
                                        text = MoneyUtils.displayMoney(prinDisplay, currency, hideBalances, compact = true),
                                        style = MoneyTextStyles.loanTableNumber,
                                        color = mc.income,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = MoneyUtils.displayMoney(intDisplay, currency, hideBalances, compact = true),
                                        style = MoneyTextStyles.loanTableNumber,
                                        color = warmAmber,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = MoneyUtils.displayMoney(row.plannedEndingBalance, currency, hideBalances, compact = true),
                                        style = MoneyTextStyles.loanTableNumber.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1.05f)
                                    )
                                }
                                if (hasActual) {
                                    Text(
                                        text = "Actual paid ${MoneyUtils.displayMoney(row.actualPayment!!, currency, hideBalances)} on ${MoneyUtils.formatDisplayDate(row.actualDateYmd ?: "")}${if (row.actualIsEstimated) " (est. split)" else ""}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = mc.mutedText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recorded Loan Metadata & Repayment History
        val loanPayments = remember(transactions, loan.id, loan.name) {
            transactions.filter { tx ->
                !tx.isIncome && (
                    tx.tags.split(",").any { it.trim().equals("loan:${loan.id}", ignoreCase = true) } ||
                        (tx.note.contains(loan.name, ignoreCase = true) &&
                            (tx.tags.contains("emi", ignoreCase = true) ||
                                tx.tags.contains("prepayment", ignoreCase = true) ||
                                tx.note.contains("emi", ignoreCase = true)))
                    )
            }.sortedWith(compareByDescending<TransactionEntity> { it.date }.thenByDescending { it.id })
        }
        val loggedPrincipal = remember(loanPayments) { loanPayments.sumOf { it.principalPart } }
        val loggedInterest = remember(loanPayments) { loanPayments.sumOf { it.interestPart } }
        val hasLoanMeta = loan.lender.isNotBlank() || loan.originalAmount > 0.0 || loan.startDate.isNotBlank() ||
            loan.maturityDate.isNotBlank() || loggedPrincipal > 0.0 || loggedInterest > 0.0
        if (hasLoanMeta || loanPayments.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Loan Record & Repayment History",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (loan.lender.isNotBlank()) {
                        Text(
                            text = "Lender: ${loan.lender}",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    if (loan.originalAmount > 0.0) {
                        Text(
                            text = "Sanctioned / Original: ${MoneyUtils.displayMoney(loan.originalAmount, currency, hideBalances)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    if (loan.startDate.isNotBlank() || loan.maturityDate.isNotBlank()) {
                        val dates = buildList {
                            if (loan.startDate.isNotBlank()) add("Start ${MoneyUtils.formatDisplayDate(loan.startDate)}")
                            if (loan.maturityDate.isNotBlank()) add("Maturity ${MoneyUtils.formatDisplayDate(loan.maturityDate)}")
                        }.joinToString(" · ")
                        Text(dates, style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                    }
                    if (loggedPrincipal > 0.0 || loggedInterest > 0.0) {
                        Text(
                            text = "Logged Paid: Principal ${MoneyUtils.displayMoney(loggedPrincipal, currency, hideBalances)} · Interest ${MoneyUtils.displayMoney(loggedInterest, currency, hideBalances)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = mc.income,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (loanPayments.isNotEmpty()) {
                        HorizontalDivider(color = mc.dividerLine)
                        loanPayments.take(8).forEach { pay ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pay.note.ifBlank { "Loan payment" },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val splitStr = buildString {
                                        append(MoneyUtils.formatDisplayDate(pay.date))
                                        if (pay.principalPart > 0.0 || pay.interestPart > 0.0) {
                                            append(" · P ${MoneyUtils.displayMoney(pay.principalPart, currency, hideBalances, compact = true)} / I ${MoneyUtils.displayMoney(pay.interestPart, currency, hideBalances, compact = true)}")
                                        }
                                    }
                                    Text(splitStr, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                }
                                Text(
                                    text = MoneyUtils.displayMoney(pay.amount, currency, hideBalances),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold
                                )
                            }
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onEditLoan, modifier = Modifier.testTag("loan_detail_edit_btn")) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit loan", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Edit loan", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onClose) {
                Text("Close", color = mc.mutedText, fontWeight = FontWeight.SemiBold)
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
        shape = RoundedCornerShape(18.dp),
        color = mc.surfacePill,
        border = BorderStroke(0.8.dp, mc.dividerLine.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MoneyTextStyles.loanMetricValue.copy(fontSize = 16.5.sp),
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
