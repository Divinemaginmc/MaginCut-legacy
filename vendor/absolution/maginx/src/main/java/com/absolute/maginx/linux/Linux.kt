package com.absolute.maginx.linux

import com.absolute.maginx.plugins.Net
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.asObj
import com.absolute.maginx.plugins.bool
import com.absolute.maginx.plugins.int
import com.absolute.maginx.plugins.list
import com.absolute.maginx.plugins.str

/**
 * Where the AI's Linux lives right now: Termux on this phone, the user's own GitHub Codespace, or the owner's cloud
 * sandbox. All three run the same bridge (assets/linux/mx-bridge.js), so everything above this line is the same.
 */
data class LinuxLink(val tier: String, val base: String, val secret: String, val label: String = "") {
    val headers: Map<String, String> get() = mapOf("Authorization" to "Bearer $secret")
}

/** Talks to the bridge. Pure JVM (no Android): the phone-specific parts plug in through [wake]. */
object Linux {
    const val TERMUX = "termux"
    const val CODESPACE = "codespace"
    const val CLOUD = "cloud"
    const val TERMUX_PORT = 8765
    const val BRIDGE_VERSION = "1.1.0"
    const val MCP_SCHEME = "mxlinux://"

    @Volatile var link: LinuxLink? = null
        private set

    /** The tier the user picked in Settings → Linux (also when it's not connected right now). */
    @Volatile var tier: String = ""

    /**
     * Brings the Linux back when it's down (starts the Termux bridge, resumes the codespace, opens a cloud session).
     * Returns null when [link] works again, else a message for the AI to pass on. Set by LinuxController.
     */
    @Volatile var wake: (() -> String?)? = null

    /** Called whenever [link] changes, so cached MCP connections to the old address are dropped. */
    @Volatile var onLinkChanged: (() -> Unit)? = null

    fun connect(l: LinuxLink?) {
        val old = link
        link = l
        if (old != l) runCatching { onLinkChanged?.invoke() }
    }

    class BridgeError(message: String, val code: Int = 0) : Exception(message)

    fun notSetUp(): String =
        "The user hasn't set up a Linux for MAGIN X yet. Tell them, in one short sentence, to open Settings → Linux and pick " +
            "\"This phone (Termux)\" or \"My GitHub Codespace\" (both free). Don't pretend you ran anything."

    /** One quick /health check: the bridge's answer, or null when it can't be reached. */
    fun health(l: LinuxLink, timeoutMs: Int = 5_000): Map<String, Any?>? = runCatching {
        val r = Net.request(l.base.trimEnd('/') + "/health", "GET", l.headers, null, timeoutMs = timeoutMs, maxBytes = 200_000)
        if (r.ok) PJson.obj(r.body)?.takeIf { it.bool("ok") == true } else null
    }.getOrNull()

    /** Like [health] but also says why it failed (wrong key, not running…). */
    fun check(l: LinuxLink, timeoutMs: Int = 5_000): Pair<Map<String, Any?>?, String> = try {
        val r = Net.request(l.base.trimEnd('/') + "/health", "GET", l.headers, null, timeoutMs = timeoutMs, maxBytes = 200_000)
        when {
            r.ok -> (PJson.obj(r.body) to "")
            r.code == 401 -> null to "The bridge is running but uses a different key. Tap \"Set up again\"."
            r.code == 404 || r.code == 502 || r.code == 503 || r.code == 530 -> null to "The bridge isn't answering (HTTP ${r.code})."
            else -> null to "The bridge answered HTTP ${r.code}."
        }
    } catch (e: Exception) {
        null to "Can't reach the bridge (${e.message ?: e.javaClass.simpleName})."
    }

    /**
     * A working link, waking the Linux once if needed. Throws [BridgeError] with a message for the AI.
     * A fresh successful call skips the health check entirely (the console and the AI's tool loop feel instant —
     * the old code re-pinged the bridge for ~4 s before every single command).
     */
    @Volatile var freshMs = 120_000L
    @Volatile private var okAt = 0L

    fun ensure(): LinuxLink {
        val l = link
        if (l != null && freshMs > 0 && System.currentTimeMillis() - okAt < freshMs) return l
        l?.let { x -> if (health(x, 4_000) != null) { okAt = System.currentTimeMillis(); return x } }
        if (tier.isBlank() && link == null) throw BridgeError(notSetUp())
        val w = wake ?: throw BridgeError(notSetUp())
        val problem = w()
        link?.let { x -> if (problem == null && health(x, 6_000) != null) { okAt = System.currentTimeMillis(); return x } }
        throw BridgeError(problem ?: "The Linux didn't answer. Ask the user to open Settings → Linux and tap Check.")
    }

