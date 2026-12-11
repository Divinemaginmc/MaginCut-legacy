package com.example.engine.social

import android.content.Context
import com.example.engine.ops.RemoteConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ⚑ LANDMARK Arcade & Social engine · Lounge safety (v-2:2).
 *  - **Report** a voice note → Owner Console → Reports (Ops Reports).
 *  - **Mute** (hide their voice notes) and **Block** (hide them and ignore their now-playing changes), saved.
 *  - **Slow mode:** one post every `lounge.slow_ms` (default 4 s), doubled when it's busy (15+ listeners).
 *  - **New-account wait:** 5 minutes after installing before you can talk.
 *  - **Owner moderation** (remote switches): `lounge.timeouts` {uid: untilMs} time-outs / bans,
 *    `lounge.removed` [voice note ids] removed notes, `feature.lounge` = false closes the Lounge.
 */
object LoungeSafety {
    private const val PREFS = "lounge_safety"
    const val NEW_ACCOUNT_WAIT_MS = 5 * 60_000L

    private val _muted = MutableStateFlow<Set<String>>(emptySet())
    val muted: StateFlow<Set<String>> = _muted.asStateFlow()
    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()
    @Volatile private var lastPostAt = 0L
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _muted.value = p.getStringSet("muted", emptySet())!!.toSet()
        _blocked.value = p.getStringSet("blocked", emptySet())!!.toSet()
        loaded = true
    }

    private fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet("muted", _muted.value).putStringSet("blocked", _blocked.value).apply()
    }

    fun mute(context: Context, uid: String, on: Boolean = true) {
        if (uid.isBlank()) return
        _muted.value = if (on) _muted.value + uid else _muted.value - uid; save(context)
    }

    fun block(context: Context, uid: String, on: Boolean = true) {
        if (uid.isBlank()) return
        _blocked.value = if (on) _blocked.value + uid else _blocked.value - uid; save(context)
    }

    /** Should a voice note / message from [uid] (note [noteId]) be shown? */
    fun visible(uid: String, noteId: String? = null, now: Long = System.currentTimeMillis()): Boolean {
        if (uid.isNotBlank() && (uid in _muted.value || uid in _blocked.value)) return false
        if (uid.isNotBlank() && RemoteConfig.timedOutUntil(uid, now) > 0) return false
        if (noteId != null) {
            val removed = RemoteConfig.values.value.optJSONArray("lounge.removed")
            if (removed != null) for (i in 0 until removed.length()) if (removed.optString(i) == noteId) return false
        }
        return true
    }

    /** Now-playing changes from blocked / timed-out people are ignored. */
    fun acceptsControlFrom(uid: String): Boolean = uid.isBlank() || (uid !in _blocked.value && RemoteConfig.timedOutUntil(uid) == 0L)

    fun installedAt(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
    }.getOrDefault(0L)

    /** Pure rule (unit-tested). @return null = may talk, else the reason shown to the user. */
    internal fun reason(now: Long, installedAt: Long, timedOutUntil: Long, lastPost: Long, slowMs: Long, listeners: Int, loungeOn: Boolean): String? {
        if (!loungeOn) return "The Lounge is closed for a moment."
        if (timedOutUntil > now) {
            val mins = ((timedOutUntil - now) / 60_000L).coerceAtLeast(1)
            return if (mins > 60L * 24 * 300) "You can't talk in the Lounge." else "You're timed out for $mins more min."
        }
        if (installedAt > 0 && now - installedAt < NEW_ACCOUNT_WAIT_MS) {
            val s = ((NEW_ACCOUNT_WAIT_MS - (now - installedAt)) / 1000).coerceAtLeast(1)
            return "New here: you can talk in ${(s + 59) / 60} min."
        }
        val gap = if (listeners >= 15) slowMs * 2 else slowMs
        if (lastPost > 0 && now - lastPost < gap) return "Slow mode: wait ${((gap - (now - lastPost)) / 1000).coerceAtLeast(1)} s."
        return null
    }

    fun whyCantTalk(context: Context, myId: String, listeners: Int, now: Long = System.currentTimeMillis()): String? =
        reason(
            now, installedAt(context), RemoteConfig.timedOutUntil(myId, now), lastPostAt,
            RemoteConfig.long("lounge.slow_ms", 4_000L), listeners, RemoteConfig.bool("feature.lounge", true)
        )

    fun notePosted(now: Long = System.currentTimeMillis()) { lastPostAt = now }
}
