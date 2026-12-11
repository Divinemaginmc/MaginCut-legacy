package com.example.ai.magin

import android.content.Context
import android.util.Log
import com.example.chat.ChatEngine
import com.example.chat.ChatMessage
import com.example.data.MemeFeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * `@ai <prompt>` inside any DM or room: the asking phone generates the answer and publishes it
 * as MAGIN-X, so everyone in the conversation sees the same glowing AI bubble.
 */
object MaginChatAgent {
    private const val TAG = "MaginChatAgent"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val AI_PREFIX = Regex("^\\s*@(ai|magin|maginx|magin-x)\\b[:,]?\\s*", RegexOption.IGNORE_CASE)

    private val _thinking = MutableStateFlow<Set<String>>(emptySet())
    /** Conversation ids where MAGIN-X is currently cooking a reply. */
    val thinking: StateFlow<Set<String>> = _thinking.asStateFlow()

    private val _streaming = MutableStateFlow<Map<String, String>>(emptyMap())
    /** conversationId → the reply as it streams in (shown live, token by token, in the thread). */
    val streaming: StateFlow<Map<String, String>> = _streaming.asStateFlow()

    private fun streamTo(conversationId: String): (String) -> Unit = { partial ->
        val visible = partial.substringBefore("[ACTION").trimEnd()
        if (visible.isNotBlank()) _streaming.value = _streaming.value + (conversationId to visible)
    }

    private fun endStream(conversationId: String) {
        _streaming.value = _streaming.value - conversationId
    }

    fun isAiCommand(text: String): Boolean = AI_PREFIX.containsMatchIn(text)

    fun stripCommand(text: String): String = text.replaceFirst(AI_PREFIX, "").trim()

