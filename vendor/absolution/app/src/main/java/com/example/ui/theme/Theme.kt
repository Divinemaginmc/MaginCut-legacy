package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.example.model.AccentPalette
import com.example.model.AppThemeMode
import com.example.model.FontScalePreset

private val CleanLightColorScheme = lightColorScheme(
    primary = CapCutPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = CapCutPrimaryBlueContainer,
    onPrimaryContainer = Color(0xFF00204A),
    secondary = YtRed,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = TerracottaOnContainer,
    tertiary = SlateTertiary,
    onTertiary = SlateOnTertiary,
    tertiaryContainer = SlateContainer,
    onTertiaryContainer = SlateOnContainer,
    background = CapCutBackground,
    onBackground = CapCutInk,
    surface = CapCutSurface,
    onSurface = CapCutInk,
    surfaceVariant = CapCutSurfaceVariant,
    onSurfaceVariant = CapCutMutedInk,
    surfaceContainerLowest = CapCutSurface,
    surfaceContainerLow = CapCutSurfaceLow,
    surfaceContainer = CapCutSurfaceVariant,
    surfaceContainerHigh = Color(0xFFDCE4EE),
    outline = CapCutOutline,
    outlineVariant = CapCutOutlineVariant,
    error = OverdueError,
    onError = Color.White,
    errorContainer = OverdueErrorContainer,
    onErrorContainer = OnOverdueErrorContainer
)

private val YouTubeDarkColorScheme = darkColorScheme(
    primary = YtBlue,
    onPrimary = CyanOnPrimary,
    primaryContainer = YtBlueContainer,
    onPrimaryContainer = CyanOnContainerDark,
    secondary = YtRed,
    onSecondary = Color.White,
    secondaryContainer = YtRedContainer,
    onSecondaryContainer = Color(0xFFFFD9DF),
    tertiary = YtEmerald,
    onTertiary = IndigoOnTertiary,
    tertiaryContainer = YtEmeraldContainer,
    onTertiaryContainer = IndigoOnContainerDark,
    background = YtVoidBackground,
    onBackground = YtTextPrimary,
    surface = YtSurface,
    onSurface = YtTextPrimary,
    surfaceVariant = YtChipSurface,
    onSurfaceVariant = YtTextSecondary,
    surfaceContainerLowest = YtSurface,
    surfaceContainerLow = YtSurfaceElevated,
    surfaceContainer = YtChipSurface,
    surfaceContainerHigh = Color(0xFF333333),
    outline = YtSurfaceBorder,
    outlineVariant = GlassBorderSoft,
    error = ErrorCrimsonDark,
    onError = ErrorOnDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

/** NEXUS pink cyber scheme (Dezmo reference): hot magenta + white on deep wine glass. */
private val IchigoNeonColorScheme = darkColorScheme(
    primary = NexusHotPink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5C0F38),
    onPrimaryContainer = Color(0xFFFFD9EC),
    secondary = NexusPinkSoft,
    onSecondary = Color(0xFF3A0020),
    secondaryContainer = NeonMagentaContainer,
    onSecondaryContainer = Color(0xFFFFD7EB),
    tertiary = NeonViolet,
    onTertiary = Color(0xFF1C0030),
    tertiaryContainer = NeonVioletContainer,
    onTertiaryContainer = Color(0xFFF1DBFF),
    background = ObsidianCanvas,
    onBackground = ObsidianPrimaryText,
    surface = ObsidianCardSurface,
    onSurface = ObsidianPrimaryText,
    surfaceVariant = Color(0xFF3A0F2A),
    onSurfaceVariant = ObsidianMutedText,
    surfaceContainerLowest = ObsidianCardSurface,
    surfaceContainerLow = IchigoSurfaceElevated,
    surfaceContainer = Color(0xFF320C24),
    surfaceContainerHigh = Color(0xFF41112F),
    outline = NeonOutline,
    outlineVariant = NeonOutlineSoft,
    error = ObsidianYouTubeRed,
    onError = Color.White,
    errorContainer = IchigoCrimsonContainer,
    onErrorContainer = Color(0xFFFFD6DC)
)

private val AmoledDarkColorScheme = YouTubeDarkColorScheme.copy(
    background = YtAmoledBackground,
    surface = Color(0xFF0A0A0A),
    surfaceContainerLowest = Color(0xFF101010),
    surfaceContainerLow = Color(0xFF181818),
    surfaceContainer = Color(0xFF222222)
)

/**
 * Nexus angular panels: the top-start and bottom-end corners are chamfered (cut) like the
 * Dezmo info cards, the other two corners stay almost square.
 */
private fun nexusCut(cut: Int, soft: Int = 2) = CutCornerShape(
    topStart = cut.dp,
    topEnd = soft.dp,
    bottomEnd = cut.dp,
    bottomStart = soft.dp
)

