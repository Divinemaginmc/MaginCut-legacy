package com.example.engine.ops

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.AbsoluteMagin

/**
 * ⚑ LANDMARK Ops engine · "What's new" (shown once per version after an update, never on a fresh install).
 * Edit [NOTES] for each release.
 */
object WhatsNew {
    private const val PREFS = "absolution_whats_new"

    val NOTES: Map<String, List<String>> = mapOf(
        "v-2:7" to listOf(
            "🧹 Minecraft mode is gone: no more mobs, siege, AR battle, cutscenes or cheat codes. Chats are lighter, faster and calmer.",
            "☀️ Morning briefing at 7:30: today's reminders and your vault summary in one notification (switch in Settings → Alarms).",
            "🧩 New home-screen widget \"Absolution · Today\": your next reminders at a glance.",
            "✨ Chat effects, sounds and the MAGIN-X voice stay, now under one ✨ Chat effects card in Settings.",
        ),
        "v-2:6" to listOf(
            "🤍 Messages got the 2027 look: clean white wallpaper, soft glass bubbles with no outlines, one time per group of messages.",
            "⭕ Story rings: chats with something new get an animated ring; online friends get a green dot.",
            "🧭 Slim chat header: voices and wallpaper moved into the ⋯ menu; the referee strip folds away and hides while you scroll.",
            "🎤 New composer: ＋ for memes and games, one rounded box, and a mic that turns into Send when you type.",
        ),
        "v-2:5" to listOf(
            "💬 MAGIN-X has chats now: every conversation is saved; open the ≡ drawer for New chat, search, pin, rename, share and delete (with Undo).",
            "✨ A calmer Google-style look: \"What's on your mind?\", suggestion chips, full-width answers with proper headings, lists, code and tables.",
            "🎤 The composer has ＋ attach, mic (speech to text) and Lens: snap a photo and MAGIN-X reads it.",
            "👍 Under every answer: Copy, Share, Save, Regenerate and 👍 / 👎.",
        ),
        "v-2:4" to listOf(
            "🪪 Pick your own @handle: names are now unique, checked live as you type (\"taken, try @raven_512\").",
            "🎭 Fresh names across the app.",
            "🎞 MAGIN-X reacts to big GIFs properly now, and stops blaming \"Reddit\" when one is slow.",
        ),
        "v-2:3" to listOf(
            "🧊 Deluxe is now pure frosted glass: see-through milky panels over a soft glowing backdrop.",
            "☁️ Wallpaper presets work: CapCut Sky gives the white Absolution look, Deluxe Glow brings the pink glass back.",
            "🎮 Arcade games now run on Absolution's own GamePix account.",
        ),
        "v-2:2" to listOf(
            "🎞 GIFs & memes rebuilt: KLIPY + GIPHY, no more blank bubbles or a fake \"end\" after 5.",
            "🔒 Private DMs: messages are now end-to-end encrypted between updated phones.",
            "⏰ Reminders ring on time even when the app is closed (and after a restart).",
            "🔊 Music pauses when headphones come out and gets quieter while voices speak.",
            "📷 Your photo's location is removed before sharing. Videos only play when you tap.",
            "📶 Data Saver, Smoothness (60/90/120 Hz), Report a problem, Updates, Delete account: Settings → Help, privacy & data.",
            "🛡 Hangout Lounge: long-press a voice note to report, mute or block.",
            "🔑 Your saved API keys are now locked with the phone's secure hardware.",
            "🎬 The film downloads once on Wi-Fi, so the app itself is much smaller.",
        )
    )

    /** Pure (unit-tested): show the notes if the app was updated to a version we haven't shown. */
    internal fun shouldShow(lastSeen: String?, current: String, hasNotes: Boolean): Boolean =
        hasNotes && lastSeen != null && lastSeen != current

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun pending(c: Context): List<String>? {
        val tag = AbsoluteMagin.version.tag
        val p = prefs(c)
        val last = p.getString("seen", null)
        if (last == null) {
            // First run of this feature: an update (installed long before this version) shows the notes once.
            val info = runCatching { c.packageManager.getPackageInfo(c.packageName, 0) }.getOrNull()
            val updated = info != null && info.lastUpdateTime - info.firstInstallTime > 60_000L
            if (!updated) { p.edit().putString("seen", tag).apply(); return null } // fresh install
            return NOTES[tag]
        }
        val notes = NOTES[tag]
        return if (shouldShow(last, tag, notes != null)) notes else null
    }

    fun markSeen(c: Context) = prefs(c).edit().putString("seen", AbsoluteMagin.version.tag).apply()
}

@Composable
fun WhatsNewDialog() {
    val context = LocalContext.current
    var notes by remember { mutableStateOf(runCatching { WhatsNew.pending(context) }.getOrNull()) }
    val n = notes ?: return
    AlertDialog(
        onDismissRequest = { WhatsNew.markSeen(context); notes = null },
        title = { Text("What's new in ${AbsoluteMagin.version.full()}", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                n.forEach { Text(it, fontSize = 14.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = { WhatsNew.markSeen(context); notes = null }, modifier = Modifier.testTag("whats_new_ok")) { Text("Nice") }
        }
    )
}
