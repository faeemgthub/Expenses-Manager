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
        heroPrimary = Color(0xFF1B5FD9),
        heroSecondary = Color(0xFF4285F4),
        heroDeep = Color(0xFF0E3377),
        cardBackground = Color(0xFF1A1F2B),
        surfacePill = Color(0xFF252C3B),
        dividerLine = Color(0xFF333C4F),
        mutedText = Color(0xFF9EAAC0),
        income = IncomeGreen,
        warning = WarningAmber,
        keptGold = KeptGold,
        transfer = TransferBlue,
        danger = DangerRedDark,
        navBarBackground = Color(0xFF171B26),
        navIndicator = Color(0xFF284375),
        fabContainer = Color(0xFFA8C7FA),
        fabContent = Color(0xFF062E6F),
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
    paletteKey: String = "material_you",
    themeMode: String = "auto",
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val spec = paletteByKey(paletteKey)
    val systemDark = isSystemInDarkTheme()
    val useDark = spec.forceDark || themeMode == "dark" || (themeMode == "auto" && systemDark)
    val useDynamic = paletteKey == "material_you" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = when {
        useDynamic && useDark -> dynamicDarkColorScheme(context)
        useDynamic && !useDark -> dynamicLightColorScheme(context)
        useDark -> darkColorScheme(
            primary = spec.darkAccent,
            onPrimary = Color(0xFF081F44),
            primaryContainer = spec.heroPrimary,
            onPrimaryContainer = Color(0xFFEAF2FF),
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
            cardBackground = colorScheme.surfaceContainerLow,
            surfacePill = colorScheme.surfaceContainerHigh,
            dividerLine = colorScheme.outlineVariant,
            mutedText = colorScheme.onSurfaceVariant,
            income = IncomeGreen,
            warning = WarningAmber,
            keptGold = KeptGold,
            transfer = TransferBlue,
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
            income = IncomeGreen,
            warning = WarningAmber,
            keptGold = KeptGold,
            transfer = TransferBlue,
            danger = if (useDark) DangerRedDark else DangerRedLight,
            navBarBackground = if (useDark) spec.darkCard else spec.lightCard,
            navIndicator = if (useDark) spec.heroPrimary.copy(alpha = 0.55f) else spec.lightAccent.copy(alpha = 0.16f),
            fabContainer = if (useDark) spec.darkAccent else spec.lightAccent,
            fabContent = if (useDark) Color(0xFF071E42) else Color.White,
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
