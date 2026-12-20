package com.discocock.launcher.ui.theme

import androidx.compose.ui.graphics.Color

// Disco Launcher palette (desktop defaults #7C8CF8 / #A5B4FC) on a deep midnight base.
val DiscoPrimary = Color(0xFF7C8CF8)
val DiscoAccent = Color(0xFFA5B4FC)
val DiscoViolet = Color(0xFFC4B5FD)

val DiscoInk = Color(0xFF0A0C12)
val DiscoInkSoft = Color(0xFF10131C)
val DiscoInkDeep = Color(0xFF0C0F1A)

val DiscoSurface = Color(0xFF141824)
val DiscoSurfaceVariant = Color(0xFF1E2433)
val DiscoOutline = Color(0xFF2A3142)
val DiscoOnSurface = Color(0xFFEEF1FA)
val DiscoOnSurfaceMuted = Color(0xFF9AA3B8)
val DiscoDanger = Color(0xFFF87171)
val DiscoSuccess = Color(0xFF34D399)

// The 8 accent choices of the desktop launcher's Prism-minimal theme.
val AccentChoices: List<Pair<String, Color>> = listOf(
    "indigo" to Color(0xFFA5B4FC),
    "violet" to Color(0xFFA78BFA),
    "blue" to Color(0xFF60A5FA),
    "cyan" to Color(0xFF38BDF8),
    "emerald" to Color(0xFF34D399),
    "amber" to Color(0xFFFBBF24),
    "orange" to Color(0xFFFB923C),
    "rose" to Color(0xFFF87171),
)

fun accentColorOf(key: String): Color =
    AccentChoices.firstOrNull { it.first == key }?.second ?: DiscoAccent
