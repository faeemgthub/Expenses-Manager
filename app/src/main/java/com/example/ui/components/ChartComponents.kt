package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.platform.LocalContext
import com.example.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

data class CategoryBreakdownItem(
    val name: String,
    val emoji: String,
    val color: Color,
    val total: Double,
    val txCount: Int,
    val sharePct: Double,
    val subItems: List<Pair<String, Double>>,
    val budgetLimit: Double = 0.0
)

fun buildCategoryBreakdown(
    transactions: List<TransactionEntity>,
    uiState: ExpenseUiState,
    isIncome: Boolean = false
): List<CategoryBreakdownItem> {
    val filtered = transactions.filter {
        if (isIncome) it.isIncome else FinancialAnalyticsEngine.isSpendingCategoryTransaction(it)
    }
    val grandTotal = filtered.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
    if (grandTotal <= 0.0) return emptyList()
    return filtered.groupBy { it.category }
        .map { (catName, list) ->
            val sum = list.fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
            val info = uiState.categoryInfo(catName)
            val subMap = list.groupBy { tx ->
                tx.note.trim().ifBlank { catName }
            }.mapValues { e -> e.value.sumOf { it.amount } }
                .entries.sortedByDescending { it.value }
                .map { it.key to it.value }
            CategoryBreakdownItem(
                name = catName,
                emoji = info.emoji,
                color = parseHexColor(info.colorHex),
                total = sum,
                txCount = list.size,
                sharePct = (sum / grandTotal) * 100.0,
                subItems = subMap,
                budgetLimit = info.budgetLimit
            )
        }
        .sortedByDescending { it.total }
}

/**
 * Stacked filled-bar category breakdown inspired by Material You Expressive filled cards.
 */
