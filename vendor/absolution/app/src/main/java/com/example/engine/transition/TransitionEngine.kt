package com.example.engine.transition

import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Theme engine → **Transition Studio** state: the spec for every [Moment], the preset it came from, and
 * the user's saved presets. One SharedPreferences file, read once (ThemeEngine.ensure calls [ensure]).
 */
object TransitionEngine {
    private const val PREFS = "absolution_transitions"
    private const val K_PRESET = "preset"
    private const val K_CUSTOM = "custom_presets"

    private val _specs = MutableStateFlow(Presets.DELUXE.specs)
    val specs: StateFlow<Map<Moment, TransitionSpec>> = _specs.asStateFlow()

    /** Name of the preset the current specs match, or null once the user has edited something. */
    private val _presetName = MutableStateFlow<String?>(Presets.DELUXE.name)
    val presetName: StateFlow<String?> = _presetName.asStateFlow()

    private val _custom = MutableStateFlow<List<TransitionPreset>>(emptyList())
    val custom: StateFlow<List<TransitionPreset>> = _custom.asStateFlow()

    /** Android "Remove animations" / animator duration scale, refreshed whenever the studio or a host reads it. */
    private val _systemScale = MutableStateFlow(1f)
    val systemScale: StateFlow<Float> = _systemScale.asStateFlow()

    @Volatile private var app: Context? = null
    @Volatile private var loaded = false

    @Synchronized
    fun ensure(ctx: Context) {
        if (loaded) return
        app = ctx.applicationContext
        val p = prefs(ctx)
        _specs.value = Moment.entries.associateWith { m -> TransitionCodec.decode(p.getString("spec_${m.name}", null), Presets.DELUXE.spec(m)) }
        _presetName.value = if (p.contains(K_PRESET)) p.getString(K_PRESET, null)?.ifBlank { null } else Presets.DELUXE.name
        _custom.value = TransitionCodec.decodePresets(p.getString(K_CUSTOM, null))
        refreshSystemScale(ctx)
        loaded = true
    }

    fun refreshSystemScale(ctx: Context) {
        _systemScale.value = runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }

    fun spec(m: Moment): TransitionSpec = _specs.value[m] ?: Presets.DELUXE.spec(m)

    /** Edit one moment (live while dragging). Pass [persist] = false during a drag and true on release. */
    fun update(m: Moment, persist: Boolean = true, change: (TransitionSpec) -> TransitionSpec) {
        val next = change(spec(m)).clamped()
        _specs.value = _specs.value + (m to next)
        _presetName.value = matchingPreset(_specs.value)
        if (persist) save()
    }

    fun applyPreset(p: TransitionPreset) {
        _specs.value = Moment.entries.associateWith { p.spec(it) }
        _presetName.value = p.name
        save()
    }

    /** Save the current specs as a named preset (replaces one with the same name). Returns false when full. */
    fun saveAs(name: String): Boolean {
        val clean = TransitionCodec.clean(name).ifBlank { return false }
        if (Presets.BUILT_IN.any { it.name.equals(clean, true) }) return false
        val others = _custom.value.filterNot { it.name.equals(clean, true) }
        if (others.size >= Presets.MAX_CUSTOM) return false
        _custom.value = others + TransitionPreset(clean, _specs.value)
        _presetName.value = clean
        save()
        return true
    }

    fun deleteCustom(name: String) {
        _custom.value = _custom.value.filterNot { it.name == name }
        if (_presetName.value == name) _presetName.value = null
        save()
    }

    fun reset() = applyPreset(Presets.DELUXE)

    private fun matchingPreset(specs: Map<Moment, TransitionSpec>): String? =
        (Presets.BUILT_IN + _custom.value).firstOrNull { p -> Moment.entries.all { p.spec(it) == specs[it] } }?.name

    private fun save() {
        val c = app ?: return
        val e = prefs(c).edit()
        Moment.entries.forEach { m -> e.putString("spec_${m.name}", TransitionCodec.encode(spec(m))) }
        e.putString(K_PRESET, _presetName.value.orEmpty())
        e.putString(K_CUSTOM, TransitionCodec.encodePresets(_custom.value))
        e.apply()
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
