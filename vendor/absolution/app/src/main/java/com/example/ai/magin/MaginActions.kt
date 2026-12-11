package com.example.ai.magin

import java.util.Locale

/** App actions MAGIN-X can trigger with `[ACTION:…]` tags at the end of a reply. */
sealed class MaginAction {
    enum class ThemeKind { SCULK, CYBER, DARK, DELUXE }

    data class Theme(val kind: ThemeKind) : MaginAction()
    data class Sound(val on: Boolean) : MaginAction()
    data object ClearChat : MaginAction()
    data class Image(val query: String) : MaginAction()

    // ---- admin actions (MAGIN-X runs the app — carefully) ----
    enum class Tab { PLUS, MEMORY, WATCH, MESSAGES }
    enum class MusicCmd { TOGGLE, NEXT, PREV }
    data class OpenTab(val tab: Tab) : MaginAction()
    data class Music(val cmd: MusicCmd) : MaginAction()
    data class Remember(val fact: String) : MaginAction()
    data class Forget(val fact: String) : MaginAction()
    data class Reminder(val text: String) : MaginAction()
    data class Haptics(val on: Boolean) : MaginAction()
    data object SignOut : MaginAction()

    /** Destructive / account-level actions never run without the user's explicit "yes". */
    val risky: Boolean get() = this is ClearChat || this is Forget || this is SignOut

    /** Human description used in the confirmation prompt. */
    fun describe(): String = when (this) {
        is Theme -> "switch the theme to ${kind.name.lowercase()}"
        is Sound -> if (on) "turn chat sounds on" else "mute chat sounds"
        ClearChat -> "wipe this whole chat"
        is Image -> "find a picture of $query"
        is OpenTab -> "open the ${tab.name.lowercase()} tab"
        is Music -> when (cmd) { MusicCmd.TOGGLE -> "play/pause the music"; MusicCmd.NEXT -> "skip to the next track"; MusicCmd.PREV -> "go back a track" }
        is Remember -> "remember \"$fact\""
        is Forget -> "forget everything matching \"$fact\""
        is Reminder -> "save the reminder \"$text\""
        is Haptics -> if (on) "turn mob vibration to minimal" else "turn mob vibration off"
        SignOut -> "sign you out of Absolution"
    }
}

object MaginActions {
    private val TAG_RE = Regex("""\[\s*ACTION\s*:\s*([A-Za-z_]+)\s*(?::\s*([^\]\n]{0,160}))?\]""", RegexOption.IGNORE_CASE)

    data class Parsed(val text: String, val actions: List<MaginAction>)

    /** Removes every action tag from [raw] and returns the clean text plus the actions, in order. */
    fun parse(raw: String): Parsed {
        val actions = mutableListOf<MaginAction>()
        TAG_RE.findAll(raw).forEach { m ->
            val name = m.groupValues[1].uppercase(Locale.ROOT)
            val arg = m.groupValues.getOrNull(2)?.trim().orEmpty()
            val action = when (name) {
                "THEME_SCULK" -> MaginAction.Theme(MaginAction.ThemeKind.SCULK)
                "THEME_CYBER" -> MaginAction.Theme(MaginAction.ThemeKind.CYBER)
                "THEME_DARK" -> MaginAction.Theme(MaginAction.ThemeKind.DARK)
                "THEME_DELUXE" -> MaginAction.Theme(MaginAction.ThemeKind.DELUXE)
                "SOUND_ON" -> MaginAction.Sound(true)
                "SOUND_OFF" -> MaginAction.Sound(false)
                "CLEAR_CHAT" -> MaginAction.ClearChat
                "IMAGE" -> arg.trim('<', '>', '"', '\'', ' ').takeIf { it.isNotBlank() && !it.equals("keywords", true) }?.let { MaginAction.Image(it) }
                "OPEN_TAB", "TAB", "OPEN" -> when (arg.trim('<', '>', ' ').lowercase(Locale.ROOT)) {
                    "plus", "add", "capture", "home" -> MaginAction.OpenTab(MaginAction.Tab.PLUS)
                    "memory", "memories", "vault" -> MaginAction.OpenTab(MaginAction.Tab.MEMORY)
                    "watch", "youtube", "videos", "video" -> MaginAction.OpenTab(MaginAction.Tab.WATCH)
                    "messages", "chat", "chats", "dms" -> MaginAction.OpenTab(MaginAction.Tab.MESSAGES)
                    else -> null
                }
                "MUSIC_TOGGLE", "MUSIC_PLAY", "MUSIC_PAUSE", "MUSIC" -> MaginAction.Music(MaginAction.MusicCmd.TOGGLE)
                "MUSIC_NEXT" -> MaginAction.Music(MaginAction.MusicCmd.NEXT)
                "MUSIC_PREV" -> MaginAction.Music(MaginAction.MusicCmd.PREV)
                "REMEMBER" -> arg.trim('<', '>', '"', ' ').takeIf { it.length >= 3 }?.let { MaginAction.Remember(it) }
                "FORGET" -> arg.trim('<', '>', '"', ' ').takeIf { it.length >= 3 }?.let { MaginAction.Forget(it) }
                "REMIND", "REMINDER" -> arg.trim('<', '>', '"', ' ').takeIf { it.length >= 3 }?.let { MaginAction.Reminder(it) }
                "HAPTICS_ON", "VIBRATION_ON" -> MaginAction.Haptics(true)
                "HAPTICS_OFF", "VIBRATION_OFF" -> MaginAction.Haptics(false)
                "SIGN_OUT", "LOGOUT", "LOG_OUT" -> MaginAction.SignOut
                else -> null
            }
            if (action != null && actions.none { it == action }) actions += action
        }
        val clean = raw.replace(TAG_RE, "")
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return Parsed(clean, actions)
    }