val RecallShapes = Shapes(
    extraSmall = nexusCut(5, 1),
    small = nexusCut(8),
    medium = nexusCut(12),
    large = nexusCut(16, 3),
    extraLarge = nexusCut(20, 4)
)

private fun TextUnit.scaled(factor: Float): TextUnit =
    if (this == TextUnit.Unspecified) this else this * factor

private fun TextStyle.scaled(factor: Float): TextStyle =
    if (factor == 1f) this else copy(
        fontSize = fontSize.scaled(factor),
        lineHeight = lineHeight.scaled(factor)
    )

private fun scaledTypography(base: Typography, factor: Float): Typography {
    if (factor == 1f) return base
    return Typography(
        displaySmall = base.displaySmall.scaled(factor),
        headlineMedium = base.headlineMedium.scaled(factor),
        headlineSmall = base.headlineSmall.scaled(factor),
        titleLarge = base.titleLarge.scaled(factor),
        titleMedium = base.titleMedium.scaled(factor),
        titleSmall = base.titleSmall.scaled(factor),
        bodyLarge = base.bodyLarge.scaled(factor),
        bodyMedium = base.bodyMedium.scaled(factor),
        bodySmall = base.bodySmall.scaled(factor),
        labelLarge = base.labelLarge.scaled(factor),
        labelMedium = base.labelMedium.scaled(factor),
        labelSmall = base.labelSmall.scaled(factor)
    )
}

@Composable
fun RecallTheme(
    themeMode: AppThemeMode = AppThemeMode.DELUXE,
    accentPalette: AccentPalette = AccentPalette.NEXUS_PINK,
    fontScalePreset: FontScalePreset = FontScalePreset.STANDARD,
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = darkTheme ?: when (themeMode) {
        AppThemeMode.CLEAN_LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DELUXE,
        AppThemeMode.ICHIGO_NEON,
        AppThemeMode.YOUTUBE_DARK,
        AppThemeMode.AMOLED_BLACK -> true
    }

    val deluxe = themeMode == AppThemeMode.DELUXE
    val deluxePalette by com.example.engine.theme.ThemeEngine.palette.collectAsState()
    val baseScheme = when {
        deluxe -> remember(deluxePalette) { com.example.engine.theme.deluxeColorScheme(deluxePalette) }
        !useDark -> CleanLightColorScheme
        themeMode == AppThemeMode.ICHIGO_NEON -> IchigoNeonColorScheme
        themeMode == AppThemeMode.AMOLED_BLACK -> AmoledDarkColorScheme
        else -> YouTubeDarkColorScheme
    }

    val colorScheme = remember(baseScheme, accentPalette, useDark, deluxe) {
        // Deluxe takes every colour from its palette; the accent picker applies to the classic themes.
        if (deluxe) baseScheme else when (accentPalette) {
            AccentPalette.NEXUS_PINK -> baseScheme.copy(
                primary = if (useDark) NexusHotPink else Color(0xFFD6177A),
                onPrimary = Color.White,
                primaryContainer = if (useDark) Color(0xFF5C0F38) else Color(0xFFFFE0F0)
            )
            AccentPalette.SKY_BLUE -> baseScheme.copy(
                primary = if (useDark) YtBlue else CapCutPrimaryBlue,
                primaryContainer = if (useDark) YtBlueContainer else CapCutPrimaryBlueContainer
            )
            AccentPalette.NEON_CYAN -> baseScheme.copy(
                primary = if (useDark) IchigoCyan else Color(0xFF008FA8),
                primaryContainer = if (useDark) IchigoCyanContainer else Color(0xFFD0F6FC)
            )
            AccentPalette.YOUTUBE_RED -> baseScheme.copy(
                primary = YtRed,
                primaryContainer = if (useDark) YtRedContainer else Color(0xFFFFE4E8)
            )
            AccentPalette.AMBER_GOLD -> baseScheme.copy(
                primary = if (useDark) IchigoGold else Color(0xFFD97706),
                primaryContainer = if (useDark) IchigoGoldContainer else Color(0xFFFEF3C7)
            )
            AccentPalette.VIOLET_PULSE -> baseScheme.copy(
                primary = if (useDark) IchigoViolet else Color(0xFF7C3AED),
                primaryContainer = if (useDark) IchigoVioletContainer else Color(0xFFEDE9FE)
            )
        }
    }

    val typography = remember(fontScalePreset, deluxe) {
        val t = scaledTypography(RecallTypography, fontScalePreset.scaleFactor)
        if (deluxe) com.example.engine.theme.deluxeTypography(t) else t
    }

    // Deluxe Edition = pure frosted glass: glass panels read this and draw Modifier.frostedGlass.
    androidx.compose.runtime.CompositionLocalProvider(com.example.engine.theme.LocalFrostedGlass provides deluxe) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = RecallShapes,
            content = content
        )
    }
}
