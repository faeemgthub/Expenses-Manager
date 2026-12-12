package com.example.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Payments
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors
import java.util.Calendar
import java.util.TimeZone

@Composable
fun MoneyCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = mc.cardBackground,
        border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.72f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    val mc = LocalMoneyColors.current
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(
            fontFamily = com.example.ui.theme.OutfitDisplay,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            letterSpacing = (-0.1).sp
        ),
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.86f),
        modifier = modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
fun AnimatedProgressBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    trackColor: Color = LocalMoneyColors.current.dividerLine
) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
        label = "bar_progress"
    )
    val animatedColor by animateColorAsState(
        targetValue = color,
        label = "bar_color"
    )
    val shimmerTransition = rememberInfiniteTransition(label = "bar_charge_shimmer")
    val shimmerX by shimmerTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bar_shimmer_x"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(trackColor)
    ) {
        if (animatedFraction > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(height / 2))
                    .drawBehind {
                        drawRect(color = animatedColor)
                        val cx = size.width * shimmerX
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.35f),
                                    Color.Transparent
                                ),
                                startX = cx - size.width * 0.25f,
                                endX = cx + size.width * 0.25f
                            )
                        )
                    }
            )
        }
    }
}

@Composable
fun SegmentedHeroProgressBar(
    fraction: Float,
    isOverBudget: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
        label = "hero_bar"
    )
    val pulseTransition = rememberInfiniteTransition(label = "hero_seg_pulse")
    val activeAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_seg_alpha"
    )
    val fillColor = if (isOverBudget) Color(0xFFFECACA) else Color.White
    val trackColor = Color.White.copy(alpha = 0.24f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
    ) {
        val segments = 10
        val gap = 3.dp.toPx()
        val segWidth = (size.width - gap * (segments - 1)) / segments
        val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        val filledTotalWidth = size.width * animatedFraction

        for (i in 0 until segments) {
            val left = i * (segWidth + gap)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left, 0f),
                size = Size(segWidth, size.height),
                cornerRadius = corner
            )
            val overlap = (filledTotalWidth - left).coerceIn(0f, segWidth)
            if (overlap > 0f) {
                val isLeadingSegment = overlap < segWidth || ((i + 1) * (segWidth + gap) >= filledTotalWidth && i < segments - 1)
                drawRoundRect(
                    color = if (isLeadingSegment) fillColor.copy(alpha = activeAlpha) else fillColor,
                    topLeft = Offset(left, 0f),
                    size = Size(overlap, size.height),
                    cornerRadius = corner
                )
            }
        }
    }
}

@Composable
fun AlertBanner(alert: AlertBannerItem, modifier: Modifier = Modifier) {
    val mc = LocalMoneyColors.current
    val bgColor = if (alert.isUrgent) mc.danger.copy(alpha = 0.14f) else mc.warning.copy(alpha = 0.16f)
    val borderColor = if (alert.isUrgent) mc.danger else mc.warning

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = "Alert",
                tint = borderColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = alert.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun PillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dotColor: Color? = null
) {
    val mc = LocalMoneyColors.current
    val bg = if (selected) MaterialTheme.colorScheme.primary else mc.surfacePill
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg
            )
        }
    }
}

