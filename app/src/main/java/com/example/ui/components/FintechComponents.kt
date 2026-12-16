package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.MoneyUtils
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import kotlin.math.abs
import kotlin.math.max

/**
 * Adaptive monetary value text that NEVER truncates with an ellipsis ("...").
 * Formats large numbers compactly (e.g. ₹2.38L, -₹39.95L) or scales down font size cleanly
 * on tight widths, and reveals the exact full amount on tap.
 */
@Composable
fun AdaptiveMoneyText(
    amount: Double,
    currency: String,
    hideBalances: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    compactThreshold: Double = 100_000.0,
    forceCompact: Boolean = false,
    signedPrefix: Boolean = false,
    prefix: String = "",
    suffix: String = "",
    labelForDialog: String = "Exact Amount",
    minFontSize: TextUnit = 11.sp,
    textAlign: TextAlign? = null,
    enableExactDialog: Boolean = true
) {
    val useCompact = forceCompact || abs(amount) >= compactThreshold
    val formattedCore = if (signedPrefix) {
        val sign = if (amount >= 0.0) "+" else "−"
        sign + MoneyUtils.displayMoney(abs(amount), currency, hideBalances, compact = useCompact)
    } else {
        MoneyUtils.displayMoney(amount, currency, hideBalances, compact = useCompact)
    }
    val displayText = "$prefix$formattedCore$suffix"
    val baseFontSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 16.sp
    var currentFontSize by remember(displayText, baseFontSize) { mutableStateOf(baseFontSize) }
    var showExactDialog by remember { mutableStateOf(false) }

    val clickMod = if (enableExactDialog && !hideBalances) {
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { showExactDialog = true }
    } else {
        Modifier
    }

    Text(
        text = displayText,
        style = style.copy(fontSize = currentFontSize),
        color = color,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        onTextLayout = { result ->
            if (result.didOverflowWidth && currentFontSize.value > minFontSize.value) {
                val next = (currentFontSize.value * 0.9f).coerceAtLeast(minFontSize.value)
                if (next < currentFontSize.value) {
                    currentFontSize = next.sp
                }
            }
        },
        modifier = modifier.then(clickMod)
    )

    if (showExactDialog) {
        val exactSigned = if (signedPrefix && amount > 0.0) {
            "+" + MoneyUtils.formatMoneyExact2(amount, currency)
        } else {
            MoneyUtils.formatMoneyExact2(amount, currency)
        }
        AlertDialog(
            onDismissRequest = { showExactDialog = false },
            title = {
                Text(
                    text = labelForDialog,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "$prefix$exactSigned$suffix",
                        style = MoneyTextStyles.kpiAmount.copy(fontSize = 24.sp),
                        color = color
                    )
                    if (useCompact) {
                        Text(
                            text = "Shown compactly as $displayText to fit cleanly on screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalMoneyColors.current.mutedText
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExactDialog = false }) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/**
 * Clean, flat fintech surface with subtle hairline outline and generous padding.
 * Inspired by Revolut, Monzo, and Material 3 Expressive.
 */
@Composable
fun FintechCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 18.dp,
    cornerRadius: Dp = 20.dp,
    containerColor: Color = LocalMoneyColors.current.cardBackground,
    borderColor: Color = LocalMoneyColors.current.dividerLine.copy(
        alpha = if (LocalMoneyColors.current.isDark) 0.72f else 0.95f
    ),
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalMoneyColors.current.isDark
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Crisp section header with optional right-aligned action label (e.g. "View all", "+ Add").
 * Unified style used across Home, Accounts, Reports, More, and Vault.
 */
@Composable
fun FintechSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val mc = LocalMoneyColors.current
    val isPrimaryAction = actionLabel?.trim()?.startsWith("+") == true
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = OutfitDisplay,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    letterSpacing = (-0.2).sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isPrimaryAction) MaterialTheme.colorScheme.primary else mc.mutedText
                )
            }
        }
    }
}

/**
 * Subtle hairline divider inside grouped lists and transaction timelines.
 */
@Composable
fun FintechHairlineDivider(
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 16.dp
) {
    val mc = LocalMoneyColors.current
    HorizontalDivider(
        modifier = modifier.padding(horizontal = horizontalInset),
        thickness = 0.75.dp,
        color = mc.dividerLine.copy(alpha = 0.65f)
    )
}

/**
 * Clean grouped list container with unified section header style matching FintechSectionHeader.
 */
@Composable
fun FintechGroupedSection(
    overline: String,
    modifier: Modifier = Modifier,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = overline,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = OutfitDisplay,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    letterSpacing = (-0.2).sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailingHeader != null) trailingHeader()
        }
        FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
            content()
        }
    }
}

/**
 * Clean tappable row inside a FintechGroupedSection (iOS/Revolut/Material 3 style).
 * Supports [valueText] rendered cleanly on its own line below the label so current setting values
 * never get squeezed or truncated on the right.
 */