    /** Strips partial tags while a reply is still streaming in (so `[ACTION:SPA` never flashes). */
    fun stripForStreaming(partial: String): String {
        val cleaned = partial.replace(TAG_RE, "")
        val open = cleaned.lastIndexOf('[')
        return if (open >= 0 && cleaned.indexOf(']', open) < 0 && cleaned.length - open < 90) cleaned.substring(0, open).trimEnd() else cleaned
    }
}

/**
 * Intent gate: MAGIN-X may only fire an app action the user actually asked for in their message.
 * Models love to tack `[ACTION:OPEN_TAB:plus]` onto random replies, which used to yank the user
 * out of Messages mid-chat (telemetry: ai_reply → tab change 96 ms later, no tap). Chat-only
 * actions (remember, image, reminder) always pass — they never move the user anywhere.
 */
object MaginIntentGate {
    private val NAV = Regex("\\b(open|go( back)?( to)?|take me|switch( to)?|show( me)?|bring( me)?|navigate|jump( to)?|head( to)?|launch)\\b", RegexOption.IGNORE_CASE)
    private val TAB_WORDS = mapOf(
        MaginAction.Tab.PLUS to Regex("\\b(plus|add|home|new memory|\\+)\\b|\\+", RegexOption.IGNORE_CASE),
        MaginAction.Tab.MEMORY to Regex("\\b(memor(y|ies)|saved|gallery|library)\\b", RegexOption.IGNORE_CASE),
        MaginAction.Tab.WATCH to Regex("\\b(watch|youtube|yt|videos?)\\b", RegexOption.IGNORE_CASE),
        MaginAction.Tab.MESSAGES to Regex("\\b(messages?|chats?|inbox|dms?)\\b", RegexOption.IGNORE_CASE)
    )
    private val THEME = Regex("\\b(theme|dark mode|sculk|cyber|colou?rs?|look)\\b", RegexOption.IGNORE_CASE)
    private val SOUND = Regex("\\b(sound|sounds|mute|unmute|audio|volume|quiet|sfx)\\b", RegexOption.IGNORE_CASE)
    private val MUSIC = Regex("\\b(music|song|track|play|pause|skip|next|previous|prev)\\b", RegexOption.IGNORE_CASE)
    private val HAPTIC = Regex("\\b(vibrat\\w*|haptics?|buzz)\\b", RegexOption.IGNORE_CASE)
    private val CLEAR = Regex("\\b(clear|wipe|delete|erase|reset|clean)\\b", RegexOption.IGNORE_CASE)
    private val FORGET = Regex("\\b(forget|delete|erase|remove|wipe)\\b", RegexOption.IGNORE_CASE)
    private val SIGNOUT = Regex("\\b(sign|log)\\s?(me\\s)?out\\b|\\blogout\\b|\\bsignout\\b", RegexOption.IGNORE_CASE)

    fun allowed(action: MaginAction, userText: String): Boolean {
        val t = userText.take(500)
        return when (action) {
            is MaginAction.OpenTab -> NAV.containsMatchIn(t) && TAB_WORDS[action.tab]?.containsMatchIn(t) == true
            is MaginAction.Theme -> THEME.containsMatchIn(t)
            is MaginAction.Sound -> SOUND.containsMatchIn(t)
            is MaginAction.Music -> MUSIC.containsMatchIn(t)
            is MaginAction.Haptics -> HAPTIC.containsMatchIn(t)
            MaginAction.ClearChat -> CLEAR.containsMatchIn(t)
            is MaginAction.Forget -> FORGET.containsMatchIn(t)
            MaginAction.SignOut -> SIGNOUT.containsMatchIn(t)
            is MaginAction.Remember, is MaginAction.Image, is MaginAction.Reminder -> true
        }
    }

    fun filter(actions: List<MaginAction>, userText: String): List<MaginAction> =
        actions.filter { allowed(it, userText) }
}
