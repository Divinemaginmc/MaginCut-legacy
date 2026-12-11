package com.example.engine.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp

/*
 * Theme engine → **Frosted glass** material (Deluxe Edition).
 *
 * The Deluxe look is pure frosted glass: see-through milky panels over the glowing Deluxe backdrop.
 * One material, used everywhere a glass panel is drawn (GlassSurface, CyberHudFrameCard, the nav tiles):
 *   1. a light dark veil (keeps white text readable over the bright glows),
 *   2. a diagonal white frost (brighter top-left, like light hitting the pane),
 *   3. an optional faint colour tint,
 *   4. a fine frost grain (a tiny tiled noise texture, made once),
 *   5. a light-catching edge (bright top-left hairline fading to a dim bottom-right).
 * No live blur: the backdrop is already soft, so frosting it is cheap, works on every Android version
 * (minSdk 24) and never redraws per frame.
 */

/** True while the Deluxe theme is drawing. Provided by RecallTheme; glass panels switch to [frostedGlass]. */
val LocalFrostedGlass = staticCompositionLocalOf { false }

object Frost {
    /** Veil under the frost so white text stays readable over the brightest glow. */
    val Veil = Color(0xFF0A0510).copy(alpha = 0.20f)
    val FrostTop = Color.White.copy(alpha = 0.17f)
    val FrostMid = Color.White.copy(alpha = 0.09f)
    val FrostBottom = Color.White.copy(alpha = 0.06f)
    val EdgeLight = Color.White.copy(alpha = 0.50f)
    val EdgeMid = Color.White.copy(alpha = 0.16f)
    val EdgeDim = Color.White.copy(alpha = 0.08f)
    const val GRAIN_ALPHA = 0.06f

    private const val GRAIN_SIZE = 64

    /** A 64×64 tile of soft white noise; generated once, tiled by the shader. */
    val grain: ImageBitmap by lazy {
        val px = IntArray(GRAIN_SIZE * GRAIN_SIZE)
        var seed = 0x2F6E2B1
        for (i in px.indices) {
            // xorshift: deterministic, no java.util.Random allocation per pixel.
            seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
            val a = (seed ushr 24) and 0xFF
            px[i] = ((a * 0.55f).toInt() shl 24) or 0x00FFFFFF
        }
        android.graphics.Bitmap.createBitmap(px, GRAIN_SIZE, GRAIN_SIZE, android.graphics.Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }

    val grainBrush: ShaderBrush by lazy { ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated)) }

    val frostBrush: Brush = Brush.linearGradient(
        0f to FrostTop, 0.45f to FrostMid, 1f to FrostBottom,
        start = Offset.Zero, end = Offset.Infinite
    )

    val edgeBrush: Brush = Brush.linearGradient(
        0f to EdgeLight, 0.35f to EdgeMid, 1f to EdgeDim,
        start = Offset.Zero, end = Offset.Infinite
    )
}

/**
 * Pure frosted glass in [shape]. [tint] adds a faint colour wash (pass a colour that already carries
 * its own low alpha, e.g. `accent.copy(alpha = 0.06f)`). [edge] = false drops the light-catching border.
 */
fun Modifier.frostedGlass(shape: Shape, tint: Color = Color.Transparent, edge: Boolean = true): Modifier {
    val base = this
        .clip(shape)
        .background(Frost.Veil)
        .background(Frost.frostBrush)
        .let { if (tint.alpha > 0f) it.background(tint) else it }
        .background(Frost.grainBrush, alpha = Frost.GRAIN_ALPHA)
    return if (edge) base.border(1.dp, Frost.edgeBrush, shape) else base
}