@Composable
fun FilledCategoryBreakdownSection(
    title: String,
    items: List<CategoryBreakdownItem>,
    totalAmount: Double,
    currency: String,
    hideBalances: Boolean,
    selectedCategory: String = "",
    allowExpandSubItems: Boolean = true,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var sortDescending by remember { mutableStateOf(true) }
    var expandedCategory by remember { mutableStateOf<String?>(null) }

    val sortedItems = remember(items, sortDescending) {
        if (sortDescending) items.sortedByDescending { it.total }
        else items.sortedBy { it.total }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Header: "Expense" .... [↕] [$1,382.99]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = { sortDescending = !sortDescending },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("category_sort_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = "Sort categories",
                        tint = mc.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = MoneyUtils.displayMoney(totalAmount, currency, hideBalances),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        if (sortedItems.isEmpty()) {
            MoneyCard {
                Text(
                    text = "Category breakdown appears here once you add entries.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = mc.mutedText
                )
            }
        } else {
            val barTransition = rememberInfiniteTransition(label = "cat_bar_sheen")
            val barSheen by barTransition.animateFloat(
                initialValue = -0.4f,
                targetValue = 1.4f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "cat_sheen_pos"
            )
            sortedItems.forEachIndexed { idx, item ->
                val shape = when {
                    sortedItems.size == 1 -> RoundedCornerShape(22.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                    idx == sortedItems.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
                    else -> RoundedCornerShape(6.dp)
                }
                val isSelected = selectedCategory == item.name
                val isExpanded = allowExpandSubItems && expandedCategory == item.name
                val targetFill = (item.sharePct / 100.0).toFloat().coerceIn(0.035f, 1f)
                val animatedFill by animateFloatAsState(
                    targetValue = targetFill,
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "cat_fill_${item.name}"
                )
                val fillTint = item.color.copy(alpha = if (mc.isDark) 0.28f else 0.16f)
                val iconBg = item.color.copy(alpha = if (mc.isDark) 0.55f else 0.22f)

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                        .clip(shape)
                        .clickable {
                            onCategoryClick(item.name)
                            if (allowExpandSubItems && item.subItems.size > 1) {
                                expandedCategory = if (expandedCategory == item.name) null else item.name
                            }
                        }
                        .testTag("cat_row_${item.name}"),
                    shape = shape,
                    color = mc.cardBackground,
                    border = if (isSelected) BorderStroke(1.5.dp, item.color) else null
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            // Proportional horizontal background fill with animated charging-like light sheen
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedFill)
                                    .drawBehind {
                                        drawRect(color = fillTint)
                                        val sx = size.width * ((barSheen + idx * 0.18f) % 1.8f - 0.4f)
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    item.color.copy(alpha = if (mc.isDark) 0.24f else 0.18f),
                                                    Color.Transparent
                                                ),
                                                startX = sx - size.width * 0.28f,
                                                endX = sx + size.width * 0.28f
                                            )
                                        )
                                    }
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Colored icon square
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = item.emoji, fontSize = 20.sp)
                                }

                                // Name, share %, tx count, sub-category indicator
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(
                                                SpanStyle(
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            ) {
                                                append(item.name)
                                            }
                                            withStyle(
                                                SpanStyle(
                                                    fontWeight = FontWeight.Medium,
                                                    color = mc.mutedText,
                                                    fontSize = 14.sp
                                                )
                                            ) {
                                                append(String.format(Locale.US, " (%.1f%%)", item.sharePct))
                                            }
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.txCount} ${if (item.txCount == 1) "transaction" else "transactions"}" +
                                            if (item.budgetLimit > 0) " · limit ${MoneyUtils.displayMoney(item.budgetLimit, currency, hideBalances)}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.mutedText
                                    )
                                    if (item.subItems.size > 1) {
                                        Text(
                                            text = "Includes sub-categories",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontStyle = FontStyle.Italic,
                                            color = mc.mutedText.copy(alpha = 0.85f)
                                        )
                                    }
                                }

                                // Right-aligned amount
                                Text(
                                    text = MoneyUtils.displayMoney(item.total, currency, hideBalances),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Expandable sub-categories breakdown
                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(mc.surfacePill.copy(alpha = 0.45f))
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item.subItems.take(6).forEach { (subName, subAmt) ->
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
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(item.color)
                                            )
                                            Text(
                                                text = subName,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = MoneyUtils.displayMoney(subAmt, currency, hideBalances),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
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

/**
 * Rounded-cap Donut Chart with external curved Bezier callout leader lines and percentage labels.
 */
@Composable
fun CalloutDonutChart(
    items: List<CategoryBreakdownItem>,
    animKey: String,
    modifier: Modifier = Modifier
) {
    val textColor = MaterialTheme.colorScheme.onBackground.toArgb()
    val mutedColor = LocalMoneyColors.current.mutedText.toArgb()

    var startAnim by remember(animKey) { mutableStateOf(false) }
    LaunchedEffect(animKey) { startAnim = true }
    val sweepProgress by animateFloatAsState(
        targetValue = if (startAnim) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessVeryLow),
        label = "callout_donut_sweep"
    )

    val topSlices = remember(items) {
        if (items.size <= 5) items
        else {
            val first4 = items.take(4)
            val rest = items.drop(4)
            val restSum = rest.sumOf { it.total }
            val restPct = rest.sumOf { it.sharePct }
            first4 + CategoryBreakdownItem(
                name = "Other",
                emoji = "📦",
                color = Color(0xFF78716C),
                total = restSum,
                txCount = rest.sumOf { it.txCount },
                sharePct = restPct,
                subItems = emptyList()
            )
        }
    }

    val context = LocalContext.current
    val gsBold = remember(context) {
        val base = ResourcesCompat.getFont(context, R.font.google_sans_flex) ?: Typeface.DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(base, 700, false)
        else Typeface.create(base, Typeface.BOLD)
    }
    val gsMedium = remember(context) {
        val base = ResourcesCompat.getFont(context, R.font.google_sans_flex) ?: Typeface.DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(base, 500, false)
        else Typeface.create(base, Typeface.NORMAL)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
    ) {
        val total = topSlices.sumOf { it.total }
        if (total <= 0.0) return@Canvas

        val strokeW = 24.dp.toPx()
        val ringRadius = (minOf(size.width * 0.42f, size.height * 0.62f)) / 2f
        val cx = size.width / 2f
        val cy = size.height * 0.54f
        val topLeft = Offset(cx - ringRadius, cy - ringRadius)
        val arcSize = Size(ringRadius * 2f, ringRadius * 2f)

        data class SliceLayout(
            val item: CategoryBreakdownItem,
            val startDeg: Float,
            val sweepDeg: Float,
            val midDeg: Float
        )

        val slices = mutableListOf<SliceLayout>()
        val gapDeg = if (topSlices.size > 1) 13f else 0f
        var cursor = -88f
        topSlices.forEach { item ->
            val rawSweep = (item.total / total * 360.0).toFloat()
            val drawnSweep = (rawSweep - gapDeg).coerceAtLeast(3f) * sweepProgress
            val mid = cursor + rawSweep / 2f
            slices.add(SliceLayout(item, cursor + gapDeg / 2f, drawnSweep, mid))
            cursor += rawSweep
        }

        // Draw arcs (largest first so smaller rounded pills sit crisply on top if tight)
        slices.sortedByDescending { it.sweepDeg }.forEach { s ->
            drawArc(
                color = s.item.color,
                startAngle = s.startDeg,
                sweepAngle = s.sweepDeg,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }

        // Compute callout label positions with vertical de-overlapping per side
        data class Callout(
            val slice: SliceLayout,
            val isRight: Boolean,
            val anchorX: Float,
            val anchorY: Float,
            var labelY: Float
        )

        val outerR = ringRadius + strokeW / 2f + 4.dp.toPx()
        val callouts = slices.map { s ->
            val rad = s.midDeg * PI / 180.0
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val ax = cx + outerR * cosA
            val ay = cy + outerR * sinA
            val isRight = cosA >= 0f
            Callout(s, isRight, ax, ay, ay)
        }

        val minLabelGap = 38.dp.toPx()
        fun spreadSide(list: List<Callout>) {
            val sorted = list.sortedBy { it.labelY }
            for (i in 1 until sorted.size) {
                if (sorted[i].labelY - sorted[i - 1].labelY < minLabelGap) {
                    sorted[i].labelY = sorted[i - 1].labelY + minLabelGap
                }
            }
            val maxY = size.height - 18.dp.toPx()
            val minY = 22.dp.toPx()
            for (i in sorted.indices.reversed()) {
                if (sorted[i].labelY > maxY) sorted[i].labelY = maxY
                if (i > 0 && sorted[i].labelY - sorted[i - 1].labelY < minLabelGap) {
                    sorted[i - 1].labelY = (sorted[i].labelY - minLabelGap).coerceAtLeast(minY)
                }
            }
            sorted.forEach { it.labelY = it.labelY.coerceIn(minY, maxY) }
        }
        spreadSide(callouts.filter { it.isRight })
        spreadSide(callouts.filter { !it.isRight })

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 12.5.sp.toPx()
            typeface = gsBold
        }
        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 11.5.sp.toPx()
            typeface = gsMedium
        }

        callouts.forEach { co ->
            val targetX = if (co.isRight) {
                (cx + ringRadius + strokeW / 2f + 22.dp.toPx()).coerceAtMost(size.width - 84.dp.toPx())
            } else {
                (cx - ringRadius - strokeW / 2f - 22.dp.toPx()).coerceAtLeast(84.dp.toPx())
            }
            val ctrlX = (co.anchorX + targetX) / 2f
            val path = Path().apply {
                moveTo(co.anchorX, co.anchorY)
                quadraticTo(ctrlX, co.labelY, targetX, co.labelY)
            }
            drawPath(
                path = path,
                color = co.slice.item.color.copy(alpha = 0.85f),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )

            labelPaint.textAlign = if (co.isRight) Paint.Align.LEFT else Paint.Align.RIGHT
            pctPaint.textAlign = if (co.isRight) Paint.Align.LEFT else Paint.Align.RIGHT
            val textX = if (co.isRight) targetX + 6.dp.toPx() else targetX - 6.dp.toPx()
            val name = co.slice.item.name.let { if (it.length > 14) it.take(13) + "…" else it }
            val pctText = "${co.slice.item.sharePct.roundToInt()}%"

            drawContext.canvas.nativeCanvas.drawText(name, textX, co.labelY - 2.dp.toPx(), labelPaint)
            drawContext.canvas.nativeCanvas.drawText(pctText, textX, co.labelY + 13.dp.toPx(), pctPaint)
        }
    }
}