    /**
     * @param askerMessageId id of the user's `@ai …` message (the MAGIN-X bubble quotes it).
     * @param replyTarget message the user was replying to ("reply to this"), if any.
     * @param recent the thread's latest messages for context.
     */
    fun answer(
        context: Context,
        conversationId: String,
        isRoom: Boolean,
        rawText: String,
        askerMessageId: String,
        askerName: String,
        replyTarget: ChatMessage?,
        recent: List<ChatMessage>
    ) {
        val engine = ChatEngine.get(context)
        val prompt = stripCommand(rawText)
        _thinking.value = _thinking.value + conversationId
        scope.launch {
            try {
                val contextLines = recent.filter { it.text.isNotBlank() }.takeLast(8).joinToString("\n") { m ->
                    "${if (m.senderId == ChatEngine.MAGIN_ID) "MAGIN-X" else m.senderName}: ${describe(m.text)}"
                }
                // Eyes: the replied-to message, or the latest visual message when summoned bare.
                val visualSource = when {
                    replyTarget != null && MaginVision.isVisual(replyTarget.text) -> replyTarget.text
                    prompt.isBlank() || LOOK_WORDS.containsMatchIn(prompt) ->
                        recent.takeLast(4).lastOrNull { MaginVision.isVisual(it.text) }?.text
                    else -> null
                }
                val visual = visualSource?.let { MaginVision.load(context, it) }
                val task = when {
                    prompt.isNotBlank() && replyTarget != null ->
                        "$askerName asks you about ${replyTarget.senderName}'s message \"${replyTarget.text.take(400)}\": $prompt"
                    prompt.isNotBlank() -> "$askerName asks: $prompt"
                    replyTarget != null -> "$askerName wants you to reply to ${replyTarget.senderName}'s message: \"${replyTarget.text.take(400)}\""
                    else -> "$askerName summoned you. Reply to the last few messages of the chat with your signature roast + something useful."
                }
                val chatNote = "[CHAT CONTEXT — you are inside a ${if (isRoom) "public room" else "DM"} between humans. Keep it under 70 words, punchy, mirror their slang.]\n$contextLines"
                val userTurn = if (visual != null) "${visual.promptHint()}\n$task" else task
                if (prompt.isNotBlank()) MaginEmotion.appraise(prompt, aboutMagin = true)
                val messages = MaginX.buildChat(emptyList(), userTurn, extraContext = listOfNotNull(chatNote).joinToString("\n"), images = listOfNotNull(visual?.base64Jpeg), group = true)
                MaginMemoryCore.learnFrom(prompt)
                var reply = MaginX.askMaginAI(messages, temperature = 0.92, maxTokens = 300, onPartial = streamTo(conversationId))
                if (reply != null && MaginX.isRepeat(reply.text)) {
                    reply = MaginX.askMaginAI(
                        messages + MaginMsg("assistant", reply.text) + MaginMsg("user", "You literally just said that. Say something completely new — new angle, new joke."),
                        temperature = 1.05, maxTokens = 300
                    ) ?: reply
                }
                val raw = reply?.text ?: localFallback(prompt, replyTarget)
                val parsed = MaginActions.parse(raw)
                val text = parsed.text.ifBlank { "Done. Obviously. 😎" }
                engine.sendAsMagin(
                    conversationId = conversationId,
                    rawText = text,
                    replyToId = askerMessageId,
                    replyToName = askerName,
                    replyToText = rawText.take(300)
                )
                parsed.actions.forEach { action ->
                    when (action) {
                        is MaginAction.Image -> {
                            val url = findImage(action.query)
                            if (url != null) engine.sendAsMagin(conversationId, url)
                        }
                        else -> Unit // theme / sound / clear are personal settings — not applied from shared chats
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "@ai failed: ${e.message}")
                engine.sendAsMagin(conversationId, "My circuits are too elite for this network right now. Try again in a sec ⚡")
            } finally {
                _thinking.value = _thinking.value - conversationId
                endStream(conversationId)
            }
        }
    }

    /** The pinned, local-only MAGIN-X DM: full persona chat with memory and live action tags. */
    fun replyInMaginDm(context: Context, userText: String, history: List<ChatMessage>) {
        val app = context.applicationContext
        val engine = ChatEngine.get(app)
        val conv = ChatEngine.MAGIN_CONVERSATION_ID
        _thinking.value = _thinking.value + conv
        scope.launch {
            try {
                // A risky action was waiting for a "yes"?
                when (val c = MaginConfirm.consume("dm", userText)) {
                    is MaginConfirm.Outcome.Confirmed -> {
                        engine.sendAsMagin(conv, "Confirmed. Executing — ${c.actions.joinToString(" + ") { it.describe() }}. ✅")
                        c.actions.forEach { runCatching { runDmAction(app, engine, conv, it) }.onFailure { e -> if (e is CancellationException) throw e } }
                        return@launch
                    }
                    MaginConfirm.Outcome.Cancelled -> engine.sendAsMagin(conv, "Cancelled. Nothing touched. 🛡️")
                    MaginConfirm.Outcome.None -> Unit
                }
                val raw0 = history.filter { it.text.isNotBlank() }.takeLast(13)
                // `history` may already contain the message being answered.
                val prior = if (raw0.lastOrNull()?.let { it.senderId != ChatEngine.MAGIN_ID && it.text == userText } == true) raw0.dropLast(1) else raw0
                val turns = prior.takeLast(12).map { (it.senderId != ChatEngine.MAGIN_ID) to describe(it.text) }
                // Eyes: the message itself, or — when they ask about "this/that pic" — the last visual.
                val visualSource = when {
                    MaginVision.isVisual(userText) -> userText
                    LOOK_WORDS.containsMatchIn(userText) -> prior.takeLast(4).lastOrNull { MaginVision.isVisual(it.text) && it.senderId != ChatEngine.MAGIN_ID }?.text
                    else -> null
                }
                val visual = visualSource?.let { MaginVision.load(app, it) }
                val userTurn = when {
                    visual != null && MaginVision.isVisual(userText) -> "${visual.promptHint()}\nThe user just sent you this. React to it in character — what is it, what's the joke/vibe, your verdict."
                    visual != null -> "${visual.promptHint()}\n$userText"
                    MaginVision.isVisual(userText) -> {
                        // Never let the model invent a cause ("Reddit's CDN ghosted me"): give it what we know instead.
                        val title = MemeCaptions.of(userText)?.title?.takeIf { it.isNotBlank() }
                        val what = if (userText.substringBefore('?').lowercase().endsWith(".gif")) "GIF" else "meme"
                        "(The user just sent you a $what${title?.let { " titled \"$it\"" } ?: ""}. React to it confidently in character" +
                            " from ${if (title != null) "the title and " else ""}the chat vibe. Never say you couldn't see or load it," +
                            " and never mention Reddit, a CDN, bandwidth, links or vision.)"
                    }
                    else -> userText
                }
                if (!MaginVision.isVisual(userText)) {
                    MaginMemoryCore.learnFrom(userText)
                    MaginEmotion.appraise(userText, aboutMagin = true)
                }
                val chat = MaginX.buildChat(turns, userTurn, extraContext = listOfNotNull(roastArena(userText)).joinToString("\n"), images = listOfNotNull(visual?.base64Jpeg))
                var reply = MaginX.askMaginAI(chat, temperature = 0.92, onPartial = streamTo(conv), deliberate = true)
                if (reply != null && MaginX.isRepeat(reply.text)) {
                    reply = MaginX.askMaginAI(
                        chat + MaginMsg("assistant", reply.text) + MaginMsg("user", "You just repeated yourself. Answer again with a totally fresh angle and new wording."),
                        temperature = 1.05
                    ) ?: reply
                }
                val raw = reply?.text ?: run {
                    MaginX.recordLocalFallback()
                    roastClapback(userText) ?: localFallback(userText, null)
                }
                val parsed = MaginActions.parse(raw)
                engine.sendAsMagin(conv, parsed.text.ifBlank { "Done. Flawlessly. 😎" })
                val (safe, risky) = MaginConfirm.split("dm", MaginIntentGate.filter(parsed.actions, userText))
                for (action in safe) {
                    runCatching { runDmAction(app, engine, conv, action) }.onFailure { if (it is CancellationException) throw it }
                }
                if (risky.isNotEmpty()) engine.sendAsMagin(conv, MaginConfirm.prompt(risky))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "MAGIN DM failed: ${e.message}")
                engine.sendAsMagin(conv, "Glitch in the matrix. Even perfection needs a reboot sometimes. Ask again ⚡")
            } finally {
                _thinking.value = _thinking.value - conv
                endStream(conv)
            }
        }
    }

    /** Runs one MAGIN-X action from the private DM (the user's own app — admin mode). */
    private suspend fun runDmAction(app: Context, engine: ChatEngine, conv: String, action: MaginAction) {
        when (action) {
            is MaginAction.Theme -> {
                val repo = com.example.data.SettingsRepository(app)
                when (action.kind) {
                    MaginAction.ThemeKind.DARK -> repo.setThemeMode(com.example.model.AppThemeMode.AMOLED_BLACK)
                    MaginAction.ThemeKind.DELUXE -> repo.setThemeMode(com.example.model.AppThemeMode.DELUXE)
                    MaginAction.ThemeKind.SCULK -> {
                        repo.setThemeMode(com.example.model.AppThemeMode.AMOLED_BLACK)
                        repo.setAccentPalette(com.example.model.AccentPalette.NEON_CYAN)
                    }
                    MaginAction.ThemeKind.CYBER -> {
                        repo.setThemeMode(com.example.model.AppThemeMode.ICHIGO_NEON)
                        repo.setAccentPalette(com.example.model.AccentPalette.NEXUS_PINK)
                    }
                }
            }
            is MaginAction.Sound -> {
                com.example.ui.chat.ChatFxPrefs.setSound(app, action.on)
                MaginX.emitUi(action)
            }
            MaginAction.ClearChat -> {
                kotlinx.coroutines.delay(1_200L)
                engine.clearMaginDm()
            }
            is MaginAction.Image -> {
                val url = findImage(action.query)
                engine.sendAsMagin(conv, url ?: "Couldn't find a SFW pic worthy of me for \"${action.query}\". The internet failed, not me. 💀")
            }
            is MaginAction.Remember -> MaginMemoryCore.add(action.fact)
            is MaginAction.Forget -> {
                val needle = action.fact.lowercase()
                MaginMemoryCore.facts.value.filter { it.text.lowercase().contains(needle) }.forEach { MaginMemoryCore.delete(it.id) }
            }
            is MaginAction.Haptics -> com.example.ui.chat.ChatFxPrefs.setHaptics(app, action.on)
            // Navigation, music, reminders and sign-out need the app UI / view-model.
            is MaginAction.OpenTab, is MaginAction.Music, is MaginAction.Reminder, MaginAction.SignOut -> MaginX.emitUi(action)
        }
    }

    private val LOOK_WORDS = Regex("\\b(this|that|the) (pic|picture|image|meme|gif|video|clip|photo|screenshot)\\b|\\b(look|see|watch|rate|explain) (at )?(this|that|it)\\b|what('?s| is) (this|that|happening)", RegexOption.IGNORE_CASE)

    /** Text stand-in for a message in the transcript (visuals become a short tag). */
    private fun describe(text: String): String = when {
        com.example.ui.chat.isImageMessage(text) -> if (text.substringBefore('?').lowercase().endsWith(".gif")) "[sent a GIF]" else "[sent an image/meme]"
        MaginVision.isVideoUrl(text) -> "[sent a video]"
        else -> text.take(300)
    }

    /**
     * ⚔️ Roast arena for the AI channel: when the user roasts MAGIN-X, MAGIN-X stops being a plain assistant and
     * fights back — sharper, specific, playful, short.
     */
    private fun roastArena(userText: String): String? {
        val read = com.example.ui.chat.RoastMeter.read(userText)
        if (read.score < 0.25f) return null
        val level = (read.score * 10).toInt().coerceIn(1, 10)
        return buildString {
            append("[ROAST ARENA] ")
            append("The user is roasting ${if (read.atAi) "YOU" else "someone"} (savage level $level/10, ${read.tier.label}). ")
            append("Clap back like a battle rapper: one to three sentences, a specific, creative roast of THEIR message (its logic, its wording, its effort), ")
            append("escalate one notch above their level, never about race, religion, body, disability, family tragedy or other protected traits. ")
            append("No lectures, no 'chill', no 'calm down', no emojis-only replies. End with a short dare to hit harder. ")
        }
    }

    /** Offline / every-cloud-down clapbacks so a roast never gets a limp answer. */
    private fun roastClapback(userText: String): String? {
        val s = com.example.ui.chat.RoastMeter.score(userText)
        if (s < 0.25f) return null
        val lines = listOf(
            "That roast buffered harder than your Wi-Fi. Come back when it finishes loading.",
            "I've seen better burns from a microwave on defrost. Try again, louder.",
            "You typed all that and still missed. Aim assist is free, you know.",
            "Bold words from someone losing to autocorrect daily. Next.",
            "My error logs have more personality than that line. Hit me with a real one.",
            "That was a participation-trophy roast. Savage meter barely twitched. Again."
        )
        return lines[(userText.hashCode() and 0x7fffffff) % lines.size]
    }

    private fun localFallback(prompt: String, replyTarget: ChatMessage?): String {
        MaginX.recordLocalFallback()
        return when {
            replyTarget != null -> "\"${replyTarget.text.take(60)}\"? Bold take. I'd rate it a solid 4/10 — fix your vibe and try again 😎"
            prompt.isBlank() -> "MAGIN-X online. Offline mode, but still smarter than everyone here 💀"
            else -> "Network's ghosting me, but here's the truth: you already know the answer to \"${prompt.take(60)}\" — you just wanted my attention 😎"
        }
    }

    /** Picture search (KLIPY → GIPHY → Openverse → Imgflip, safe filters) for MAGIN-X's `[ACTION:IMAGE:…]`. */
    suspend fun findImage(query: String): String? = runCatching {
        MemeFeed.imageSearch(query).firstOrNull()?.url
    }.getOrNull()
}
