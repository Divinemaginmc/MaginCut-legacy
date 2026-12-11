package com.example.engine

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings → Engines → **Experimental**: new and unfinished features land here first, off by default,
 * each tagged with the version it arrived in. `ready = false` entries are listed (so you can see what's
 * coming) but can't be switched on yet.
 */
object Experimental {
    data class Flag(val id: String, val title: String, val desc: String, val since: String, val ready: Boolean)

    val PERF_HUD = Flag("perf_hud", "Performance HUD", "Live FPS, frame time, jank and memory in the top corner, so you can check smoothness on your phone.", "v-2:0", true)
    val ENGINE_DEBUG = Flag("engine_debug", "Engine debug", "Show each engine's start time and errors on the Engines page.", "v-2:0", true)
    val SHADER_OLD_GPU = Flag("shader_old_gpu", "Shader transitions on older GPUs", "Force AGSL shader transitions below Android 13.", "v-2:x", false)
    val CUBE_CURL = Flag("cube_curl", "Cube & page-turn transitions", "Heavier 3D transitions in the Transition Studio (Settings → Transition Studio).", "v-2:0", true)
    val LIPSYNC_V2 = Flag("lipsync_v2", "New lip-sync", "Mouth shapes driven by the speech audio, for the trailer and animated avatars.", "v-2:x", false)

    val ALL = listOf(PERF_HUD, ENGINE_DEBUG, SHADER_OLD_GPU, CUBE_CURL, LIPSYNC_V2)

    private const val PREFS = "absolution_experimental"
    private val _on = MutableStateFlow<Set<String>>(emptySet())
    val on: StateFlow<Set<String>> = _on.asStateFlow()
    @Volatile private var app: Context? = null

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val p = prefs(ctx)
        _on.value = ALL.filter { it.ready && p.getBoolean(it.id, false) }.map { it.id }.toSet()
    }

    fun isOn(f: Flag): Boolean = f.id in _on.value

    fun set(f: Flag, enabled: Boolean) {
        if (!f.ready) return
        _on.value = if (enabled) _on.value + f.id else _on.value - f.id
        app?.let { prefs(it).edit().putBoolean(f.id, enabled).apply() }
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