/**
 * Proportional Accounts Treemap Overview Card inspired by Screenshot 4.
 */
@Composable
fun AccountsTreemapCard(
    accounts: List<AccountEntity>,
    cards: List<CreditCardEntity>,
    currency: String,
    hideBalances: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val totalBalance = accounts.sumOf { it.balance }
    val totalCount = accounts.size + cards.size

    data class TreemapItem(val name: String, val amount: Double, val color: Color)
    val palette = listOf(
        Color(0xFF2196F3),
        Color(0xFF673AB7),
        Color(0xFF009688),
        Color(0xFF8D7B73),
        Color(0xFFD97706),
        Color(0xFFEC4899)
    )
    val treemapItems = remember(accounts, cards) {
        val accList = accounts.map { it.name to abs(it.balance).coerceAtLeast(1.0) to it.balance }
        val cardList = cards.filter { it.outstanding > 0 }.map { it.name to it.outstanding to -it.outstanding }
        (accList + cardList)
            .sortedByDescending { it.first.second }
            .mapIndexed { idx, triple ->
                TreemapItem(triple.first.first, triple.second, palette[idx % palette.size])
            }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("overview_accounts_treemap"),
        shape = RoundedCornerShape(24.dp),
        color = mc.cardBackground,
        tonalElevation = if (mc.isDark) 2.dp else 0.dp,
        shadowElevation = if (mc.isDark) 4.dp else 2.dp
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
                            imageVector = Icons.Rounded.AccountBalance,
                            contentDescription = null,
                            tint = mc.mutedText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "Accounts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "$totalCount ${if (totalCount == 1) "account" else "accounts"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.mutedText
                )
            }

            Text(
                text = MoneyUtils.displayMoney(totalBalance, currency, hideBalances, compact = abs(totalBalance) >= 10000),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Proportional Bento Treemap with animated liquid sheen & spring proportions
            if (treemapItems.isNotEmpty()) {
                val primary = treemapItems.first()
                val rest = treemapItems.drop(1)
                val sumWeight = treemapItems.sumOf { max(1.0, abs(it.amount)) }
                val targetPrimaryWeight = if (rest.isEmpty()) 1f else {
                    (max(1.0, abs(primary.amount)) / sumWeight).toFloat().coerceIn(0.45f, 0.78f)
                }
                val primaryWeight by animateFloatAsState(
                    targetValue = targetPrimaryWeight,
                    animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessLow),
                    label = "treemap_primary_weight"
                )
                val treemapShimmerTransition = rememberInfiniteTransition(label = "treemap_sheen")
                val treemapSheen by treemapShimmerTransition.animateFloat(
                    initialValue = -0.35f,
                    targetValue = 1.35f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 3800, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "treemap_sheen_pos"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Main primary account block with animated sheen
                    Box(
                        modifier = Modifier
                            .weight(primaryWeight)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .drawBehind {
                                drawRect(color = primary.color)
                                val sx = size.width * treemapSheen
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.16f),
                                            Color.Transparent
                                        ),
                                        start = Offset(sx - size.width * 0.25f, 0f),
                                        end = Offset(sx + size.width * 0.25f, size.height)
                                    )
                                )
                            }
                            .padding(12.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Column {
                            Text(
                                text = primary.name,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = MoneyUtils.displayMoney(primary.amount, currency, hideBalances, compact = true),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                    }

                    // Secondary proportional blocks
                    if (rest.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .weight(1f - primaryWeight)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val second = rest.first()
                            val tail = rest.drop(1)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(if (tail.isEmpty()) 1f else 0.42f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(second.color)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (tail.isEmpty()) {
                                    Column {
                                        Text(
                                            text = second.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = MoneyUtils.displayMoney(second.amount, currency, hideBalances, compact = true),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                            if (tail.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(0.58f),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    tail.take(2).forEach { sub ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(sub.color)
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
