package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.EmptyStateBox
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import kotlin.math.max

private enum class FlowDimension(val label: String) {
    CATEGORIES("Categories"),
    PEOPLE("People"),
    ACCOUNTS("Accounts")
}

private data class FlowLink(
    val leftName: String,
    val rightName: String,
    val amount: Double,
    val color: Color
)

private data class FlowNodeLayout(
    val name: String,
    val total: Double,
    val color: Color,
    val topPx: Float,
    val heightPx: Float
) {
    val centerY: Float get() = topPx + heightPx / 2f
}

/**
 * Interactive Sankey Spending Flow visualizer inspired by Screenshot 6.
 */
@Composable
fun SpendingFlowScreen(
    uiState: ExpenseUiState,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val mc = LocalMoneyColors.current

    var dimension by remember { mutableStateOf(FlowDimension.CATEGORIES) }
    var allTime by remember { mutableStateOf(false) }
    var focusedLeftNode by remember { mutableStateOf<String?>(null) }

    val sourceTxs = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth, allTime) {
        val base = if (allTime) uiState.transactions else uiState.transactionsForMonth()
        base.distinctBy { it.id }.filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) && it.amount > 0 }
    }

    val links = remember(sourceTxs, dimension, uiState.categories, uiState.accounts, uiState.cards, uiState.ious) {
        val colorPalette = listOf(
            Color(0xFFE11D48), Color(0xFFF59E0B), Color(0xFF2563EB),
            Color(0xFF16A34A), Color(0xFF9333EA), Color(0xFF0D9488), Color(0xFFEA580C)
        )
        when (dimension) {
            FlowDimension.CATEGORIES -> {
                val grouped = mutableMapOf<Pair<String, String>, Double>()
                sourceTxs.forEach { tx ->
                    val left = tx.category.ifBlank { "Other" }
                    val right = tx.note.trim().ifBlank { "$left item" }
                    val key = left to right
                    grouped[key] = MoneyUtils.addMoney(grouped[key] ?: 0.0, tx.amount)
                }
                grouped.entries
                    .sortedByDescending { it.value }
                    .take(14)
                    .map { (pair, amt) ->
                        val catColor = parseHexColor(uiState.categoryInfo(pair.first).colorHex)
                        FlowLink(pair.first, pair.second, amt, catColor)
                    }
            }
            FlowDimension.ACCOUNTS -> {
                val grouped = mutableMapOf<Pair<String, String>, Double>()
                sourceTxs.forEach { tx ->
                    val left = uiState.paymentModeName(tx.paymentMode).ifBlank { "Unspecified" }
                    val right = tx.category.ifBlank { "Other" }
                    val key = left to right
                    grouped[key] = MoneyUtils.addMoney(grouped[key] ?: 0.0, tx.amount)
                }
                val leftKeys = grouped.keys.map { it.first }.distinct()
                grouped.entries
                    .sortedByDescending { it.value }
                    .take(14)
                    .map { (pair, amt) ->
                        val c = colorPalette[leftKeys.indexOf(pair.first).coerceAtLeast(0) % colorPalette.size]
                        FlowLink(pair.first, pair.second, amt, c)
                    }
            }
            FlowDimension.PEOPLE -> {
                val grouped = mutableMapOf<Pair<String, String>, Double>()
                // Combine IOUs (lent/borrowed) + tagged/noted counterparties
                uiState.ious.forEach { iou ->
                    val left = iou.person.ifBlank { "Friend" }
                    val right = if (iou.isLent) "Lent" else "Borrowed"
                    val key = left to right
                    grouped[key] = MoneyUtils.addMoney(grouped[key] ?: 0.0, iou.amount)
                }
                if (grouped.isEmpty()) {
                    // Fallback to Merchant / Note -> Category so the view is always rich & insightful
                    sourceTxs.forEach { tx ->
                        val left = tx.note.trim().ifBlank { tx.category }
                        val right = tx.category
                        val key = left to right
                        grouped[key] = MoneyUtils.addMoney(grouped[key] ?: 0.0, tx.amount)
                    }
                }
                val leftKeys = grouped.keys.map { it.first }.distinct()
                grouped.entries
                    .sortedByDescending { it.value }
                    .take(14)
                    .map { (pair, amt) ->
                        val c = colorPalette[leftKeys.indexOf(pair.first).coerceAtLeast(0) % colorPalette.size]
                        FlowLink(pair.first, pair.second, amt, c)
                    }
            }
        }
    }

    val leftTotals = remember(links) {
        links.groupBy { it.leftName }
            .map { (name, list) -> Triple(name, list.sumOf { it.amount }, list.first().color) }
            .sortedByDescending { it.second }
    }
    val rightTotals = remember(links) {
        links.groupBy { it.rightName }
            .map { (name, list) -> Triple(name, list.sumOf { it.amount }, list.maxBy { it.amount }.color) }
            .sortedByDescending { it.second }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar matching Screenshot 6
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("spending_flow_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Spending flow",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (allTime) "All time" else MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth),
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                allTime = !allTime
                                focusedLeftNode = null
                            },
                            modifier = Modifier.testTag("spending_flow_filter")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Toggle period",
                                tint = if (allTime) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                            )
                        }
                        IconButton(
                            onClick = { focusedLeftNode = null },
                            modifier = Modifier.testTag("spending_flow_refresh")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset focus",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }

                // Scrollable Sankey Flow Body
                if (links.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateBox(
                            icon = Icons.Rounded.AccountTree,
                            title = "No spending flows yet",
                            subtitle = if (allTime) "Add expenses to see how your money flows across categories and accounts."
                            else "No expenses in this month. Tap the filter icon above to view All Time."
                        )
                    }
                } else {
                    val density = LocalDensity.current
                    val nodeHeightDp = 56.dp
                    val nodeGapDp = 12.dp
                    val rightRowHeightDp = 42.dp
                    val rightGapDp = 8.dp

                    val leftTotalH = leftTotals.size * (56 + 12) + 24
                    val rightTotalH = rightTotals.size * (42 + 8) + 24
                    val canvasHeightDp = max(460, max(leftTotalH, rightTotalH)).dp

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 96.dp, top = 8.dp)
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(canvasHeightDp)
                        ) {
                            val totalWidthPx = with(density) { maxWidth.toPx() }
                            val leftNodeWidthDp = 148.dp
                            val leftBarX = with(density) { 12.dp.toPx() }
                            val leftRibbonStartX = with(density) { (12.dp + leftNodeWidthDp).toPx() }
                            val rightBarX = totalWidthPx * 0.60f

                            // Compute Y layouts
                            val leftLayouts = remember(leftTotals, density) {
                                val nh = with(density) { nodeHeightDp.toPx() }
                                val ng = with(density) { nodeGapDp.toPx() }
                                var y = with(density) { 10.dp.toPx() }
                                leftTotals.map { (name, tot, col) ->
                                    val layout = FlowNodeLayout(name, tot, col, y, nh)
                                    y += nh + ng
                                    layout
                                }
                            }
                            val rightLayouts = remember(rightTotals, density) {
                                val nh = with(density) { rightRowHeightDp.toPx() }
                                val ng = with(density) { rightGapDp.toPx() }
                                var y = with(density) { 10.dp.toPx() }
                                rightTotals.map { (name, tot, col) ->
                                    val layout = FlowNodeLayout(name, tot, col, y, nh)
                                    y += nh + ng
                                    layout
                                }
                            }
                            val leftMap = leftLayouts.associateBy { it.name }
                            val rightMap = rightLayouts.associateBy { it.name }
                            val maxLinkVal = max(1.0, links.maxOf { it.amount })

                            // Sankey Bezier Ribbons + Vertical Color Bars Canvas
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val barW = 6.dp.toPx()
                                val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

                                // Left accent rails
                                leftLayouts.forEach { ln ->
                                    val active = focusedLeftNode == null || focusedLeftNode == ln.name
                                    drawRoundRect(
                                        color = ln.color.copy(alpha = if (active) 0.9f else 0.25f),
                                        topLeft = Offset(leftBarX, ln.topPx),
                                        size = Size(barW, ln.heightPx),
                                        cornerRadius = corner
                                    )
                                }

                                // Curved Sankey ribbons
                                links.forEach { link ->
                                    val lNode = leftMap[link.leftName] ?: return@forEach
                                    val rNode = rightMap[link.rightName] ?: return@forEach
                                    val active = focusedLeftNode == null || focusedLeftNode == link.leftName
                                    val frac = (link.amount / maxLinkVal).toFloat()
                                    val bandH = (3.dp.toPx() + frac * 18.dp.toPx()).coerceIn(3f, 24.dp.toPx())

                                    val startX = leftRibbonStartX - 2.dp.toPx()
                                    val endX = rightBarX
                                    val midX = (startX + endX) / 2f

                                    val topStart = lNode.centerY - bandH / 2f
                                    val botStart = lNode.centerY + bandH / 2f
                                    val topEnd = rNode.centerY - bandH / 2f
                                    val botEnd = rNode.centerY + bandH / 2f

                                    val ribbon = Path().apply {
                                        moveTo(startX, topStart)
                                        cubicTo(midX, topStart, midX, topEnd, endX, topEnd)
                                        lineTo(endX, botEnd)
                                        cubicTo(midX, botEnd, midX, botStart, startX, botStart)
                                        close()
                                    }
                                    drawPath(
                                        path = ribbon,
                                        color = link.color.copy(alpha = if (active) 0.36f else 0.08f)
                                    )
                                }

                                // Right target bar caps
                                rightLayouts.forEach { rn ->
                                    val linkedToFocus = focusedLeftNode == null ||
                                        links.any { it.leftName == focusedLeftNode && it.rightName == rn.name }
                                    val capH = (12.dp.toPx() + (rn.total / maxLinkVal).toFloat() * 18.dp.toPx()).coerceAtMost(rn.heightPx)
                                    drawRoundRect(
                                        color = rn.color.copy(alpha = if (linkedToFocus) 0.95f else 0.22f),
                                        topLeft = Offset(rightBarX, rn.centerY - capH / 2f),
                                        size = Size(barW, capH),
                                        cornerRadius = corner
                                    )
                                }
                            }

                            // Left interactive pill nodes
                            leftLayouts.forEach { ln ->
                                val isSelected = focusedLeftNode == ln.name
                                val dimmed = focusedLeftNode != null && !isSelected
                                val topDp = with(density) { ln.topPx.toDp() }
                                Surface(
                                    modifier = Modifier
                                        .offset(x = 22.dp, y = topDp)
                                        .width(leftNodeWidthDp - 10.dp)
                                        .height(nodeHeightDp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            focusedLeftNode = if (focusedLeftNode == ln.name) null else ln.name
                                        }
                                        .testTag("flow_left_${ln.name}"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = mc.cardBackground.copy(alpha = if (dimmed) 0.55f else 0.96f),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.4.dp,
                                        color = ln.color.copy(alpha = if (dimmed) 0.35f else 0.95f)
                                    ),
                                    shadowElevation = if (isSelected) 4.dp else 1.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = ln.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dimmed) 0.5f else 1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = MoneyUtils.displayMoney(ln.total, uiState.currency, uiState.hideBalances),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.mutedText.copy(alpha = if (dimmed) 0.5f else 1f),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            // Right target labels
                            val rightLabelStartDp = with(density) { (rightBarX + 12.dp.toPx()).toDp() }
                            rightLayouts.forEach { rn ->
                                val linked = focusedLeftNode == null ||
                                    links.any { it.leftName == focusedLeftNode && it.rightName == rn.name }
                                val topDp = with(density) { rn.topPx.toDp() }
                                Column(
                                    modifier = Modifier
                                        .offset(x = rightLabelStartDp, y = topDp)
                                        .width((maxWidth - rightLabelStartDp - 10.dp).coerceAtLeast(80.dp))
                                        .height(rightRowHeightDp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = rn.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (linked) 1f else 0.35f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = MoneyUtils.displayMoney(rn.total, uiState.currency, uiState.hideBalances),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText.copy(alpha = if (linked) 1f else 0.35f),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Floating Bottom 3-Segment Switcher matching Screenshot 6
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .fillMaxWidth(),
                shape = CircleShape,
                color = mc.cardBackground,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, mc.dividerLine)
            ) {
                Row(
                    modifier = Modifier.padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FlowDimension.entries.forEach { dim ->
                        val selected = dimension == dim
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    dimension = dim
                                    focusedLeftNode = null
                                }
                                .testTag("flow_tab_${dim.name.lowercase()}"),
                            shape = CircleShape,
                            color = if (selected) mc.heroPrimary else Color.Transparent
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = dim.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color(0xFFFCEEE6) else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
