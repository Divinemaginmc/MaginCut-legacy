package com.example.engine.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ⚑ LANDMARK Settings engine · Media & Data (v-2:2). Owner decisions:
 *  - **Strip location** from shared photos: ON by default.
 *  - **Data Saver**: OFF by default (everything normal). When ON: HD off (small GIF renditions),
 *    GIF tiles stay still until tapped, nothing is pre-loaded.
 *  - Videos never auto-play anywhere (tap to play), whatever the setting.
 */
object MediaPrefs {
    private const val PREFS = "absolution_media_prefs"
    private val _dataSaver = MutableStateFlow(false)
    val dataSaverFlow: StateFlow<Boolean> = _dataSaver.asStateFlow()
    private val _stripLocation = MutableStateFlow(true)
    val stripLocationFlow: StateFlow<Boolean> = _stripLocation.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _dataSaver.value = p.getBoolean("data_saver", false)
        _stripLocation.value = p.getBoolean("strip_location", true)
        loaded = true
    }

    val dataSaver: Boolean get() = _dataSaver.value
    val stripLocation: Boolean get() = _stripLocation.value

    fun setDataSaver(context: Context, on: Boolean) {
        _dataSaver.value = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("data_saver", on).apply()
    }

    fun setStripLocation(context: Context, on: Boolean) {
        _stripLocation.value = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("strip_location", on).apply()
    }
}
