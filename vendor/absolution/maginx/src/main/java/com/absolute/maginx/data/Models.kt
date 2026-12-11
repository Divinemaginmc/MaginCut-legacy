package com.absolute.maginx.data

/** A web source used to ground an answer (shown as chips under the reply). */
data class Source(val title: String, val url: String, val snippet: String)

/** One plugin tool call made while answering (shown as "Used Fetch · fetch" under the reply). */
data class ToolUse(
    val plugin: String,
    val icon: String,
    val tool: String,
    /** Short, human summary of the arguments (a URL, a query...). */
    val args: String,
    /** First few hundred characters of what the tool returned. */
    val result: String,
    val ok: Boolean,
    val ms: Long
)

data class ChatMsg(
    val id: String,
    /** "user" or "assistant". */
    val role: String,
    val text: String,
    val time: Long,
    /** Local file paths: photos the user attached, or images MAGIN X generated. */
    val images: List<String> = emptyList(),
    val fileName: String? = null,
    val fileText: String? = null,
    /** Hidden "thinking" of reasoning models, shown folded. */
    val reasoning: String = "",
    /** Which gateway/model answered, e.g. "Gemini · gemini-3.8-flash". */
    val via: String = "",
    val ms: Long = 0L,
    val sources: List<Source> = emptyList(),
    /** 1 = thumbs up, -1 = thumbs down. */
    val rating: Int = 0,
    val error: Boolean = false,
    val memoryNote: String? = null,
    /** The user's message looked like a crisis: show the help card under this reply. */
    val crisis: Boolean = false,
    /** Plugin tools the AI called for this reply, in order. */
    val tools: List<ToolUse> = emptyList(),
    /** Still being written. If the app was killed mid-reply this stays true and the reply is resumed on the next launch. */
    val pending: Boolean = false,
    /** Time from sending to the first word ("Thought for 2s"). */
    val thinkMs: Long = 0L,
    /** Research mode: the plan card, its steps and the videos / threads / pages found (JSON of Research.State), empty = none. */
    val research: String = "",
    /** Vibe Studio: "restore:<message id>" = this reply restored that version of the app (see ai/Studio). */
    val studio: String = ""
)

data class ChatThread(
    val id: String,
    val title: String,
    val created: Long,
    val updated: Long,
    val persona: String,
    val projectId: String? = null,
    val pinned: Boolean = false,
    val messages: List<ChatMsg> = emptyList(),
    /** Dynamic personality: the vibe the user asked for in this chat ("a pirate"), empty = normal. */
    val vibe: String = "",
    /** Hidden from the chat list until the user opens Archived. */
    val archived: Boolean = false,
    /** Needs the phone's screen lock (PIN, pattern or fingerprint) to open. */
    val locked: Boolean = false
)

data class Project(
    val id: String,
    val name: String,
    val emoji: String,
    val instructions: String,
    val created: Long
)

data class Memory(val id: String, val text: String, val time: Long)

data class LibItem(
    val path: String,
    val name: String,
    /** "image" or "file". */
    val kind: String,
    val time: Long,
    val size: Long
)
