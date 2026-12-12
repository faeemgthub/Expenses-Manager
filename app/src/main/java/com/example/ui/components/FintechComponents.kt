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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import kotlin.math.abs
import kotlin.math.max

/**
 * Clean, flat fintech surface with subtle hairline outline and generous padding.
 * Inspired by Revolut, Monzo, and Material 3 Expressive.
 */
@Composable
fun FintechCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 18.dp,
    cornerRadius: Dp = 22.dp,
    containerColor: Color = LocalMoneyColors.current.cardBackground,
    borderColor: Color = LocalMoneyColors.current.dividerLine.copy(alpha = 0.72f),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Crisp section header with optional right-aligned action label (e.g. "View all", "+ Add").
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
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
 * Clean grouped list container with crisp overline label — ideal for Settings & Accounts.
 */
@Composable
fun FintechGroupedSection(
    overline: String,
    modifier: Modifier = Modifier,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = overline.uppercase(),
                style = MoneyTextStyles.sectionOverline.copy(
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = mc.mutedText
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
 */
@Composable
fun FintechSettingsRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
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
                contentDescription = null,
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = trailingTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron && onClick != null) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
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