@Composable
fun FintechSettingsRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    valueText: String? = null,
    valueTextColor: Color = MaterialTheme.colorScheme.primary,
    titleMaxLines: Int = 2,
    subtitleMaxLines: Int = 2,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailingText: String? = null,
    trailingTextColor: Color = LocalMoneyColors.current.mutedText,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconTint.copy(alpha = if (mc.isDark) 0.16f else 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (onClick != null) title else null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!valueText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = valueTextColor.copy(alpha = if (mc.isDark) 0.15f else 0.10f)
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = valueTextColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (trailingContent != null) {
            trailingContent()
        } else {
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = trailingTextColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (showChevron && onClick != null) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Open $title",
                    tint = mc.mutedText.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Resolves a crisp Material Rounded icon for standard categories, or null if a custom emoji fits better.
 */
fun categoryVectorIcon(categoryName: String): ImageVector? {
    val n = categoryName.trim().lowercase()
    return when {
        n.contains("food") || n.contains("dining") || n.contains("restaurant") || n.contains("cafe") -> Icons.Rounded.Restaurant
        n.contains("grocer") || n.contains("supermarket") -> Icons.Rounded.LocalGroceryStore
        n.contains("transport") || n.contains("commute") || n.contains("cab") || n.contains("uber") || n.contains("fuel") -> Icons.Rounded.DirectionsCar
        n.contains("travel") || n.contains("flight") || n.contains("hotel") -> Icons.Rounded.Flight
        n.contains("shop") || n.contains("cloth") || n.contains("amazon") -> Icons.Rounded.ShoppingBag
        n.contains("bill") || n.contains("util") || n.contains("electric") || n.contains("internet") || n.contains("phone") -> Icons.Rounded.ReceiptLong
        n.contains("rent") || n.contains("home") || n.contains("house") -> Icons.Rounded.Home
        n.contains("health") || n.contains("med") || n.contains("doctor") || n.contains("gym") -> Icons.Rounded.HealthAndSafety
        n.contains("entertain") || n.contains("movie") || n.contains("music") || n.contains("game") -> Icons.Rounded.Movie
        n.contains("sub") || n.contains("stream") -> Icons.Rounded.Subscriptions
        n.contains("edu") || n.contains("book") || n.contains("course") -> Icons.Rounded.School
        n.contains("invest") || n.contains("sip") || n.contains("stock") || n.contains("mutual") -> Icons.Rounded.TrendingUp
        n.contains("income") || n.contains("salary") || n.contains("bonus") || n.contains("freelance") -> Icons.Rounded.AccountBalanceWallet
        n.contains("gift") || n.contains("donat") -> Icons.Rounded.CardGiftcard
        n.contains("emi") || n.contains("loan") -> Icons.Rounded.AccountBalance
        n.contains("card") -> Icons.Rounded.CreditCard
        n.contains("pet") -> Icons.Rounded.Pets
        n.contains("other") || n.contains("misc") -> Icons.Rounded.Category
        else -> null
    }
}

/**
 * Clean category icon container (vector icon for standard categories, emoji fallback for custom ones).
 */
@Composable
fun CategoryIconTile(
    categoryName: String,
    emoji: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    cornerRadius: Dp = 14.dp,
    selected: Boolean = false
) {
    val mc = LocalMoneyColors.current
    val vector = categoryVectorIcon(categoryName)
    val bg = if (selected) color else color.copy(alpha = if (mc.isDark) 0.18f else 0.13f)
    val tint = if (selected) Color.White else color

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        if (vector != null) {
            Icon(
                imageVector = vector,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size * 0.50f)
            )
        } else {
            Text(
                text = emoji.ifBlank { "●" },
                fontSize = (size.value * 0.44f).sp
            )
        }
    }
}

/**
 * Minimal fintech sparkline graph with smooth cubic line + soft gradient fade.
 */
@Composable
fun FintechSparkline(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: 0.0
        val maxVal = points.maxOrNull() ?: 1.0
        val span = (maxVal - minVal).takeIf { it > 0.01 } ?: max(1.0, abs(maxVal) * 0.25 + 1.0)
        val padY = 4.dp.toPx()
        val padX = 2.dp.toPx()
        val w = (size.width - padX * 2f).coerceAtLeast(1f)
        val h = (size.height - padY * 2f).coerceAtLeast(1f)

        val coords = points.mapIndexed { idx, v ->
            val x = padX + w * (idx.toFloat() / (points.size - 1).toFloat())
            val norm = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            val y = padY + h * (1f - norm)
            Offset(x, y)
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
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Terminal live dot
        val last = coords.last()
        drawCircle(color = lineColor.copy(alpha = 0.28f), radius = 6.dp.toPx(), center = last)
        drawCircle(color = lineColor, radius = 3.2.dp.toPx(), center = last)
    }
}
