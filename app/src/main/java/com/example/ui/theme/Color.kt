package com.example.ui.theme

import androidx.compose.ui.graphics.Color

data class AppPaletteSpec(
    val key: String,
    val displayName: String,
    val lightAccent: Color,
    val darkAccent: Color,
    val heroPrimary: Color,
    val heroSecondary: Color,
    val heroDeep: Color,
    val lightBg: Color,
    val lightCard: Color,
    val lightSurfaceVariant: Color,
    val lightLine: Color,
    val lightText: Color,
    val lightMuted: Color,
    val darkBg: Color,
    val darkCard: Color,
    val darkSurfaceVariant: Color,
    val darkLine: Color,
    val darkText: Color,
    val darkMuted: Color,
    val forceDark: Boolean = false
)

val AppPalettes: List<AppPaletteSpec> = listOf(
    AppPaletteSpec(
        key = "espresso",
        displayName = "Copper & Espresso",
        lightAccent = Color(0xFF9A3E14),
        darkAccent = Color(0xFFE99A70),
        heroPrimary = Color(0xFF9E522B),
        heroSecondary = Color(0xFFE99A70),
        heroDeep = Color(0xFF231812),
        lightBg = Color(0xFFF2ECE6),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFE9E0D7),
        lightLine = Color(0xFFD8CCC2),
        lightText = Color(0xFF1B1512),
        lightMuted = Color(0xFF574D46),
        darkBg = Color(0xFF15120F),
        darkCard = Color(0xFF241D18),
        darkSurfaceVariant = Color(0xFF30251E),
        darkLine = Color(0xFF3C2F27),
        darkText = Color(0xFFF5F0EA),
        darkMuted = Color(0xFFC4B9AF)
    ),
    AppPaletteSpec(
        key = "material_you",
        displayName = "Material You (Android 12+)",
        lightAccent = Color(0xFF1558B0),
        darkAccent = Color(0xFFA8C7FA),
        heroPrimary = Color(0xFF1B5FD9),
        heroSecondary = Color(0xFF4285F4),
        heroDeep = Color(0xFF0E3377),
        lightBg = Color(0xFFEEF2F8),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFE2E9F5),
        lightLine = Color(0xFFCFD8E8),
        lightText = Color(0xFF111827),
        lightMuted = Color(0xFF475266),
        darkBg = Color(0xFF10131A),
        darkCard = Color(0xFF1A1F2B),
        darkSurfaceVariant = Color(0xFF252C3B),
        darkLine = Color(0xFF333C4F),
        darkText = Color(0xFFE6ECF8),
        darkMuted = Color(0xFFB8C4DA)
    ),
    AppPaletteSpec(
        key = "emerald",
        displayName = "Emerald Teal",
        lightAccent = Color(0xFF0C6860),
        darkAccent = Color(0xFF2DD4BF),
        heroPrimary = Color(0xFF0F766E),
        heroSecondary = Color(0xFF14B8A6),
        heroDeep = Color(0xFF064E3B),
        lightBg = Color(0xFFEBF2EF),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFDEE9E5),
        lightLine = Color(0xFFCAD8D3),
        lightText = Color(0xFF121F1C),
        lightMuted = Color(0xFF475753),
        darkBg = Color(0xFF0F1413),
        darkCard = Color(0xFF1C2624),
        darkSurfaceVariant = Color(0xFF2B3A36),
        darkLine = Color(0xFF32403C),
        darkText = Color(0xFFE7EEEC),
        darkMuted = Color(0xFFB4C4C0)
    ),
    AppPaletteSpec(
        key = "indigo",
        displayName = "Indigo Slate",
        lightAccent = Color(0xFF4338CA),
        darkAccent = Color(0xFFA5B4FC),
        heroPrimary = Color(0xFF3730A3),
        heroSecondary = Color(0xFF6366F1),
        heroDeep = Color(0xFF1E1B4B),
        lightBg = Color(0xFFECEEF6),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFE0E3F0),
        lightLine = Color(0xFFCCD0E0),
        lightText = Color(0xFF141521),
        lightMuted = Color(0xFF4C4F60),
        darkBg = Color(0xFF0F1015),
        darkCard = Color(0xFF1C1E27),
        darkSurfaceVariant = Color(0xFF2C2E3B),
        darkLine = Color(0xFF333542),
        darkText = Color(0xFFE7E8F0),
        darkMuted = Color(0xFFB8BAC8)
    ),
    AppPaletteSpec(
        key = "terra",
        displayName = "Rose Terracotta",
        lightAccent = Color(0xFFA61E4D),
        darkAccent = Color(0xFFF48FB1),
        heroPrimary = Color(0xFF881337),
        heroSecondary = Color(0xFFE11D48),
        heroDeep = Color(0xFF2D0A17),
        lightBg = Color(0xFFF5ECEF),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFECDFE4),
        lightLine = Color(0xFFDEC8D0),
        lightText = Color(0xFF231118),
        lightMuted = Color(0xFF5E4750),
        darkBg = Color(0xFF170E12),
        darkCard = Color(0xFF26181E),
        darkSurfaceVariant = Color(0xFF36222B),
        darkLine = Color(0xFF49303B),
        darkText = Color(0xFFF6ECF0),
        darkMuted = Color(0xFFC8B4BC)
    ),
    AppPaletteSpec(
        key = "oled",
        displayName = "Midnight OLED",
        lightAccent = Color(0xFF3B82F6),
        darkAccent = Color(0xFF60A5FA),
        heroPrimary = Color(0xFF1E3A8A),
        heroSecondary = Color(0xFF3B82F6),
        heroDeep = Color(0xFF020617),
        lightBg = Color(0xFF000000),
        lightCard = Color(0xFF111113),
        lightSurfaceVariant = Color(0xFF1F1F23),
        lightLine = Color(0xFF2B2D33),
        lightText = Color(0xFFE8ECF2),
        lightMuted = Color(0xFFB6BCC8),
        darkBg = Color(0xFF000000),
        darkCard = Color(0xFF111113),
        darkSurfaceVariant = Color(0xFF1F1F23),
        darkLine = Color(0xFF2B2D33),
        darkText = Color(0xFFE8ECF2),
        darkMuted = Color(0xFFB6BCC8),
        forceDark = true
    )
)

fun paletteByKey(key: String): AppPaletteSpec =
    AppPalettes.firstOrNull { it.key == key } ?: AppPalettes.first()

fun parseHexColor(hex: String, fallback: Color = Color(0xFF64748B)): Color {
    return try {
        val cleaned = hex.trim().removePrefix("#")
        val value = cleaned.toLong(16)
        when (cleaned.length) {
            6 -> Color(0xFF000000 or value)
            8 -> Color(value)
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

val IncomeGreen = Color(0xFF36C98B)
val IncomeGreenDeep = Color(0xFF157347)
val WarningAmberLight = Color(0xFF92400E)
val WarningAmberDark = Color(0xFFF3C363)
val WarningAmber = WarningAmberDark
val KeptGoldLight = Color(0xFF8A5A00)
val KeptGoldDark = Color(0xFFE9B44C)
val KeptGold = KeptGoldDark
val TransferBlueLight = Color(0xFF1D4ED8)
val TransferBlueDark = Color(0xFF60A5FA)
val TransferBlue = TransferBlueDark
val DangerRedLight = Color(0xFFC42B2B)
val DangerRedDark = Color(0xFFF07878)
val OutRedBadge = Color(0xFFC53B3B)
