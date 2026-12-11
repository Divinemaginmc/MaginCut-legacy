package com.absolute.magincut.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CutColors {
    // Studio Home (CapCut airy light theme)
    val HomeBg = Color(0xFFF7F9FC)
    val HomeSkyTop = Color(0xFFCDE7FF)
    val HomeSkyMid = Color(0xFFEAF4FF)
    val HomeCard = Color(0xFFFFFFFF)
    val HomeCardBorder = Color(0xFFE2E8F0)
    val HomeInk = Color(0xFF0F172A)
    val HomeMuted = Color(0xFF64748B)

    // Pro Dark Editor Canvas
    val EditorBg = Color(0xFF0B0D11)
    val EditorPanel = Color(0xFF14171F)
    val EditorPanelElevated = Color(0xFF1C202B)
    val EditorBorder = Color(0xFF282D3A)
    val EditorInk = Color(0xFFF4F4F5)
    val EditorMuted = Color(0xFF9CA3AF)

    // Brand Accents
    val Cyan = Color(0xFF00CAE0)
    val CyanDark = Color(0xFF009FB3)
    val CyanSoft = Color(0x2200CAE0)
    val Amber = Color(0xFFF59E0B)
    val Crimson = Color(0xFFEF4444)
    val Emerald = Color(0xFF10B981)
    val Violet = Color(0xFF8B5CF6)
}

private val StudioLightScheme = lightColorScheme(
    primary = CutColors.CyanDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F7FB),
    onPrimaryContainer = Color(0xFF042F36),
    secondary = Color(0xFF0F172A),
    onSecondary = Color.White,
    background = CutColors.HomeBg,
    onBackground = CutColors.HomeInk,
    surface = CutColors.HomeCard,
    onSurface = CutColors.HomeInk,
    surfaceVariant = Color(0xFFEFF4FA),
    onSurfaceVariant = CutColors.HomeMuted,
    outline = CutColors.HomeCardBorder
)

private val StudioDarkScheme = darkColorScheme(
    primary = CutColors.Cyan,
    onPrimary = Color(0xFF041418),
    primaryContainer = Color(0xFF0B353D),
    onPrimaryContainer = Color(0xFFB3F4FC),
    secondary = Color(0xFFF4F4F5),
    onSecondary = Color(0xFF0B0D11),
    background = CutColors.EditorBg,
    onBackground = CutColors.EditorInk,
    surface = CutColors.EditorPanel,
    onSurface = CutColors.EditorInk,
    surfaceVariant = CutColors.EditorPanelElevated,
    onSurfaceVariant = CutColors.EditorMuted,
    outline = CutColors.EditorBorder
)

@Composable
fun MaginCutTheme(darkEditor: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkEditor) StudioDarkScheme else StudioLightScheme,
        content = content
    )
}
