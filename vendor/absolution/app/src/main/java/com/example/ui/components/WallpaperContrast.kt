package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.example.util.findActivity
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Dynamic text contrast against the current wallpaper.
 *
 * The wallpaper is sampled once (tiny downscale, cached per source) to get its perceived
 * luminance where text sits. From that we pick, per wallpaper:
 *  - the text polarity that needs the least extra scrim (light text on dark-scrimmed art, or
 *    dark text on light-scrimmed art), respecting the theme's preference, and
 *  - the minimum scrim strength that keeps text readable, which is combined with the user's
 *    own "dim" slider (the stronger one wins).
 * The result is exposed through [LocalWallpaperTone] and also applied to
 * `colorScheme.onBackground` + `LocalContentColor` for everything drawn on the wallpaper.
 */
@Immutable
data class WallpaperTone(
    /** Perceived luminance (0..1) of the raw wallpaper where text sits; null while unknown. */
    val wallpaperLuminance: Float? = null,
    /** True when text on the wallpaper should be light (white-ish). */
    val lightText: Boolean = true,
    /** Colour for primary text drawn straight on the wallpaper. */
    val text: Color = Color(0xFFFFF2F8),
    /** Colour for secondary text drawn straight on the wallpaper. */
    val textMuted: Color = Color(0xFFF1C9DF),
    /** Scrim colour laid over the wallpaper. */
    val scrim: Color = Color(0xFF14040D),
    /** Scrim opacity actually applied (max of the user's dim and what contrast requires). */
    val scrimAlpha: Float = 0.28f
) {
    /** Soft shadow that keeps wallpaper text legible over busy art spots. */
    val textShadow: Shadow
        get() = Shadow(
            color = if (lightText) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.6f),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f
        )
}

val LocalWallpaperTone = compositionLocalOf { WallpaperTone() }

object WallpaperContrast {
    private val DarkScrim = Color(0xFF14040D)
    private val LightScrim = Color(0xFFFFF7FB)
    private val LightInk = Color(0xFFFFF2F8)
    private val LightInkMuted = Color(0xFFF1C9DF)
    private val DarkInk = Color(0xFF1A0611)
    private val DarkInkMuted = Color(0xFF5A2A45)

    /** Max luminance behind light text (≈3.4:1 vs white, fine for the bold Nexus type + shadow). */
    private const val MAX_LUM_FOR_LIGHT_TEXT = 0.26f
    /** Min luminance behind dark text (≈6:1 vs the dark ink). */
    private const val MIN_LUM_FOR_DARK_TEXT = 0.45f

    private val cache = ConcurrentHashMap<String, Float>()

    /** Measured relative luminance of the CapCut Sky gradient where text sits. */
    const val CAPCUT_SKY_LUMINANCE = 0.74f

    fun cached(key: String): Float? = cache[key]

    /**
     * Perceived luminance of [bitmap] where text sits: the top ~75% (headers, chips, feed) blends the
     * mean with the bright 90th percentile, so a few glowing spots can't hide behind a dark average.
     */
    fun measure(key: String, bitmap: Bitmap): Float {
        cache[key]?.let { return it }
        val small = Bitmap.createScaledBitmap(bitmap, 24, 40, true)
        val rows = (small.height * 0.75f).toInt().coerceAtLeast(1)
        val values = FloatArray(small.width * rows)
        var i = 0
        for (y in 0 until rows) {
            for (x in 0 until small.width) {
                val c = small.getPixel(x, y)
                val r = srgbToLinear(((c shr 16) and 0xFF) / 255f)
                val g = srgbToLinear(((c shr 8) and 0xFF) / 255f)
                val b = srgbToLinear((c and 0xFF) / 255f)
                values[i++] = 0.2126f * r + 0.7152f * g + 0.0722f * b
            }
        }
        if (small !== bitmap) small.recycle()
        val mean = values.average().toFloat()
        values.sort()
        val p90 = values[((values.size - 1) * 0.9f).toInt()]
        val lum = (0.6f * mean + 0.4f * p90).coerceIn(0f, 1f)
        cache[key] = lum
        return lum
    }

    private fun srgbToLinear(v: Float): Float =
        if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

