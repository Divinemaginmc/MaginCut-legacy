package com.example.engine.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.example.engine.Engine
import com.example.engine.EngineStat
import com.example.engine.MaginVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A Deluxe palette: the full set of colours one tap applies to the app. The three palettes come
 * straight from the reference boards: the magenta game hero, the dark neon art app, the electric-blue stories.
 */
data class AbsPalette(
    val id: String,
    val name: String,
    /** Deepest background. */
    val bg: Color,
    /** Raised panels (cut-corner cards). */
    val panel: Color,
    /** The signature colour: buttons, active tab, hero tint. */
    val primary: Color,
    /** Second accent: countdown chips, highlights, label boxes. */
    val accent: Color,
    /** Third accent: graphs, links, small details. */
    val accent2: Color,
    val ink: Color = Color.White,
    val inkDim: Color = Color.White.copy(alpha = 0.66f),
    /** Lines, brackets, hazard stripes. */
    val line: Color = Color.White.copy(alpha = 0.22f),
)

object AbsPalettes {
    /** Magenta game hero: one hot colour over a deep wine field. The Deluxe default. */
    val HOT_MAGENTA = AbsPalette(
        id = "hot_magenta", name = "Hot Magenta",
        bg = Color(0xFF2A0616), panel = Color(0xFF5C0A2E), primary = Color(0xFFFF1F8F),
        accent = Color(0xFFFF7AC0), accent2 = Color(0xFFB0125B),
    )
    /** Dark neon art app: graphite, neon green, violet. */
    val NEON_NIGHT = AbsPalette(
        id = "neon_night", name = "Neon Night",
        bg = Color(0xFF0F1115), panel = Color(0xFF1B1E25), primary = Color(0xFF39FF88),
        accent = Color(0xFFA15CFF), accent2 = Color(0xFF2BE4FF),
    )
    /** Anime stories: an electric-blue field, mint label boxes, pink stickers. */
    val ELECTRIC_BLUE = AbsPalette(
        id = "electric_blue", name = "Electric Blue",
        bg = Color(0xFF1D1ED6), panel = Color(0xFF14158F), primary = Color(0xFF58FFD0),
        accent = Color(0xFFFF6AD5), accent2 = Color(0xFF8C8DFF),
        line = Color.White.copy(alpha = 0.28f),
    )
    val ALL = listOf(HOT_MAGENTA, NEON_NIGHT, ELECTRIC_BLUE)
    fun byId(id: String?): AbsPalette = ALL.firstOrNull { it.id == id } ?: HOT_MAGENTA
}

/**
 * **Theme engine**: owns colours, type, shapes, glass materials and every screen transition
 * (Transition Studio: engine/transition).
 * The Deluxe Edition theme (AppThemeMode.DELUXE) re-colours the whole app from [palette]: colour scheme,
 * backdrop and hero type. See DeluxeTheme.kt.
 */
object ThemeEngine : Engine {
    override val id = "theme"
    override val name = "Theme"
    override val role = "Colours, composition, glass and UI transitions"
    override val version = MaginVersion(1, 2)
    override val dependsOn = listOf("storage")
    override val critical = true

    private const val PREFS = "absolution_theme"
    private val _palette = MutableStateFlow(AbsPalettes.HOT_MAGENTA)
    /** The palette the app draws with: the user's pick plus the Director's published colour overrides. */
    val palette: StateFlow<AbsPalette> = _palette.asStateFlow()
    /** The user's own pick (before Director overrides). */
    private val _base = MutableStateFlow(AbsPalettes.HOT_MAGENTA)
    val basePalette: StateFlow<AbsPalette> = _base.asStateFlow()
    @Volatile private var tweak: com.example.engine.studio.ThemeTweak = com.example.engine.studio.ThemeTweak()
    @Volatile private var app: Context? = null

    @Volatile private var loaded = false

    override suspend fun start(ctx: Context) = ensure(ctx)

    /** Read the saved palette (one prefs read). MainActivity calls this before the first frame. */
    @Synchronized
    fun ensure(ctx: Context) {
        if (loaded) return
        app = ctx.applicationContext
        _base.value = AbsPalettes.byId(prefs(ctx).getString("palette", null))
        recompute()
        com.example.engine.transition.TransitionEngine.ensure(ctx)
        loaded = true
    }

    /** Director ▸ Theme: app-wide colour overrides (from the studio pack; published to everyone). */
    fun setTweak(t: com.example.engine.studio.ThemeTweak) {
        if (t == tweak) return
        tweak = t
        recompute()
    }

    private fun recompute() {
        val b = _base.value
        val t = tweak
        if (t.isDefault) { _palette.value = b; return }
        fun c(argb: Int?) = argb?.let { androidx.compose.ui.graphics.Color(it) }
        val bg = c(t.bg)
        _palette.value = b.copy(
            primary = c(t.primary) ?: b.primary,
            accent = c(t.accent) ?: b.accent,
            accent2 = c(t.accent2) ?: b.accent2,
            bg = bg ?: b.bg,
            // Panels follow a custom background: a slightly lifted version of it.
            panel = bg?.let { androidx.compose.ui.graphics.lerp(it, androidx.compose.ui.graphics.Color.White, 0.06f) } ?: b.panel,
        )
    }

    fun setPalette(p: AbsPalette) {
        _base.value = p
        recompute()
        app?.let { prefs(it).edit().putString("palette", p.id).apply() }
    }

    override fun stats() = listOf(
        EngineStat("Palette", _palette.value.name),
        EngineStat("Transitions", com.example.engine.transition.TransitionEngine.presetName.value ?: "Custom"),
    )

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
