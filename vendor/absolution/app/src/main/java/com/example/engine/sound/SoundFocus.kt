package com.example.engine.sound

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ⚑ LANDMARK Sound engine · SoundFocus (v-2:2). One place for "playing nicely with the phone":
 *  - **Audio focus:** music asks for focus; a call / another app's music pauses ours (transient losses
 *    resume afterwards, permanent losses don't), "can duck" lowers our volume instead.
 *  - **Unplug pause:** headphones unplugged / Bluetooth dropped (ACTION_AUDIO_BECOMING_NOISY) pauses
 *    music and the Lounge radio, so nothing suddenly blasts from the speaker.
 *  - **Ducking:** while a voice speaks (MAGIN-X, mobs, Lounge voice notes) music drops to 25 %.
 *
 * Players read [volumeFactor] (0..1) and listen through [Listener].
 */
object SoundFocus {
    interface Listener {
        /** Pause because of focus loss / unplug. [transient] = we may get it back ([onResume]). */
        fun onPause(transient: Boolean)
        fun onResume()
    }

    private const val DUCK = 0.25f
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<Listener>()
    private val duckers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var focusDucked = false
    @Volatile private var app: Context? = null
    @Volatile private var hasFocus = false
    private var request: AudioFocusRequest? = null
    private var noisyRegistered = false

    private val _volumeFactor = MutableStateFlow(1f)
    val volumeFactor: StateFlow<Float> = _volumeFactor.asStateFlow()

    fun attach(context: Context) {
        val c = context.applicationContext
        app = c
        synchronized(this) {
            if (!noisyRegistered) {
                noisyRegistered = runCatching {
                    ContextCompat.registerReceiver(c, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
                    true
                }.getOrDefault(false)
            }
        }
    }

    fun addListener(l: Listener) { listeners += l }
    fun removeListener(l: Listener) { listeners -= l }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) listeners.forEach { runCatching { it.onPause(transient = false) } }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { hasFocus = false; listeners.forEach { runCatching { it.onPause(transient = false) } } }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> listeners.forEach { runCatching { it.onPause(transient = true) } }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { focusDucked = true; recompute() }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (focusDucked) { focusDucked = false; recompute() }
                listeners.forEach { runCatching { it.onResume() } }
            }
        }
    }

    /** Music / radio starting: ask for focus. @return false when the phone refuses (e.g. in a call). */
    @Suppress("DEPRECATION")
    fun requestMusic(): Boolean {
        val am = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        if (hasFocus) return true
        val res = runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                val r = request ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(focusListener)
                    .setWillPauseWhenDucked(false)
                    .build().also { request = it }
                am.requestAudioFocus(r)
            } else am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        hasFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return res != AudioManager.AUDIOFOCUS_REQUEST_FAILED
    }

    /** All our music stopped: give focus back so other apps resume. */
    @Suppress("DEPRECATION")
    fun abandonMusic() {
        val am = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (!hasFocus) return
        hasFocus = false
        runCatching { if (Build.VERSION.SDK_INT >= 26) request?.let { am.abandonAudioFocusRequest(it) } else am.abandonAudioFocus(focusListener) }
    }

    /** A voice starts speaking ([tag] = who), music ducks until every tag is released. */
    fun duck(tag: String) { duckers += tag; recompute() }
    fun unduck(tag: String) { duckers -= tag; recompute() }

    private fun recompute() { _volumeFactor.value = factor(duckers.isNotEmpty(), focusDucked) }

    internal fun factor(voiceSpeaking: Boolean, systemDuck: Boolean): Float = if (voiceSpeaking || systemDuck) DUCK else 1f
}
