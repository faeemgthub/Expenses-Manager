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
        displayName = "Copper & Charcoal",
        lightAccent = Color(0xFFA64B21),
        darkAccent = Color(0xFFE5986B),
        heroPrimary = Color(0xFF9C4E27),
        heroSecondary = Color(0xFFD97D4A),
        heroDeep = Color(0xFF2D1911),
        lightBg = Color(0xFFFAF7F4),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFF1EAE4),
        lightLine = Color(0xFFE4D9D0),
        lightText = Color(0xFF1C1917),
        lightMuted = Color(0xFF6B625C),
        darkBg = Color(0xFF101113),
        darkCard = Color(0xFF1A1C20),
        darkSurfaceVariant = Color(0xFF25282E),
        darkLine = Color(0xFF333740),
        darkText = Color(0xFFF5F2EE),
        darkMuted = Color(0xFFA6A19B)
    ),
    AppPaletteSpec(
        key = "material_you",
        displayName = "Material You (Dynamic)",
        lightAccent = Color(0xFF1A73E8),
        darkAccent = Color(0xFFA8C7FA),
        heroPrimary = Color(0xFF1B5FD9),
        heroSecondary = Color(0xFF4285F4),
        heroDeep = Color(0xFF0E3377),
        lightBg = Color(0xFFF6F8FC),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFE9EFFA),
        lightLine = Color(0xFFDCE3F1),
        lightText = Color(0xFF111827),
        lightMuted = Color(0xFF5A657A),
        darkBg = Color(0xFF10131A),
        darkCard = Color(0xFF1A1F2B),
        darkSurfaceVariant = Color(0xFF252C3B),
        darkLine = Color(0xFF333C4F),
        darkText = Color(0xFFE6ECF8),
        darkMuted = Color(0xFF9EAAC0)
    ),
    AppPaletteSpec(
        key = "emerald",
        displayName = "Emerald Teal",
        lightAccent = Color(0xFF0F766E),
        darkAccent = Color(0xFF2DD4BF),
        heroPrimary = Color(0xFF0F766E),
        heroSecondary = Color(0xFF14B8A6),
        heroDeep = Color(0xFF064E3B),
        lightBg = Color(0xFFF0F5F3),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFE3ECE9),
        lightLine = Color(0xFFDCE5E2),
        lightText = Color(0xFF121F1C),
        lightMuted = Color(0xFF5D6B67),
        darkBg = Color(0xFF0F1413),
        darkCard = Color(0xFF1C2624),
        darkSurfaceVariant = Color(0xFF2B3A36),
        darkLine = Color(0xFF32403C),
        darkText = Color(0xFFE7EEEC),
        darkMuted = Color(0xFF9AA8A4)
    ),
    AppPaletteSpec(
        key = "indigo",
        displayName = "Indigo Slate",
        lightAccent = Color(0xFF4F46E5),
        darkAccent = Color(0xFFA5B4FC),
        heroPrimary = Color(0xFF3730A3),
        heroSecondary = Color(0xFF6366F1),
        heroDeep = Color(0xFF1E1B4B),
        lightBg = Color(0xFFF0F1F6),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFE4E6F0),
        lightLine = Color(0xFFDFE1EA),
        lightText = Color(0xFF141521),
        lightMuted = Color(0xFF5E606E),
        darkBg = Color(0xFF0F1015),
        darkCard = Color(0xFF1C1E27),
        darkSurfaceVariant = Color(0xFF2C2E3B),
        darkLine = Color(0xFF333542),
        darkText = Color(0xFFE7E8F0),
        darkMuted = Color(0xFF9C9EAB)
    ),
    AppPaletteSpec(
        key = "terra",
        displayName = "Warm Terracotta",
        lightAccent = Color(0xFFC2410C),
        darkAccent = Color(0xFFFDBA74),
        heroPrimary = Color(0xFF9A3412),
        heroSecondary = Color(0xFFEA580C),
        heroDeep = Color(0xFF7C2D12),
        lightBg = Color(0xFFF6F2F0),
        lightCard = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFEEE6E2),
        lightLine = Color(0xFFE8DFDB),
        lightText = Color(0xFF211612),
        lightMuted = Color(0xFF6E625D),
        darkBg = Color(0xFF15110F),
        darkCard = Color(0xFF261F1C),
        darkSurfaceVariant = Color(0xFF3A302C),
        darkLine = Color(0xFF413733),
        darkText = Color(0xFFF0EAE7),
        darkMuted = Color(0xFFABA09B)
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
        lightMuted = Color(0xFF9CA3AF),
        darkBg = Color(0xFF000000),
        darkCard = Color(0xFF111113),
        darkSurfaceVariant = Color(0xFF1F1F23),
        darkLine = Color(0xFF2B2D33),
        darkText = Color(0xFFE8ECF2),
        darkMuted = Color(0xFF9CA3AF),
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

val IncomeGreen = Color(0xFF22C55E)
val IncomeGreenDeep = Color(0xFF15803D)
val WarningAmber = Color(0xFFF59E0B)
val KeptGold = Color(0xFFB59F3B)
val TransferBlue = Color(0xFF3B82F6)
val DangerRedLight = Color(0xFFDC2626)
val DangerRedDark = Color(0xFFF87171)
val OutRedBadge = Color(0xFFB91C1C)
