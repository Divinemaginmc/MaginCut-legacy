package com.absolute.maginx.agent

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import org.json.JSONObject

/**
 * The tiny localhost HTTP door to the Agent Service (bound to 127.0.0.1, a shared secret required). Termux's
 * phone-mcp.py calls it first for every phone action — milliseconds instead of an adb round-trip — and falls
 * back to adb whenever it answers "no". Other apps on the phone can reach localhost too, which is why every
 * request must carry the key MAGIN X writes into ~/.maginx/phone.json for Termux (they can't read our files).
 */
object AgentServer {
    const val PORT = 8766
    private const val TIMEOUT_MS = 4000

    @Volatile private var key: String? = null
    @Volatile private var thread: Thread? = null

    /** The secret Termux gets through phone.json. Generated once, stored in the app's private files. */
    fun key(context: android.content.Context): String {
        key?.let { return it }
        synchronized(this) {
            key?.let { return it }
            val f = java.io.File(context.filesDir, "agent.key")
            val k = if (f.exists() && f.length() in 8..200) {
                f.readText().trim().take(100)
            } else {
                java.util.UUID.randomUUID().toString().also { s -> f.writeText(s) }
            }
            key = k
            return k
        }
    }

    /** Starts once per process; a second call is a no-op. Serves strictly on 127.0.0.1. */
    fun start(context: android.content.Context) {
        if (thread?.isAlive == true) return
        synchronized(this) {
            if (thread?.isAlive == true) return
            val k = key(context)
            val t = Thread {
                try {
                    ServerSocket(PORT, 16, InetAddress.getByName("127.0.0.1")).use { ss ->
                        while (!Thread.currentThread().isInterrupted) {
                            val sock = try { ss.accept() } catch (_: Exception) { break }
                            // One request at a time: gestures are sequential on a phone anyway.
                            handle(sock, k)
                        }
                    }
                } catch (_: Exception) {
                    // Port taken or the process is dying: the adb fallback keeps everything working.
                }
            }
            t.isDaemon = true
            t.start()
            thread = t
        }
    }

    private fun handle(sock: Socket, k: String) {
        try {
            sock.soTimeout = TIMEOUT_MS
            val ins = sock.getInputStream()
            val rd = BufferedReader(InputStreamReader(ins))
            val reqLine = rd.readLine() ?: return
            var contentLength = 0
            var authorized = false
            while (true) {
                val h = rd.readLine() ?: break
                if (h.isEmpty()) break
                val lower = h.lowercase()
                if (lower.startsWith("x-mx-key:")) authorized = h.substringAfter(':').trim() == k
                if (lower.startsWith("content-length:")) contentLength = h.substringAfter(':').trim().toIntOrNull() ?: 0
            }
            var body = ""
            if (contentLength in 1..20000) {
                val buf = CharArray(contentLength)
                var n = 0
                while (n < contentLength) {
                    val c = rd.read(buf, n, contentLength - n)
                    if (c < 0) break
                    n += c
                }
                body = String(buf, 0, n)
            }
            val op = reqLine.split(" ").getOrNull(1)?.trim('/')?.trim() ?: ""
            val json = if (authorized) route(op, body) else JSONObject().put("ok", false).put("error", "bad key").toString()
            val bytes = json.toByteArray()
            sock.getOutputStream().write(
                ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + bytes.size +
                    "\r\nConnection: close\r\n\r\n").toByteArray() + bytes
            )
            sock.getOutputStream().flush()
        } catch (_: Exception) {
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun route(op: String, body: String): String {
        val o = try { JSONObject(if (body.isBlank()) "{}" else body) } catch (_: Exception) { JSONObject() }
        val started = System.currentTimeMillis()
        fun ok(extra: JSONObject.() -> Unit = {}): String =
            JSONObject().put("ok", true).put("ms", System.currentTimeMillis() - started).apply(extra).toString()
        fun err(msg: String): String = JSONObject().put("ok", false).put("error", msg).toString()
        return try {
            when (op) {
                "ping" -> ok()
                "screen" -> AgentService.screenLines()?.let { l -> ok { put("lines", l) } } ?: err("no tree (service off or secure screen)")
                "tap" -> if (AgentService.tap(o.optInt("x"), o.optInt("y"))) ok() else err("gesture failed")
                "swipe" -> if (AgentService.swipe(o.optInt("x1"), o.optInt("y1"), o.optInt("x2"), o.optInt("y2"),
                        o.optLong("ms", 300L).coerceIn(50L, 1000L))) ok() else err("gesture failed")
                "tap_text" -> AgentService.findNode(o.optString("label"))?.let { r ->
                    val x = (r.left + r.right) / 2
                    val y = (r.top + r.bottom) / 2
                    if (AgentService.tap(x, y)) ok { put("x", x); put("y", y) } else err("gesture failed")
                } ?: err("label not found (or service off)")
                "type" -> if (AgentService.type(o.optString("text"))) ok() else err("no editable focus — use the adb keyboard")
                "key" -> if (AgentService.key(o.optInt("code"))) ok() else err("key is not a global action here")
                "app" -> if (AgentService.launch(o.optString("pkg"))) ok() else err("could not launch — use adb")
                "resolve" -> run {
                    // The user's default browser (Google search opens it EXPLICITLY: no "open with" chooser).
                    val pkg = AgentService.live?.packageManager
                        ?.resolveActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com")),
                            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                    if (!pkg.isNullOrBlank()) ok { put("pkg", pkg) } else err("no default browser")
                }
                "url" -> run {
                    val uri = android.net.Uri.parse(o.optString("uri"))
                    if (uri.scheme != "https" && uri.scheme != "http") return@run err("only http(s) urls here")
                    val svc = AgentService.live ?: return@run err("service off")
                    val i = android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    // An explicit package (when given) never shows the chooser.
                    o.optString("pkg").takeIf { Regex("[A-Za-z0-9_.]+").matches(it) }?.let { i.setPackage(it) }
                    if (runCatching { svc.startActivity(i) }.isSuccess) ok() else err("could not open the url")
                }
                "battery" -> AgentService.batteryPct()?.let { p -> ok { put("pct", p) } } ?: err("service off")
                "current" -> AgentService.currentApp()?.let { p -> ok { put("pkg", p) } } ?: err("no tree")
                else -> err("unknown op")
            }
        } catch (e: Exception) {
            err((e.message ?: "error").take(120))
        }
    }
}
