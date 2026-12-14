package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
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
        heroPrimary = Color(0xFF9E522B),
        heroSecondary = Color(0xFFE99A70),
        heroDeep = Color(0xFF231812),
        cardBackground = Color(0xFF241D18),
        surfacePill = Color(0xFF30251E),
        dividerLine = Color(0xFF3C2F27),
        mutedText = Color(0xFFB8ADA3),
        income = IncomeGreen,
        warning = WarningAmber,
        keptGold = KeptGold,
        transfer = TransferBlue,
        danger = DangerRedDark,
        navBarBackground = Color(0xFF1B1612),
        navIndicator = Color(0x33E99A70),
        fabContainer = Color(0xFFE99A70),
        fabContent = Color(0xFF1B100A),
        isDark = true
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun ExpenseManagerTheme(
    paletteKey: String = "espresso",
    themeMode: String = "auto",
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val requestedSpec = paletteByKey(paletteKey)
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> requestedSpec.forceDark || systemDark
    }
    val spec = if (!useDark && requestedSpec.forceDark) paletteByKey("espresso") else requestedSpec
    val useDynamic = paletteKey == "material_you" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = when {
        useDynamic && useDark -> dynamicDarkColorScheme(context)
        useDynamic && !useDark -> dynamicLightColorScheme(context)
        useDark -> darkColorScheme(
            primary = spec.darkAccent,
            onPrimary = Color(0xFF1A100B),
            primaryContainer = spec.heroPrimary,
            onPrimaryContainer = Color(0xFFFFF5EE),
            secondary = spec.heroSecondary,
            onSecondary = Color.White,
            secondaryContainer = spec.darkSurfaceVariant,
            onSecondaryContainer = spec.darkText,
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
        else -> lightColorScheme(
            primary = spec.lightAccent,
            onPrimary = Color.White,
            primaryContainer = spec.lightSurfaceVariant,
            onPrimaryContainer = spec.lightAccent,
            secondary = spec.heroSecondary,
            onSecondary = Color.White,
            secondaryContainer = spec.lightSurfaceVariant,
            onSecondaryContainer = spec.lightText,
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

    val extended = if (useDynamic) {
        // Harmonize hero, cards, pills, and navigation directly with the user's Material You wallpaper palette
        val heroDeep = if (useDark) {
            lerp(colorScheme.primaryContainer, Color(0xFF080D18), 0.52f)
        } else {
            lerp(colorScheme.primary, Color(0xFF0B1C3D), 0.36f)
        }
        val heroPrimary = if (useDark) {
            lerp(colorScheme.primaryContainer, colorScheme.primary, 0.25f)
        } else {
            colorScheme.primary
        }
        val heroSecondary = if (useDark) {
            lerp(colorScheme.primary, colorScheme.tertiary, 0.30f)
        } else {
            lerp(colorScheme.primary, colorScheme.tertiary, 0.25f)
        }
        MoneyExtendedColors(
            heroPrimary = heroPrimary,
            heroSecondary = heroSecondary,
            heroDeep = heroDeep,
            cardBackground = if (useDark) colorScheme.surfaceContainerLow else colorScheme.surfaceContainerLowest,
            surfacePill = colorScheme.surfaceContainerHigh,
            dividerLine = colorScheme.outlineVariant,
            mutedText = colorScheme.onSurfaceVariant,
            income = if (useDark) IncomeGreen else IncomeGreenDeep,
            warning = if (useDark) WarningAmberDark else WarningAmberLight,
            keptGold = if (useDark) KeptGoldDark else KeptGoldLight,
            transfer = if (useDark) TransferBlueDark else TransferBlueLight,
            danger = if (useDark) DangerRedDark else DangerRedLight,
            navBarBackground = colorScheme.surfaceContainer,
            navIndicator = colorScheme.secondaryContainer,
            fabContainer = colorScheme.primaryContainer,
            fabContent = colorScheme.onPrimaryContainer,
            isDark = useDark
        )
    } else {
        MoneyExtendedColors(
            heroPrimary = spec.heroPrimary,
            heroSecondary = spec.heroSecondary,
            heroDeep = spec.heroDeep,
            cardBackground = if (useDark) spec.darkCard else spec.lightCard,
            surfacePill = if (useDark) spec.darkSurfaceVariant else spec.lightSurfaceVariant,
            dividerLine = if (useDark) spec.darkLine else spec.lightLine,
            mutedText = if (useDark) spec.darkMuted else spec.lightMuted,
            income = if (useDark) IncomeGreen else IncomeGreenDeep,
            warning = if (useDark) WarningAmberDark else WarningAmberLight,
            keptGold = if (useDark) KeptGoldDark else KeptGoldLight,
            transfer = if (useDark) TransferBlueDark else TransferBlueLight,
            danger = if (useDark) DangerRedDark else DangerRedLight,
            navBarBackground = if (useDark) lerp(spec.darkBg, spec.darkCard, 0.45f) else spec.lightCard,
            navIndicator = if (useDark) spec.darkAccent.copy(alpha = 0.20f) else spec.lightAccent.copy(alpha = 0.14f),
            fabContainer = if (useDark) spec.darkAccent else spec.lightAccent,
            fabContent = if (useDark) Color(0xFF1B100A) else Color.White,
            isDark = useDark
        )
    }

    CompositionLocalProvider(LocalMoneyColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
