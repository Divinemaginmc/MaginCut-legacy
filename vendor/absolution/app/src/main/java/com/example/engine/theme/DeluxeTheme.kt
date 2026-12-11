package com.example.engine.theme

import androidx.compose.foundation.Canvas
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.example.engine.text.AbsFonts

/*
 * Deluxe Edition: the Absolution theme built from the reference boards.
 * - deluxeColorScheme(): a full Material 3 dark scheme derived from an AbsPalette.
 * - deluxeTypography(): display styles switch to the Archivo Black hero face.
 * - DeluxeBackdrop(): the drawn wallpaper for frosted glass (palette field, soft colour orbs, light sheen).
 *   One static Canvas: it only redraws when the size or palette changes, never per frame.
 * - Frosted glass panels: FrostedGlass.kt (Modifier.frostedGlass, LocalFrostedGlass).
 */

/** Readable ink on [c]: black on bright accents (neon green, mint), white on deep ones (magenta). */
private fun onColor(c: Color): Color = if (c.luminance() > 0.45f) Color(0xFF0B0B10) else Color.White

/** A full dark Material scheme from the palette. Surfaces step from the background toward the panel colour. */
fun deluxeColorScheme(p: AbsPalette): ColorScheme {
    // Frosted glass: every surface is the palette's glass base frosted toward white (milky, not solid wine).
    // Kept opaque on purpose: many screens re-alpha these colours (`.copy(alpha = 0.84f)`), and dialogs,
    // sheets and menus must stay readable over content. The see-through panes use Modifier.frostedGlass.
    val glassBase = lerp(p.bg, p.panel, 0.45f)
    fun mix(t: Float) = lerp(glassBase, Color.White, t)
    return darkColorScheme(
        primary = p.primary,
        onPrimary = onColor(p.primary),
        primaryContainer = lerp(p.panel, p.primary, 0.35f),
        onPrimaryContainer = Color.White,
        inversePrimary = p.accent2,
        secondary = p.accent,
        onSecondary = onColor(p.accent),
        secondaryContainer = lerp(p.panel, p.accent, 0.30f),
        onSecondaryContainer = Color.White,
        tertiary = p.accent2,
        onTertiary = onColor(p.accent2),
        tertiaryContainer = lerp(p.panel, p.accent2, 0.35f),
        onTertiaryContainer = Color.White,
        background = p.bg,
        onBackground = p.ink,
        surface = mix(0.08f),
        onSurface = p.ink,
        surfaceVariant = mix(0.16f),
        onSurfaceVariant = p.inkDim,
        surfaceTint = p.primary,
        inverseSurface = Color(0xFFF4F0F6),
        inverseOnSurface = p.bg,
        error = Color(0xFFFF4D5E),
        onError = Color.White,
        errorContainer = Color(0xFF5C1020),
        onErrorContainer = Color(0xFFFFDADF),
        outline = lerp(glassBase, Color.White, 0.42f),
        outlineVariant = lerp(glassBase, Color.White, 0.20f),
        scrim = Color.Black,
        surfaceBright = mix(0.24f),
        surfaceDim = p.bg,
        surfaceContainerLowest = mix(0.06f),
        surfaceContainerLow = mix(0.10f),
        surfaceContainer = mix(0.12f),
        surfaceContainerHigh = mix(0.15f),
        surfaceContainerHighest = mix(0.19f),
    )
}

/** Same sizes as [base]; the display styles take the hero face. */
fun deluxeTypography(base: Typography): Typography = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = AbsFonts.Hero),
    displayMedium = base.displayMedium.copy(fontFamily = AbsFonts.Hero),
    displaySmall = base.displaySmall.copy(fontFamily = AbsFonts.Hero),
)

/**
 * The Deluxe wallpaper, made for frosted glass: a deep palette field with large soft colour orbs and a faint
 * diagonal light sheen, so the glass panels on top read as frosted panes. No grid, brackets or marks
 * (pure glass). Static: drawn once per size / palette, never per frame.
 */
@Composable
fun DeluxeBackdrop(p: AbsPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val m = maxOf(w, h)
        // 1. Field: deep background into the panel colour.
        drawRect(Brush.verticalGradient(0f to p.bg, 0.6f to lerp(p.bg, p.panel, 0.6f), 1f to lerp(p.panel, p.accent2, 0.30f)))
        // 2. Soft colour orbs for the glass to frost over. Bright colours (neon green, mint) are toned down
        //    so white text on the glass above them stays readable.
        fun orb(c: Color, a: Float) = c.copy(alpha = a * (1f - 0.5f * c.luminance()))
        glow(orb(p.primary, 0.60f), Offset(w * 0.88f, h * 0.10f), m * 0.48f)
        glow(orb(p.accent, 0.42f), Offset(w * 0.08f, h * 0.38f), m * 0.42f)
        glow(orb(p.accent2, 0.60f), Offset(w * 0.80f, h * 0.72f), m * 0.46f)
        glow(orb(p.primary, 0.30f), Offset(w * 0.18f, h * 0.95f), m * 0.36f)
        // 3. A faint diagonal light sheen across the whole screen.
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent, 0.42f to Color.White.copy(alpha = 0.05f),
                0.5f to Color.White.copy(alpha = 0.08f), 0.58f to Color.White.copy(alpha = 0.05f), 1f to Color.Transparent,
                start = Offset(0f, 0f), end = Offset(w, h)
            )
        )
    }
}

private fun DrawScope.glow(c: Color, center: Offset, radius: Float) {
    drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = center, radius = radius), radius = radius, center = center)
}