    /** POST (or GET when [body] is null) to the bridge. */
    fun call(path: String, body: Map<String, Any?>?, timeoutMs: Int = 30_000, l: LinuxLink = ensure()): Map<String, Any?> {
        val r = try {
            Net.request(
                l.base.trimEnd('/') + path, if (body == null) "GET" else "POST",
                l.headers + ("Content-Type" to "application/json"), body?.let { PJson.str(it) }, timeoutMs = timeoutMs, maxBytes = 2_000_000
            )
        } catch (e: java.net.SocketTimeoutException) {
            okAt = 0
            throw BridgeError("The Linux took too long to answer.")
        } catch (e: Exception) {
            okAt = 0
            throw BridgeError("Lost the connection to the Linux (${e.message ?: e.javaClass.simpleName}).")
        }
        val o = PJson.obj(r.body) ?: emptyMap()
        if (!r.ok) {
            okAt = 0
            throw BridgeError(o.str("error") ?: "The Linux answered HTTP ${r.code}.", r.code)
        }
        okAt = System.currentTimeMillis()
        return o
    }

    // ------------------------------------------------------------------ MCP servers that run inside the Linux

    /** "everything" → base64 of the command, sent as X-Mx-Cmd so the bridge can restart the server by itself. */
    fun mcpHeaders(command: String): Map<String, String> = mapOf("X-Mx-Cmd" to B64.encode(command.toByteArray(Charsets.UTF_8)))

    fun isLinuxUrl(url: String?): Boolean = url?.startsWith(MCP_SCHEME) == true

    /** mxlinux://everything → the current bridge address + key (waking the Linux if needed). */
    fun resolveMcp(url: String): Pair<String, Map<String, String>> {
        val name = url.removePrefix(MCP_SCHEME).trim('/')
        val l = ensure()
        return (l.base.trimEnd('/') + "/mcp/" + name) to l.headers
    }

    /** A lowercase name the bridge accepts: "Brave Search" → "brave-search". */
    fun mcpName(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-', '_').take(40).ifBlank { "server" }
            .let { if (it.first().isLetterOrDigit()) it else "s$it" }

    /** What to put in front of a package name to run it: "@scope/pkg" → npx -y, "mcp-server-x" (python) → uvx. */
    fun commandFor(input: String): String {
        val t = input.trim()
        if (t.contains(' ')) return t
        return if (t.startsWith("mcp-server-")) "uvx $t" else "npx -y $t"
    }
}

/** Base64 without java.util.Base64 (API 26+) or android.util.Base64 (not in unit tests). */
object B64 {
    private const val A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun encode(b: ByteArray): String {
        val sb = StringBuilder((b.size + 2) / 3 * 4)
        var i = 0
        while (i < b.size) {
            val n = (b[i].toInt() and 0xff shl 16) or
                ((if (i + 1 < b.size) b[i + 1].toInt() and 0xff else 0) shl 8) or
                (if (i + 2 < b.size) b[i + 2].toInt() and 0xff else 0)
            sb.append(A[n shr 18 and 63]).append(A[n shr 12 and 63])
            sb.append(if (i + 1 < b.size) A[n shr 6 and 63] else '=')
            sb.append(if (i + 2 < b.size) A[n and 63] else '=')
            i += 3
        }
        return sb.toString()
    }
}

/** How a finished command reads for the AI. Pure. */
object LinuxText {
    fun run(command: String, o: Map<String, Any?>, max: Int = 12_000): String {
        val code = o.int("code") ?: -1
        val ms = (o["ms"] as? Number)?.toLong() ?: 0L
        val out = o.str("stdout").orEmpty().trimEnd()
        val err = o.str("stderr").orEmpty().trimEnd()
        val sb = StringBuilder()
        sb.append("$ ").append(command.take(300)).append('\n')
        sb.append(if (o.bool("timedOut") == true) "stopped: time limit reached after ${ms / 1000} s (use start_process for long jobs, then process_logs)"
            else "exit $code · ${"%.1f".format(ms / 1000.0)} s").append('\n')
        val half = max / 2
        if (out.isNotEmpty()) sb.append(cut(out, if (err.isEmpty()) max else half)).append('\n')
        if (err.isNotEmpty()) sb.append("stderr:\n").append(cut(err, if (out.isEmpty()) max else half)).append('\n')
        if (out.isEmpty() && err.isEmpty()) sb.append("(no output)\n")
        if (code != 0 && o.bool("timedOut") != true) hint(out + "\n" + err)?.let { sb.append("hint: ").append(it).append('\n') }
        return sb.toString().trimEnd()
    }

    /** Keeps the start and the end (errors are usually at the end). */
    fun cut(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max * 2 / 5) + "\n…[${s.length - max} characters cut]…\n" + s.takeLast(max * 3 / 5)