    /**
     * Chooses polarity + scrim for a wallpaper of luminance [lum] (null = unknown yet).
     * [preferLightText] follows the theme (dark themes prefer light text).
     */
    fun resolve(lum: Float?, preferLightText: Boolean, userDim: Float): WallpaperTone {
        if (lum == null) {
            return if (preferLightText) {
                WallpaperTone(null, true, LightInk, LightInkMuted, DarkScrim, userDim)
            } else {
                WallpaperTone(null, false, DarkInk, DarkInkMuted, LightScrim, userDim)
            }
        }
        // Scrim needed for each polarity.
        val needDark = if (lum > MAX_LUM_FOR_LIGHT_TEXT) {
            (lum - MAX_LUM_FOR_LIGHT_TEXT) / (lum - DarkScrim.lum()).coerceAtLeast(0.01f)
        } else 0f
        val needLight = if (lum < MIN_LUM_FOR_DARK_TEXT) {
            (MIN_LUM_FOR_DARK_TEXT - lum) / (LightScrim.lum() - lum).coerceAtLeast(0.01f)
        } else 0f
        // Stick with the theme's polarity unless the other one needs clearly less scrim.
        val lightText = if (preferLightText) {
            !(needDark > 0.5f && needLight + 0.2f < needDark)
        } else {
            needLight > 0.5f && needDark + 0.2f < needLight
        }
        return if (lightText) {
            WallpaperTone(lum, true, LightInk, LightInkMuted, DarkScrim, maxOf(userDim, needDark).coerceIn(0f, 0.88f))
        } else {
            WallpaperTone(lum, false, DarkInk, DarkInkMuted, LightScrim, maxOf(userDim, needLight).coerceIn(0f, 0.9f))
        }
    }

    private fun Color.lum(): Float = luminanceOf(this)

    private fun luminanceOf(c: Color): Float {
        val r = srgbToLinear(c.red)
        val g = srgbToLinear(c.green)
        val b = srgbToLinear(c.blue)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }
}

/** Measures a custom gallery photo (decoded small via Coil) and caches the result per URI. */
@Composable
fun rememberPhotoLuminance(uri: String?): Float? {
    val context = LocalContext.current
    val state = produceState(initialValue = uri?.let { WallpaperContrast.cached("uri:$it") }, key1 = uri) {
        if (uri.isNullOrBlank() || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val request = coil.request.ImageRequest.Builder(context)
                    .data(uri)
                    .size(96)
                    .allowHardware(false)
                    .build()
                val result = coil.Coil.imageLoader(context).execute(request)
                val drawable = (result as? coil.request.SuccessResult)?.drawable ?: return@runCatching null
                val bmp = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    ?: android.graphics.Bitmap.createBitmap(
                        drawable.intrinsicWidth.coerceAtLeast(1),
                        drawable.intrinsicHeight.coerceAtLeast(1),
                        android.graphics.Bitmap.Config.ARGB_8888
                    ).also { b ->
                        val canvas = android.graphics.Canvas(b)
                        drawable.setBounds(0, 0, canvas.width, canvas.height)
                        drawable.draw(canvas)
                    }
                WallpaperContrast.measure("uri:$uri", bmp)
            }.getOrNull()
        }
    }
    return state.value
}

/** Measures a prepared bundled wallpaper bitmap (cached per resource key). */
@Composable
fun rememberBitmapLuminance(key: String, bitmap: androidx.compose.ui.graphics.ImageBitmap?): Float? {
    val state = produceState(initialValue = WallpaperContrast.cached(key), key1 = key, key2 = bitmap) {
        if (value != null || bitmap == null) return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching {
                WallpaperContrast.measure(key, bitmap.asAndroidBitmapCompat())
            }.getOrNull()
        }
    }
    return state.value
}

private fun androidx.compose.ui.graphics.ImageBitmap.asAndroidBitmapCompat(): Bitmap = asAndroidBitmap()


/**
 * Sets the status/navigation bar icon colour for the main window (dark icons on bright wallpapers)
 * and restores the previous appearance when it leaves composition.
 */
@Composable
fun SystemBarIconsEffect(darkIcons: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    if (view.isInEditMode) return
    val activity = remember(view) { view.context.findActivity() }
    androidx.compose.runtime.DisposableEffect(activity, darkIcons) {
        val window = activity?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val prevStatus = controller?.isAppearanceLightStatusBars
        val prevNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = darkIcons
        controller?.isAppearanceLightNavigationBars = darkIcons
        onDispose {
            if (controller != null && prevStatus != null && prevNav != null) {
                controller.isAppearanceLightStatusBars = prevStatus
                controller.isAppearanceLightNavigationBars = prevNav
            }
        }
    }
}
