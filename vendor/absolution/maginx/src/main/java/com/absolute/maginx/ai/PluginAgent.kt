package com.absolute.maginx.ai

import com.absolute.maginx.data.ToolUse
import com.absolute.maginx.plugins.ExposedTool
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.PluginHost
import com.absolute.maginx.plugins.ToolImage
import com.absolute.maginx.plugins.ToolResult
import com.absolute.maginx.plugins.ToolText
import com.absolute.maginx.plugins.asObj
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The tool-calling loop: ask the model (with the installed plugins' tools), run whatever tools it calls, give it the
 * results, repeat until it answers in words. The last round goes out without tools so it always ends with an answer.
 */
class PluginAgent(private val engine: ChatEngine, private val host: PluginHost) {

    /** [images] = local files of pictures the tools returned, shown under the reply. */
    data class Outcome(val result: ChatEngine.Result?, val tools: List<ToolUse>, val thoughts: String, val images: List<String> = emptyList())

    suspend fun run(
        base: List<ChatEngine.Msg>,
        temperature: Double,
        pinned: String,
        deep: Boolean,
        exposed: List<ExposedTool>,
        onText: (text: String, thinking: String) -> Unit,
        onStatus: (String) -> Unit,
        onTools: (List<ToolUse>) -> Unit,
        /** Saves one tool image to a local file (null = it couldn't be fetched/decoded). */
        saveImage: (ToolImage) -> String? = { null },
        onImages: (List<String>) -> Unit = {},
        /** Tools run by the app itself (plugin kind "local": installer, skills). Name -> handler. */
        local: Map<String, suspend (Map<String, Any?>) -> ToolResult> = emptyMap(),
        /** Called after a local tool ran: returns the tool list again, so plugins installed mid-task can be used at once. */
        refresh: (suspend () -> List<ExposedTool>)? = null,
        /** Agent mode: many more rounds and calls, so it can work until the job is done. */
        maxRounds: Int = MAX_ROUNDS,
        maxCalls: Int = MAX_CALLS,
        /** Asks the user before a risky action (Risk.sensitive: send, post, delete, pay, push...). null = never ask. */
        confirm: (suspend (ExposedTool?, String) -> Boolean)? = null,
        /** Pace: start the next engine after this long without a first word (plain chat hedges too — tool rounds used to wait on one slow engine). */
        hedgeMs: Long = 3_000L
    ): Outcome {
        var exposed = exposed
        var specs = host.openAiTools(exposed)
        var fallback = ToolText.fallback(exposed)
        val convo = base.toMutableList()
        val uses = ArrayList<ToolUse>()
        val thoughts = StringBuilder()
        var prefer: Pair<String, String>? = null
        var calls = 0
        val pics = ArrayList<String>()
        // Calls that already failed (tool + arguments -> error): the model is never allowed to loop on them.
        val failed = HashMap<String, String>()
        for (round in 0 until maxRounds) {
            val withTools = specs.isNotEmpty() && round < maxRounds - 1 && calls < maxCalls
            // Old tool results shrink to a marker (the last two stay full): every screen the phone tools returned
            // used to stay in the conversation, so by step 8 the engine re-read ~10 KB of stale screens per round
            // and each action was slower than the one before.
            val cutOld = convo.withIndex().filter { it.value.role == "tool" }.map { it.index }.dropLast(2).toSet()
            val forEngine = if (cutOld.isEmpty()) convo else convo.mapIndexed { i, m ->
                if (i in cutOld) m.copy(content = "(earlier tool result cut to keep this fast — you already used it)") else m
            }
            val roundStart = System.currentTimeMillis()
            val r = engine.complete(
                forEngine, temperature, pinned, deep,
                tools = if (withTools) specs else emptyList(),
                toolPrompt = if (withTools) fallback else "",
                prefer = prefer,
                // Round 1 decides whether the task happens at all: a fast chat engine that "narrates" actions must
                // not steal it from the slower tool-calling engine (the phone once got a fictional answer this way).
                hedgeMs = if (round == 0 && withTools) maxOf(hedgeMs, 4_500L) else hedgeMs
            ) { text, thinking ->
                val th = listOf(thoughts.toString().trim(), thinking).filter { it.isNotBlank() }.joinToString("\n\n")
                onText(text, th)
            } ?: return Outcome(null, uses, thoughts.toString().trim(), pics.toList())
            // An engine that needed 30+ s for one round must not pin the whole task to itself: the next rounds race
            // whoever is fast instead of being glued to the slow one (the 2-minute phone task was exactly this).
            prefer = if (System.currentTimeMillis() - roundStart > 30_000L) null else r.gatewayId to r.model
            if (r.toolCalls.isEmpty() || !withTools) {
                var fin: ChatEngine.Result = r
                if (fin.text.isBlank() && uses.isNotEmpty()) {
                    // Tools ran but no words came back: ask once more, without tools, so the user always gets an answer.
                    onStatus("Writing the answer…")
                    engine.complete(convo + ChatEngine.Msg("system", FINAL_NUDGE), temperature, pinned, deep) { text, thinking ->
                        onText(text, listOf(thoughts.toString().trim(), thinking).filter { it.isNotBlank() }.joinToString("\n\n"))
                    }?.takeIf { it.text.isNotBlank() }?.let { fin = it }
                }
                val th = listOf(thoughts.toString().trim(), fin.reasoning).filter { it.isNotBlank() }.joinToString("\n\n")
                return Outcome(fin.copy(reasoning = th), uses, thoughts.toString().trim(), pics.toList())
            }
            // (prefer was already updated above — a 30+ s round un-glues the slow engine instead of pinning the task to it)
            convo += ChatEngine.Msg("assistant", r.text, toolCalls = r.toolCalls, gatewayId = r.gatewayId)
            var changed = false
            for (call in r.toolCalls) {
                calls++
                val t = exposed.firstOrNull { it.fn == call.name } ?: exposed.firstOrNull { it.tool.name == call.name }
                val label = t?.plugin?.name ?: call.name
                onStatus(statusFor(t, call.arguments))
                val running = ToolUse(label, t?.plugin?.icon ?: "🧩", t?.tool?.name ?: call.name, argSummary(call.arguments), "", true, -1L)
                onTools(uses + running)
                val started = System.currentTimeMillis()
                val mine = local[call.name] ?: t?.takeIf { it.plugin.kind == "local" }?.let { local[it.fn] }
                val sig = call.name + "|" + (PluginHost.parseArgs(call.arguments)?.let { PJson.str(it.toSortedMap()) } ?: call.arguments.trim())
                val earlier = failed[sig]
                // Sensitive actions wait for the user's OK; a "no" is final for this task.
                var declined = false
                if (earlier == null && mine == null && confirm != null && Risk.sensitive(t, call.arguments)) {
                    onStatus("Waiting for your OK: ${t?.tool?.name ?: call.name}…")
                    declined = !confirm(t, call.arguments)
                }
                var res = if (declined) {
                    ToolResult(
                        "NOT RUN: the user said no to ${t?.tool?.name ?: call.name} (${argSummary(call.arguments)}). Don't call it again " +
                            "and don't try to do the same thing another way. Tell the user it was not done and offer an alternative."
                    )
                } else if (earlier != null) {
                    ToolResult("This exact call already failed earlier in this task: ${earlier.take(300)}\nDon't repeat it. Use a different tool or different arguments, or continue with what you have.", true)
                } else if (mine != null) {
                    changed = true
                    val args = PluginHost.parseArgs(call.arguments)
                    if (args == null) ToolResult("The arguments were not valid JSON: ${call.arguments.take(200)}", true)
                    else withTimeoutOrNull(TOOL_TIMEOUT_MS) { runCatching { mine(args) }.getOrElse { e -> ToolResult("${t?.tool?.name ?: call.name} failed: ${e.message ?: e.javaClass.simpleName}", true) } }
                        ?: ToolResult("$label didn't finish within ${TOOL_TIMEOUT_MS / 1000} seconds.", true)
                } else withContext(Dispatchers.IO) {
                    withTimeoutOrNull(TOOL_TIMEOUT_MS) { host.call(call.name, call.arguments, exposed).second }
                } ?: ToolResult("$label didn't answer within ${TOOL_TIMEOUT_MS / 1000} seconds.", true)
                // Brief network hiccups (timeouts, resets, 502/503/504) are retried automatically for tools that only read.
                var retry = 0
                while (earlier == null && mine == null && res.isError && retry < RETRY_DELAYS_MS.size && safeToRetry(t, call.name) && transient(res.text)) {
                    onStatus("Retrying $label…")
                    delay(RETRY_DELAYS_MS[retry++])
                    res = withContext(Dispatchers.IO) {
                        withTimeoutOrNull(TOOL_TIMEOUT_MS / 2) { host.call(call.name, call.arguments, exposed).second }
                    } ?: ToolResult("$label didn't answer within ${TOOL_TIMEOUT_MS / 2000} seconds.", true)
                }
                if (res.isError && earlier == null) failed[sig] = res.text
                if (t?.tool?.name == "sequentialthinking") {
                    val a = PluginHost.parseArgs(call.arguments).orEmpty()
                    val n = a["thoughtNumber"]?.toString()?.substringBefore('.') ?: "?"
                    val total = a["totalThoughts"]?.toString()?.substringBefore('.') ?: "?"
                    thoughts.append("💭 ").append(n).append('/').append(total).append("  ").append(a["thought"]?.toString().orEmpty()).append("\n\n")
                    onText("", thoughts.toString().trim())
                }
                var forModel = res.text
                if (res.isError) forModel += FAIL_NUDGE
                if (res.images.isNotEmpty()) {
                    onStatus("Loading the image…")
                    val saved = withContext(Dispatchers.IO) { res.images.mapNotNull { img -> runCatching { saveImage(img) }.getOrNull() } }
                    pics += saved
                    if (saved.isNotEmpty()) onImages(pics.toList())
                    forModel += imageNote(res.images.size, saved.size)
                }
                uses += running.copy(
                    result = if (declined) "Not run: you said no." else res.text.take(600),
                    ok = !res.isError && !declined, ms = System.currentTimeMillis() - started
                )
                onTools(uses.toList())
                convo += ChatEngine.Msg("tool", forModel, toolCallId = call.id, toolName = call.name)
            }
            if (changed && refresh != null) {
                // The installer may have added plugins: their tools join the very next round ("upgrades").
                runCatching { refresh() }.getOrNull()?.let { fresh ->
                    if (fresh.map { it.fn } != exposed.map { it.fn }) {
                        exposed = fresh
                        specs = host.openAiTools(fresh)
                        fallback = ToolText.fallback(fresh)
                    }
                }
            }
            onStatus(if (maxRounds > MAX_ROUNDS) "Agent · step ${round + 2}…" else "Thinking…")
        }
        return Outcome(null, uses, thoughts.toString().trim(), pics.toList())
    }

    companion object {
        /** What the model is told about the pictures a tool returned, so it never invents (or denies) them. */
        fun imageNote(returned: Int, shown: Int): String = when {
            returned == 0 -> ""
            shown == 0 -> "\n\n[Note from MAGIN X: the tool sent an image but it could not be loaded, so the user can NOT see it. " +
                "Say so honestly and offer to try again. Don't say it's above, in a widget or downloadable.]"
            else -> "\n\n[Note from MAGIN X: ${if (shown == 1) "the image is" else "$shown images are"} now shown to the user directly under your reply" +
                (if (shown < returned) " (${returned - shown} more couldn't be loaded)" else "") +
                ". MAGIN X has no widgets: don't mention a widget, \"above\", or a download button. Just say briefly what you made; " +
                "the user can tap the picture to open, save or share it.]"
        }

        /** Added to every failed tool result so the model works around it instead of stopping or looping. */
        const val FAIL_NUDGE = "\n\n[MAGIN X: this step failed. Don't stop and don't repeat the same call. Try another tool or other " +
            "arguments, or carry on with what you already have. Only tell the user if nothing else works, and then say exactly what to do.]"
        const val FINAL_NUDGE = "Using the tool results above, answer the user now in words. If some steps failed, say briefly what failed " +
            "and still give your best, most useful answer."
        val RETRY_DELAYS_MS = longArrayOf(1_500L, 4_000L)

        private val transientRx = Regex(
            "(?i)timed? ?out|timeout|connection (?:reset|refused|closed|abort)|unexpected end of stream|unable to resolve host|" +
                "failed to connect|network is unreachable|connection abort|broken pipe|stream was reset|HTTP 50[0234]|\\b50[234]\\b|" +
                "temporarily unavailable|service unavailable|bad gateway|overloaded|SSLException|EOFException|SocketException"
        )

        /** Worth retrying: a network/server hiccup, not a real answer (not found, bad arguments, limits, our own long timeout). */
        fun transient(text: String): Boolean =
            transientRx.containsMatchIn(text) && !text.contains("didn't answer within") && !text.contains("limit", ignoreCase = true)

        private val readName = Regex("^(?:get|list|search|read|fetch|find|query|lookup|browse|describe|digest|view|show)[_-]?", RegexOption.IGNORE_CASE)

        /** Only tools that read (no side effects) are retried, so nothing is ever posted, bought or sent twice. */
        fun safeToRetry(t: ExposedTool?, fn: String): Boolean =
            t?.tool?.readOnly == true || readName.containsMatchIn(t?.tool?.name ?: fn.substringAfter("__"))

        const val MAX_ROUNDS = 8
        const val MAX_CALLS = 16
        /** Agent mode: keeps going until the job is done (or these run out; the last round always answers in words). */
        const val AGENT_ROUNDS = 30
        const val AGENT_CALLS = 80
        const val TOOL_TIMEOUT_MS = 100_000L

        fun statusFor(t: ExposedTool?, args: String): String {
            val a = PluginHost.parseArgs(args).orEmpty()
            val p = t?.plugin?.name ?: "plugin"
            return when (t?.tool?.name) {
                "install" -> "Installing ${a["source"]?.toString()?.take(40) ?: "a plugin"}…"
                "find_plugins" -> "Searching plugins…"
                "load_skill" -> "Opening skill ${a["name"]?.toString()?.take(30).orEmpty()}…"
                "list_installed" -> "Checking what's installed…"
                "uninstall" -> "Removing ${a["id"]?.toString()?.take(30).orEmpty()}…"
                "fetch" -> "Reading ${a["url"]?.toString()?.substringAfter("://")?.substringBefore('/') ?: "the page"}…"
                "sequentialthinking" -> "Thinking step by step…"
                "search_nodes", "read_graph", "open_nodes" -> "Checking memory…"
                "create_entities", "add_observations", "create_relations" -> "Saving to memory…"
                "write_file", "edit_file" -> "Writing ${a["path"] ?: "the file"}…"
                "read_text_file", "read_multiple_files", "list_directory", "search_files", "directory_tree" -> "Looking through your files…"
                null -> "Using $p…"
                else -> "Using $p · ${t.tool.name.replace('_', ' ')}…"
            }
        }

        /** "url: github.com/x" style one-liner for the "Used plugins" list. */
        fun argSummary(args: String): String {
            val a = PluginHost.parseArgs(args) ?: return args.take(80)
            if (a.isEmpty()) return ""
            val main = listOf("url", "query", "path", "name", "names", "thought", "owner", "title", "entities").firstOrNull { a.containsKey(it) }
            val v = a[main ?: a.keys.first()]
            val text = when (v) {
                is String -> v
                is List<*> -> v.joinToString { x -> x.asObj()?.get("name")?.toString() ?: x.toString() }
                null -> ""
                else -> PJson.str(v)
            }
            return (if (main == "owner") "${a["owner"]}/${a["repo"] ?: ""}" else text).replace(Regex("\\s+"), " ").take(90)
        }
    }
}
