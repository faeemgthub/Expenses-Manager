package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class MoneyExtendedColors(
    val heroPrimary: Color,
    val heroSecondary: Color,
    val heroDeep: Color,
    val cardBackground: Color,
    val surfacePill: Color,
    val dividerLine: Color,
    val mutedText: Color,
    val income: Color,
    val warning: Color,
    val keptGold: Color,
    val transfer: Color,
    val danger: Color,
    val navBarBackground: Color,
    val navIndicator: Color,
    val fabContainer: Color,
    val fabContent: Color,
    val isDark: Boolean
)

val LocalMoneyColors = staticCompositionLocalOf {
    MoneyExtendedColors(
        heroPrimary = Color(0xFF7B3E23),
        heroSecondary = Color(0xFF9E5636),
        heroDeep = Color(0xFF5D2D18),
        cardBackground = Color(0xFF28201C),
        surfacePill = Color(0xFF362B26),
        dividerLine = Color(0xFF443730),
        mutedText = Color(0xFFB5A49B),
        income = IncomeGreen,
        warning = WarningAmber,
        keptGold = KeptGold,
        transfer = TransferBlue,
        danger = DangerRedDark,
        navBarBackground = Color(0xFF241C19),
        navIndicator = Color(0xFF573B2E),
        fabContainer = Color(0xFF7B3E23),
        fabContent = Color(0xFFFCEEE6),
        isDark = true
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ExpenseManagerTheme(
    paletteKey: String = "espresso",
    themeMode: String = "dark",
    content: @Composable () -> Unit
) {
    val spec = paletteByKey(paletteKey)
    val systemDark = isSystemInDarkTheme()
    val useDark = spec.forceDark || themeMode == "dark" || (themeMode == "auto" && systemDark)

    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = spec.darkAccent,
            onPrimary = Color(0xFF261209),
            primaryContainer = spec.heroPrimary,
            onPrimaryContainer = Color(0xFFFCEEE6),
            secondary = spec.heroSecondary,
            onSecondary = Color.White,
            background = spec.darkBg,
            onBackground = spec.darkText,
            surface = spec.darkCard,
            onSurface = spec.darkText,
            surfaceVariant = spec.darkSurfaceVariant,
            onSurfaceVariant = spec.darkMuted,
            outline = spec.darkLine,
            outlineVariant = spec.darkLine,
            error = DangerRedDark,
            onError = Color(0xFF2D0606)
        )
    } else {
        lightColorScheme(
            primary = spec.lightAccent,
            onPrimary = Color.White,
            primaryContainer = spec.lightSurfaceVariant,
            onPrimaryContainer = spec.lightAccent,
            secondary = spec.heroSecondary,
            onSecondary = Color.White,
            background = spec.lightBg,
            onBackground = spec.lightText,
            surface = spec.lightCard,
            onSurface = spec.lightText,
            surfaceVariant = spec.lightSurfaceVariant,
            onSurfaceVariant = spec.lightMuted,
            outline = spec.lightLine,
            outlineVariant = spec.lightLine,
            error = DangerRedLight,
            onError = Color.White
        )
    }

    val extended = MoneyExtendedColors(
        heroPrimary = spec.heroPrimary,
        heroSecondary = spec.heroSecondary,
        heroDeep = spec.heroDeep,
        cardBackground = if (useDark) spec.darkCard else spec.lightCard,
        surfacePill = if (useDark) spec.darkSurfaceVariant else spec.lightSurfaceVariant,
        dividerLine = if (useDark) spec.darkLine else spec.lightLine,
        mutedText = if (useDark) spec.darkMuted else spec.lightMuted,
        income = IncomeGreen,
        warning = WarningAmber,
        keptGold = KeptGold,
        transfer = TransferBlue,
        danger = if (useDark) DangerRedDark else DangerRedLight,
        navBarBackground = if (useDark) spec.darkCard else spec.lightCard,
        navIndicator = if (useDark) spec.heroPrimary.copy(alpha = 0.52f) else spec.lightAccent.copy(alpha = 0.16f),
        fabContainer = if (useDark) spec.heroPrimary else spec.lightAccent,
        fabContent = Color(0xFFFCEEE6),
        isDark = useDark
    )

    CompositionLocalProvider(LocalMoneyColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