    /** Known phone/Termux problems → one line the AI can act on. */
    fun hint(output: String): String? {
        val o = output.lowercase()
        return when {
            "command not found" in o && ("npx" in o || "npm" in o || "node" in o) -> "Node.js isn't installed in this Linux. Ask the user to tap Set up again in Settings → Linux."
            "command not found" in o && ("uvx" in o || " uv" in o) -> "uv isn't installed. Run: pip install uv (ask the user first)."
            "sharp" in o && ("prebuilt" in o || "linux-arm64" in o || "android" in o) -> "sharp has no build for this phone (ARM/Android). Use a pure-JS alternative (jimp) or the Codespace."
            "puppeteer" in o || "chrome" in o && "download" in o -> "Puppeteer/Chrome can't run on a phone. Use the Codespace for browser automation."
            "node-gyp" in o || "gyp err" in o -> "A native module failed to build. On Termux run: pkg install python make clang (ask first), or use the Codespace."
            "eaddrinuse" in o -> "That port is already used. Pick another port or stop the other process (process_logs / stop_process)."
            "enospc" in o || "no space left" in o -> "The disk is full. Delete node_modules folders you don't need."
            "eacces" in o || "permission denied" in o -> "Permission denied: stay inside the workspace folder."
            "killed" in o && "signal" in o -> "Android killed the process (memory or the phantom-process limit). Try a smaller job or the Codespace."
            else -> null
        }
    }

    fun ls(o: Map<String, Any?>): String {
        val entries = o.list("entries").mapNotNull { it.asObj() }
        if (entries.isEmpty()) return "${o.str("path")}: (empty folder)"
        return o.str("path") + "\n" + entries.joinToString("\n") { e ->
            val t = e.str("type")
            (if (t == "dir") "📁 " + e.str("name") + "/" else "   " + e.str("name") + "  " + size((e["size"] as? Number)?.toLong() ?: 0))
        }
    }

    fun size(n: Long): String = when {
        n >= 1_048_576 -> "%.1f MB".format(n / 1_048_576.0)
        n >= 1024 -> "${n / 1024} KB"
        else -> "$n B"
    }

    fun proc(o: Map<String, Any?>, tier: String): String {
        val sb = StringBuilder()
        sb.append("process ").append(o.str("id")).append(" · ").append(o.str("name")).append(if (o.bool("running") == true) " · running" else " · stopped (exit ${o.str("exit")})").append('\n')
        val url = o.str("url")
        val local = o.str("local")
        if (!url.isNullOrBlank()) sb.append("public preview: ").append(url).append('\n')
        if (!local.isNullOrBlank()) {
            if (tier == Linux.TERMUX) sb.append("preview on this phone: ").append(local).append(" (open it in MAGIN X's browser; it works only on this phone)\n")
            else if (url.isNullOrBlank()) sb.append("listening inside the Linux on ").append(local).append(" (no public address)\n")
        }
        if (o.containsKey("listening") && o.bool("listening") == false && o.str("local") != null) sb.append("warning: nothing answered on that port yet; check process_logs\n")
        o.str("logs")?.trim()?.takeIf { it.isNotEmpty() }?.let { sb.append("last output:\n").append(cut(it, 4000)) }
        return sb.toString().trimEnd()
    }

    fun status(h: Map<String, Any?>, l: LinuxLink): String {
        val sb = StringBuilder()
        sb.append("Linux: ").append(when (l.tier) { Linux.TERMUX -> "Termux on the user's phone"; Linux.CODESPACE -> "the user's GitHub Codespace"; else -> "MAGIN X cloud sandbox" })
        sb.append(" · node ").append(h.str("node")).append(" · ").append(h.str("arch")).append(" · bridge ").append(h.str("bridge")).append('\n')
        sb.append("workspace: ").append(h.str("root")).append('\n')
        val procs = h.list("procs").mapNotNull { it.asObj() }
        if (procs.isNotEmpty()) sb.append("processes: ").append(procs.joinToString("; ") { p -> "${p.str("id")} ${p.str("name")}${p.str("url")?.let { " → $it" } ?: p.str("local")?.let { " → $it" } ?: ""}${if (p.bool("running") == true) "" else " (stopped)"}" }).append('\n')
        val mcp = h.list("mcp").mapNotNull { it.asObj() }
        if (mcp.isNotEmpty()) sb.append("MCP servers: ").append(mcp.joinToString(", ") { it.str("name").orEmpty() }).append('\n')
        val ports = h.list("ports").mapNotNull { (it as? Number)?.toInt() }
        if (ports.isNotEmpty()) sb.append("public ports you can use for previews: ").append(ports.joinToString(", ")).append('\n')
        if (l.tier == Linux.TERMUX) sb.append("note: this is a phone (ARM, Android). Packages with native parts (sharp, puppeteer, canvas) may not install; pure JS works.\n")
        return sb.toString().trimEnd()
    }
}
