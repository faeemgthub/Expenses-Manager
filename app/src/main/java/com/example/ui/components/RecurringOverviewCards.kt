package com.example.ui.components

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RecurringEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.RecurringItemStatus
import com.example.ui.RecurringMonthSummary
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Card displaying how much remains In-Hand or Unspent for the selected month
 * after deducting the month's total recurring commitments, complete with a
 * live animated battery-level liquid fill and breakdown equation.
 */
@Composable
fun InHandAfterRecurringCard(
    summary: RecurringMonthSummary,
    monthName: String,
    currency: String,
    hideBalances: Boolean,
    onAddRecurring: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    // Default to Monthly Unspent when income/budget exists, otherwise In-Hand Balance
    var showInHandMode by remember(summary.hasMonthlyBase) {
        mutableStateOf(!summary.hasMonthlyBase)
    }

    val activeRemaining = if (showInHandMode) summary.inHandAfterRecurring else summary.unspentAfterRecurring
    val activeBase = if (showInHandMode) summary.liquidInHand else summary.unspentBaseAmount
    val activeRecurringDeduction = if (showInHandMode) summary.inHandRecurringDeduction else summary.totalRecurring
    val activeOtherSpent = if (showInHandMode) 0.0 else summary.nonRecurringSpent

    val animatedRemaining by animateFloatAsState(
        targetValue = activeRemaining.toFloat(),
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "in_hand_remaining_rollup"
    )

    val safeRatio = when {
        activeBase > 0.0 -> (activeRemaining / activeBase).toFloat().coerceIn(0f, 1f)
        activeRemaining > 0.0 -> 0.72f
        else -> 0.12f
    }
    val animatedFill by animateFloatAsState(
        targetValue = safeRatio.coerceIn(0.10f, 0.94f),
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessLow),
        label = "in_hand_liquid_fill"
    )

    val waveTransition = rememberInfiniteTransition(label = "in_hand_wave")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "in_hand_wave_phase"
    )
    val shimmerX by waveTransition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "in_hand_shimmer"
    )

    val isShortfall = activeRemaining < 0.0
    val isTight = !isShortfall && activeBase > 0.0 && safeRatio < 0.25f
    val accentColor = when {
        isShortfall -> mc.danger
        isTight -> mc.warning
        else -> mc.income
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .testTag("in_hand_after_recurring_card"),
        shape = RoundedCornerShape(24.dp),
        color = mc.cardBackground,
        tonalElevation = if (mc.isDark) 2.dp else 0.dp,
        shadowElevation = if (mc.isDark) 4.dp else 2.dp,
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (mc.isDark) 0.28f else 0.22f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val liquidHeight = h * (animatedFill * 0.36f)
                    val topY = h - liquidHeight
                    val amp = 4.dp.toPx()
                    val step = (w / 24f).coerceAtLeast(8f)

                    val wavePath = Path().apply {
                        moveTo(0f, h)
                        lineTo(0f, topY)
                        var x = 0f
                        while (x <= w + step) {
                            val cx = x.coerceAtMost(w)
                            val y = topY + sin((cx / w) * (2f * PI.toFloat()) * 1.2f + wavePhase) * amp
                            lineTo(cx, y.coerceIn(0f, h))
                            x += step
                        }
                        lineTo(w, h)
                        close()
                    }
                    drawPath(
                        path = wavePath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (mc.isDark) 0.16f else 0.12f),
                                accentColor.copy(alpha = if (mc.isDark) 0.04f else 0.03f)
                            ),
                            startY = topY,
                            endY = h
                        )
                    )

                    val sx = w * shimmerX
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.06f),
                                Color.Transparent
                            ),
                            start = Offset(sx - w * 0.2f, 0f),
                            end = Offset(sx + w * 0.2f, h)
                        )
                    )
                }
                .padding(16.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Mode Toggle Pills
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(accentColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isShortfall) Icons.Rounded.WarningAmber else Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (showInHandMode) "In-hand after recurring" else "Unspent after recurring",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$monthName · after ${MoneyUtils.displayMoney(activeRecurringDeduction, currency, hideBalances, compact = true)} recurring",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Compact 2-way toggle: Unspent vs In-Hand
                if (summary.hasMonthlyBase) {
                    Surface(
                        shape = CircleShape,
                        color = mc.surfacePill
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            ModeMiniPill(
                                label = "Unspent",
                                selected = !showInHandMode,
                                onClick = { showInHandMode = false },
                                modifier = Modifier.testTag("toggle_mode_unspent")
                            )
                            ModeMiniPill(
                                label = "In-hand",
                                selected = showInHandMode,
                                onClick = { showInHandMode = true },
                                modifier = Modifier.testTag("toggle_mode_inhand")
                            )
                        }
                    }
                }
            }

            // Big Hero Remaining Figure + Safe Daily Allowance Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = MoneyUtils.displayMoney(animatedRemaining.toDouble(), currency, hideBalances),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isShortfall) mc.danger else accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("in_hand_remaining_amount")
                    )
                    val pctText = if (activeBase > 0.0) {
                        val pct = ((activeRemaining / activeBase) * 100.0).roundToInt()
                        if (isShortfall) "Short by ${MoneyUtils.displayMoney(abs(activeRemaining), currency, hideBalances)}"
                        else "$pct% of ${if (showInHandMode) "in-hand balance" else summary.unspentBaseLabel.lowercase()} free"
                    } else if (summary.totalRecurring == 0.0) {
                        "No recurring deductions set for $monthName"
                    } else {
                        "After deducting monthly recurring bills"
                    }
                    Text(
                        text = pctText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isShortfall) mc.danger else mc.mutedText
                    )
                }

                if (!isShortfall && activeRemaining > 0.0 && summary.remainingDaysInMonth > 0) {
                    val dailyAllowance = activeRemaining / summary.remainingDaysInMonth
                    Surface(
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${MoneyUtils.displayMoney(dailyAllowance, currency, hideBalances, compact = true)}/day",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Stacked Visual Allocation Bar (Recurring vs Other Spend vs Safe Unspent)
            if (activeBase > 0.0) {
                val recShare = (activeRecurringDeduction / activeBase).toFloat().coerceIn(0f, 1f)
                val otherShare = (activeOtherSpent / activeBase).toFloat().coerceIn(0f, (1f - recShare).coerceAtLeast(0f))
                val freeShare = (1f - recShare - otherShare).coerceIn(0f, 1f)

                val animRec by animateFloatAsState(
                    targetValue = recShare,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow),
                    label = "alloc_rec"
                )
                val animOther by animateFloatAsState(
                    targetValue = otherShare,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow),
                    label = "alloc_other"
                )
                val animFree by animateFloatAsState(
                    targetValue = freeShare,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow),
                    label = "alloc_free"
                )

                val recBarColor = mc.warning
                val otherBarColor = mc.danger.copy(alpha = 0.85f)
                val freeBarColor = accentColor
                val trackColor = mc.dividerLine

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                ) {
                    val r = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    drawRoundRect(color = trackColor, size = size, cornerRadius = r)
                    var left = 0f
                    val gap = 2.dp.toPx()

                    if (animRec > 0.005f) {
                        val w = (size.width * animRec).coerceAtMost(size.width - left)
                        drawRoundRect(
                            color = recBarColor,
                            topLeft = Offset(left, 0f),
                            size = Size(w, size.height),
                            cornerRadius = r
                        )
                        left += w + gap
                    }
                    if (animOther > 0.005f && left < size.width) {
                        val w = (size.width * animOther).coerceAtMost(size.width - left)
                        drawRoundRect(
                            color = otherBarColor,
                            topLeft = Offset(left, 0f),
                            size = Size(w, size.height),
                            cornerRadius = r
                        )
                        left += w + gap
                    }
                    if (animFree > 0.005f && left < size.width) {
                        val w = (size.width - left).coerceAtLeast(0f)
                        drawRoundRect(
                            color = freeBarColor,
                            topLeft = Offset(left, 0f),
                            size = Size(w, size.height),
                            cornerRadius = r
                        )
                    }
                }
            }

            // Equation Breakdown Strip
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = mc.surfacePill.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EquationMiniCol(
                        label = if (showInHandMode) "In-hand" else summary.unspentBaseLabel,
                        value = MoneyUtils.displayMoney(activeBase, currency, hideBalances, compact = true),
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (!showInHandMode && activeOtherSpent > 0.0) {
                        EquationMiniCol(
                            label = "Other spent",
                            value = "−${MoneyUtils.displayMoney(activeOtherSpent, currency, hideBalances, compact = true)}",
                            valueColor = mc.danger,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    EquationMiniCol(
                        label = if (showInHandMode && summary.recurringDeductedFromAccounts > 0.0) "Upcoming rec." else "Recurring",
                        value = "−${MoneyUtils.displayMoney(activeRecurringDeduction, currency, hideBalances, compact = true)}",
                        valueColor = mc.warning,
                        modifier = Modifier.weight(1f)
                    )
                    EquationMiniCol(
                        label = if (showInHandMode) "Left in-hand" else "Unspent",
                        value = MoneyUtils.displayMoney(activeRemaining, currency, hideBalances, compact = true),
                        valueColor = accentColor,
                        alignEnd = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Secondary Cross-Comparison Footer (always shows the complementary metric!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val crossLabel = if (showInHandMode && summary.hasMonthlyBase) {
                    "Month unspent: ${MoneyUtils.displayMoney(summary.unspentAfterRecurring, currency, hideBalances, compact = true)}"
                } else if (!showInHandMode) {
                    "In-hand left: ${MoneyUtils.displayMoney(summary.inHandAfterRecurring, currency, hideBalances, compact = true)}"
                } else {
                    "Total recurring: ${MoneyUtils.displayMoney(summary.totalRecurring, currency, hideBalances, compact = true)}"
                }
                Text(
                    text = crossLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (summary.items.isEmpty()) {
                    TextButton(
                        onClick = onAddRecurring,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text("+ Add recurring", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "${summary.postedCount}/${summary.items.size} posted",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = mc.mutedText
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeMiniPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else LocalMoneyColors.current.mutedText,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun EquationMiniCol(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = mc.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Card displaying the full list of recurring transactions (bills, SIPs, subscriptions),
 * their monthly posted/upcoming status, and the total recurring amount for the month.
 */
@Composable
fun RecurringTransactionsCard(
    uiState: ExpenseUiState,
    summary: RecurringMonthSummary,
    monthName: String,
    onAddRecurring: () -> Unit,
    onEditRecurring: (RecurringEntity) -> Unit,
    onConfirmRecurring: (RecurringEntity) -> Unit,
    onUnskipRecurring: (Long) -> Unit,
    onDeleteRecurring: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var expanded by remember { mutableStateOf(false) }
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000)
            armedDeleteId = null
        }
    }

    val animatedTotal by animateFloatAsState(
        targetValue = summary.totalRecurring.toFloat(),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "recurring_total_rollup"
    )

    MoneyCard(
        modifier = modifier
            .animateContentSize()
            .testTag("recurring_transactions_card")
    ) {
        // Header Row: Icon + Title + Total Badge + Add Button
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
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(mc.warning.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Autorenew,
                        contentDescription = null,
                        tint = mc.warning,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "Recurring transactions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (summary.items.isEmpty()) "Bills, SIPs & subscriptions"
                        else "${summary.items.size} ${if (summary.items.size == 1) "entry" else "entries"} · $monthName",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (summary.items.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = mc.warning.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = MoneyUtils.displayMoney(animatedTotal.toDouble(), uiState.currency, uiState.hideBalances, compact = true),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = mc.warning,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("recurring_total_badge")
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onAddRecurring)
                        .testTag("card_add_recurring_btn"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add recurring",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        if (summary.items.isEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = mc.surfacePill.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAddRecurring)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = mc.mutedText,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "No recurring bills yet",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Add rent, EMI, SIPs, or subscriptions to track monthly totals & in-hand balance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
            }
        } else {
            // Pending Confirmation Alert Banner if any recurring bills are due today or overdue
            if (summary.pendingCount > 0) {
                val firstPending = summary.items.firstOrNull { it.isPendingConfirmation }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = mc.warning.copy(alpha = if (mc.isDark) 0.16f else 0.12f),
                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Pending recurring confirmation",
                            tint = mc.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (summary.pendingCount == 1) "1 recurring bill due — confirm if done"
                            else "${summary.pendingCount} recurring bills due — confirm if done",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (firstPending != null) {
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onConfirmRecurring(firstPending.entity) }
                                    .testTag("banner_confirm_recurring_btn"),
                                shape = CircleShape,
                                color = mc.warning
                            ) {
                                Text(
                                    text = "Confirm",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1F160E),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Posted vs Upcoming Progress Bar
            Spacer(modifier = Modifier.height(12.dp))
            val postedFraction = if (summary.totalRecurring > 0.0) {
                (summary.postedAmount / summary.totalRecurring).toFloat().coerceIn(0f, 1f)
            } else 0f

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Done ${MoneyUtils.displayMoney(summary.postedAmount, uiState.currency, uiState.hideBalances, compact = true)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = mc.income
                )
                Text(
                    text = if (summary.upcomingAmount > 0.0) "Remaining ${MoneyUtils.displayMoney(summary.upcomingAmount, uiState.currency, uiState.hideBalances, compact = true)}"
                    else "All settled for $monthName",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (summary.upcomingAmount > 0.0) mc.warning else mc.income
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            AnimatedProgressBar(
                fraction = postedFraction,
                color = if (postedFraction >= 0.99f) mc.income else mc.warning,
                height = 6.dp
            )

            Spacer(modifier = Modifier.height(10.dp))

            val visibleItems = if (expanded || summary.items.size <= 4) summary.items else summary.items.take(4)
            visibleItems.forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(
                        color = mc.dividerLine,
                        thickness = 0.7.dp,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                RecurringItemRow(
                    item = item,
                    uiState = uiState,
                    isArmed = armedDeleteId == item.entity.id,
                    onClick = { onEditRecurring(item.entity) },
                    onConfirmClick = { onConfirmRecurring(item.entity) },
                    onUnskipClick = { onUnskipRecurring(item.entity.id) },
                    onDeleteClick = {
                        if (armedDeleteId == item.entity.id) {
                            armedDeleteId = null
                            onDeleteRecurring(item.entity.id)
                        } else {
                            armedDeleteId = item.entity.id
                        }
                    }
                )
            }

            if (summary.items.size > 4) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("toggle_expand_recurring_btn")
                ) {
                    Text(
                        text = if (expanded) "Show less" else "Show all ${summary.items.size} recurring",
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Total Recurring Footer Strip
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total recurring ($monthName)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = mc.mutedText
                )
                Text(
                    text = MoneyUtils.displayMoney(animatedTotal.toDouble(), uiState.currency, uiState.hideBalances),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("recurring_total_footer_amount")
                )
            }
        }
    }
}

@Composable
private fun RecurringItemRow(
    item: RecurringItemStatus,
    uiState: ExpenseUiState,
    isArmed: Boolean,
    onClick: () -> Unit,
    onConfirmClick: () -> Unit,
    onUnskipClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val r = item.entity
    val cat = uiState.categoryInfo(r.category)
    val catColor = parseHexColor(cat.colorHex)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("recurring_row_${r.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(catColor.copy(alpha = if (mc.isDark) 0.26f else 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = cat.emoji, fontSize = 18.sp)
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = r.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${r.category} · Day ${r.dayOfMonth}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusColor = when {
                    item.isPostedForMonth -> mc.income
                    item.isSkippedForMonth -> mc.mutedText
                    item.isPendingConfirmation || item.isDueSoon -> mc.danger
                    else -> mc.warning
                }
                Surface(
                    shape = CircleShape,
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (item.isPostedForMonth) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Text(
                            text = item.dueLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = MoneyUtils.displayMoney(r.amount, uiState.currency, uiState.hideBalances),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (item.isSkippedForMonth) mc.mutedText else MaterialTheme.colorScheme.onSurface
            )
            when {
                item.isSkippedForMonth -> {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onUnskipClick)
                            .testTag("unskip_recurring_${r.id}"),
                        shape = CircleShape,
                        color = mc.surfacePill
                    ) {
                        Text(
                            text = "Undo skip",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                !item.isPostedForMonth -> {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onConfirmClick)
                            .testTag("confirm_recurring_done_${r.id}"),
                        shape = CircleShape,
                        color = (if (item.isPendingConfirmation) mc.income else MaterialTheme.colorScheme.primary).copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (item.isPendingConfirmation) "✓ Confirm" else "✓ Done",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (item.isPendingConfirmation) mc.income else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        TextButton(
            onClick = onDeleteClick,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            modifier = Modifier
                .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                .testTag("delete_recurring_${r.id}")
        ) {
            Text(
                text = if (isArmed) "Sure?" else "✕",
                color = if (isArmed) mc.danger else mc.mutedText,
                fontWeight = if (isArmed) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