@Composable
fun MoneyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isPassword: Boolean = false,
    readOnly: Boolean = false
) {
    val mc = LocalMoneyColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )
        }
        TextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = if (placeholder.isNotEmpty()) {
                { Text(placeholder, color = mc.mutedText) }
            } else null,
            singleLine = singleLine,
            minLines = minLines,
            readOnly = readOnly,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = mc.surfacePill,
                unfocusedContainerColor = mc.surfacePill,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyDropdown(
    label: String,
    selectedLabel: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )
        }
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            TextField(
                value = selectedLabel,
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = mc.surfacePill,
                    unfocusedContainerColor = mc.surfacePill,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEachIndexed { idx, opt ->
                    DropdownMenuItem(
                        text = { Text(opt) },
                        onClick = {
                            onSelect(idx)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerField(
    label: String,
    dateYmd: String,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    allowClear: Boolean = false
) {
    val mc = LocalMoneyColors.current
    var showPicker by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable { showPicker = true },
            shape = RoundedCornerShape(16.dp),
            color = mc.surfacePill
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (dateYmd.isBlank()) "Select date" else dateYmd,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (dateYmd.isBlank()) mc.mutedText else MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = "Choose date",
                    tint = mc.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (showPicker) {
        val initialMillis = remember(dateYmd) {
            val parts = dateYmd.split("-")
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            if (parts.size == 3) {
                val y = parts[0].toIntOrNull()
                val m = parts[1].toIntOrNull()?.minus(1)
                val d = parts[2].toIntOrNull()
                if (y != null && m != null && d != null) {
                    cal.set(y, m, d, 12, 0, 0)
                }
            }
            cal.timeInMillis
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
                        cal.timeInMillis = ms
                        onDateSelected(
                            MoneyUtils.formatYmd(
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            )
                        )
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (allowClear && dateYmd.isNotBlank()) {
                        TextButton(onClick = {
                            onDateSelected("")
                            showPicker = false
                        }) { Text("Clear") }
                    }
                    TextButton(onClick = { showPicker = false }) { Text("Cancel") }
                }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
fun CalculatorKeypad(
    onKeyPress: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val rows = listOf(
        listOf("1", "2", "3", "+"),
        listOf("4", "5", "6", "-"),
        listOf("7", "8", "9", "*"),
        listOf(".", "0", "b", "=")
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { key ->
                    val isOp = key in listOf("+", "-", "*", "=")
                    val display = when (key) {
                        "-" -> "−"
                        "*" -> "×"
                        "b" -> "⌫"
                        else -> key
                    }
                    val bgColor = if (isOp) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    } else {
                        mc.surfacePill
                    }
                    val fgColor = if (isOp) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onKeyPress(key) }
                            .testTag("calc_key_$key"),
                        shape = RoundedCornerShape(18.dp),
                        color = bgColor
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = display,
                                fontFamily = JetBrainsMono,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStateBox(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = mc.mutedText.copy(alpha = 0.6f),
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = mc.mutedText,
            textAlign = TextAlign.Center
        )
        if (subtitle.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountSelectorButtons(
    label: String,
    options: List<com.example.ui.AccountOption>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAddCardClick: (() -> Unit)? = null
) {
    val mc = LocalMoneyColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            options.forEach { opt ->
                val isSelected = opt.key == selectedKey
                val isCash = !opt.isCard && opt.label.contains("cash", ignoreCase = true)
                val icon = when {
                    opt.isCard -> Icons.Rounded.CreditCard
                    isCash -> Icons.Rounded.Payments
                    else -> Icons.Rounded.AccountBalance
                }
                val containerColor = when {
                    isSelected && opt.isCard -> MaterialTheme.colorScheme.secondary
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> mc.surfacePill
                }
                val contentColor = when {
                    isSelected && opt.isCard -> MaterialTheme.colorScheme.onSecondary
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val borderStroke = if (isSelected) {
                    BorderStroke(1.5.dp, containerColor)
                } else {
                    BorderStroke(1.dp, mc.dividerLine)
                }

                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelect(opt.key) }
                        .testTag("pm_btn_${opt.key}"),
                    shape = RoundedCornerShape(16.dp),
                    color = containerColor,
                    border = borderStroke,
                    shadowElevation = if (isSelected) 3.dp else 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = contentColor
                            )
                            if (opt.subtitle.isNotBlank()) {
                                Text(
                                    text = opt.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentColor.copy(alpha = if (isSelected) 0.85f else 0.7f)
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (onAddCardClick != null) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onAddCardClick)
                        .testTag("pm_btn_add_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddCard,
                            contentDescription = "Add Credit Card",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "+ Card",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickDateSelector(
    dateYmd: String,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val today = remember { MoneyUtils.todayYmd() }
    val yesterday = remember { MoneyUtils.yesterdayYmd() }
    val isCustom = dateYmd != today && dateYmd != yesterday
    var showPicker by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PillChip(
            label = "Today",
            selected = dateYmd == today,
            onClick = { onDateSelected(today) },
            modifier = Modifier.testTag("date_today_btn")
        )
        PillChip(
            label = "Yesterday",
            selected = dateYmd == yesterday,
            onClick = { onDateSelected(yesterday) },
            modifier = Modifier.testTag("date_yesterday_btn")
        )
        Surface(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 38.dp)
                .clip(CircleShape)
                .clickable { showPicker = true }
                .testTag("date_custom_btn"),
            shape = CircleShape,
            color = if (isCustom) MaterialTheme.colorScheme.primary else mc.surfacePill
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = "Pick date",
                    tint = if (isCustom) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isCustom) dateYmd else "Pick date",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isCustom) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

    if (showPicker) {
        val initialMillis = remember(dateYmd) {
            val parts = dateYmd.split("-")
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            if (parts.size == 3) {
                val y = parts[0].toIntOrNull()
                val m = parts[1].toIntOrNull()?.minus(1)
                val d = parts[2].toIntOrNull()
                if (y != null && m != null && d != null) {
                    cal.set(y, m, d, 12, 0, 0)
                }
            }
            cal.timeInMillis
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
                        cal.timeInMillis = ms
                        onDateSelected(
                            MoneyUtils.formatYmd(
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            )
                        )
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }
}
