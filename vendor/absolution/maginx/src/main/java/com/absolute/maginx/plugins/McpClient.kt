package com.absolute.maginx.plugins

import java.io.BufferedReader
import java.io.Closeable
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Minimal MCP client (JSON-RPC 2.0) for remote servers.
 *  - Streamable HTTP (spec 2025-03-26 and later): POST each message; the reply is JSON or an SSE stream; Mcp-Session-Id.
 *  - HTTP+SSE (2024-11-05): GET opens the event stream, an "endpoint" event says where to POST, replies come as events.
 * "auto" tries Streamable HTTP first and falls back to SSE, as the spec's backwards-compatibility section describes.
 * Blocking API: call it from a background thread.
 */
class McpClient(
    private val url: String,
    private val headers: Map<String, String> = emptyMap(),
    private val transport: String = "auto",
    private val timeoutMs: Int = 30_000
) : Closeable {

    /** [challenge] = the WWW-Authenticate header of a 401/403 (MCP sign-in starts from it, see McpAuth). */
    class McpError(msg: String, val code: Int = 0, val challenge: String? = null) : IOException(msg)

    var serverName: String = ""
        private set
    var serverVersion: String = ""
        private set
    var instructions: String = ""
        private set
    var mode: String = ""
        private set

    private var sessionId: String? = null
    private var protocol: String = PROTOCOL
    private val ids = AtomicLong(1)
    private var legacy: Legacy? = null
    private var initialized = false

    // ------------------------------------------------------------------ public API

    fun connect() {
        if (initialized) return
        val useSse = transport == "sse"
        if (!useSse) {
            try {
                initialize { method, params, id -> postStreamable(method, params, id) }
                mode = "streamable-http"
                initialized = true
                return
            } catch (e: McpError) {
                if (transport == "streamable-http" || e.code !in setOf(400, 404, 405, 406, 415)) throw e
            } catch (e: IOException) {
                if (transport == "streamable-http") throw e
            }
        }
        val l = Legacy(url)
        legacy = l
        l.open()
        initialize { method, params, id -> l.send(method, params, id) }
        mode = "sse"
        initialized = true
    }

    fun listTools(): List<ToolDef> {
        connect()
        val out = ArrayList<ToolDef>()
        var cursor: String? = null
        var pages = 0
        do {
            val params = if (cursor != null) mapOf("cursor" to cursor) else emptyMap<String, Any?>()
            val r = request("tools/list", params)
            r.list("tools").mapNotNull { it.asObj() }.forEach { t ->
                val name = t.str("name") ?: return@forEach
                out += ToolDef(
                    name = name,
                    description = (t.str("description") ?: t.str("title") ?: name).trim(),
                    schema = t.obj("inputSchema") ?: mapOf("type" to "object", "properties" to emptyMap<String, Any?>()),
                    readOnly = t.obj("annotations").bool("readOnlyHint") ?: false,
                    widget = t.obj("_meta").let { m -> m.obj("ui").str("resourceUri") ?: m.str("ui/resourceUri") ?: m.str("openai/outputTemplate") } != null
                )
            }
            cursor = r.str("nextCursor")?.takeIf { it.isNotEmpty() }
            pages++
        } while (cursor != null && pages < 10)
        return out
    }

    fun call(name: String, args: Map<String, Any?>, callTimeoutMs: Int = 90_000): ToolResult {
        connect()
        val r = request("tools/call", mapOf("name" to name, "arguments" to args), callTimeoutMs)
        return toolResult(r)
    }

    override fun close() {
        runCatching { legacy?.close() }
        val sid = sessionId
        if (sid != null && mode == "streamable-http") {
            runCatching {
                val c = Net.open(url, "DELETE", headers + mapOf("Mcp-Session-Id" to sid, "MCP-Protocol-Version" to protocol), null, 5_000)
                c.responseCode
                c.disconnect()
            }
        }
    }

    // ------------------------------------------------------------------ JSON-RPC plumbing

    private fun initialize(send: (String, Map<String, Any?>?, Long?) -> Map<String, Any?>?) {
        val r = send(
            "initialize",
            mapOf(
                "protocolVersion" to PROTOCOL,
                "capabilities" to emptyMap<String, Any?>(),
                "clientInfo" to mapOf("name" to "MAGIN X", "version" to "1.4")
            ),
            ids.getAndIncrement()
        ) ?: throw McpError("The server didn't answer initialize")
        val res = rpcResult(r)
        protocol = res.str("protocolVersion") ?: PROTOCOL
        serverName = res.obj("serverInfo").str("name").orEmpty()
        serverVersion = res.obj("serverInfo").str("version").orEmpty()
        instructions = res.str("instructions").orEmpty()
        send("notifications/initialized", null, null)
    }

    private fun request(method: String, params: Map<String, Any?>, tmo: Int = timeoutMs): Map<String, Any?> {
        val id = ids.getAndIncrement()
        val l = legacy
        val raw = if (l != null) l.send(method, params, id, tmo) else {
            try {
                postStreamable(method, params, id, tmo)
            } catch (e: McpError) {
                if (e.code != 404 || sessionId == null) throw e
                // Session expired on the server: start a new one and retry once.
                sessionId = null
                initialized = false
                connect()
                postStreamable(method, params, ids.getAndIncrement(), tmo)
            }
        } ?: throw McpError("No reply to $method")
        return rpcResult(raw)
    }

    private fun rpcResult(msg: Map<String, Any?>): Map<String, Any?> {
        msg.obj("error")?.let { e -> throw McpError(e.str("message") ?: "MCP error", e.int("code") ?: -1) }
        return msg.obj("result") ?: emptyMap()
    }

    private fun message(method: String, params: Map<String, Any?>?, id: Long?): String {
        val m = LinkedHashMap<String, Any?>()
        m["jsonrpc"] = "2.0"
        if (id != null) m["id"] = id
        m["method"] = method
        if (params != null) m["params"] = params
        return PJson.str(m)
    }

    /** Streamable HTTP: one POST, reply as JSON or as an SSE stream that carries our response. */
    private fun postStreamable(method: String, params: Map<String, Any?>?, id: Long?, tmo: Int = timeoutMs): Map<String, Any?>? {
        val h = LinkedHashMap(headers)
        h["Accept"] = "application/json, text/event-stream"
        h["Content-Type"] = "application/json"
        sessionId?.let { h["Mcp-Session-Id"] = it }
        if (method != "initialize") h["MCP-Protocol-Version"] = protocol
        var target = url
        var conn: HttpURLConnection? = null
        try {
            var code = 0
            for (hop in 0..4) {
                conn = Net.open(target, "POST", h, message(method, params, id), tmo)
                code = conn.responseCode
                val loc = conn.getHeaderField("Location")
                if (code in listOf(301, 302, 307, 308) && loc != null) {
                    target = URL(URL(target), loc).toString()
                    conn.disconnect()
                    continue
                }
                break
            }
            val c = conn ?: throw McpError("No connection")
            c.getHeaderField("Mcp-Session-Id")?.let { if (it.isNotBlank()) sessionId = it }
            if (id == null) return null // notification: 202 Accepted, no body
            if (code == 401 || code == 403) throw McpError("The server needs a valid token (HTTP $code). Add it in the plugin's settings.", code, c.getHeaderField("WWW-Authenticate"))
            if (code !in 200..299) {
                val err = runCatching { c.errorStream?.use { String(Net.readCapped(it, 4000)) } }.getOrNull().orEmpty()
                throw McpError("HTTP $code${if (err.isNotBlank()) ": " + err.take(200) else ""}", code)
            }
            val type = c.contentType.orEmpty().lowercase()
            return if (type.contains("text/event-stream")) {
                readSse(BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8))) { event, data ->
                    if (event != "message" && event.isNotEmpty()) return@readSse null
                    val parsed = PJson.parseOrNull(data)
                    val msgs = if (parsed is List<*>) parsed.mapNotNull { it.asObj() } else listOfNotNull(parsed.asObj())
                    for (m in msgs) {
                        val mid = (m["id"] as? Number)?.toLong() ?: m["id"]?.toString()?.toLongOrNull()
                        if (mid == id && (m.containsKey("result") || m.containsKey("error"))) return@readSse m
                        if (m.containsKey("method") && m.containsKey("id")) answerServerRequest(m)
                    }
                    null
                } ?: throw McpError("The stream ended without a reply to $method")
            } else {
                val body = c.inputStream.use { String(Net.readCapped(it, 8_000_000), Charsets.UTF_8) }
                when (val parsed = PJson.parseOrNull(body)) {
                    is Map<*, *> -> parsed.asObj()
                    is List<*> -> parsed.mapNotNull { it.asObj() }.firstOrNull { (it["id"] as? Number)?.toLong() == id }
                    else -> throw McpError("The server sent something that isn't JSON (${body.take(80)})", 415)
                }
            }
        } finally {
            conn?.disconnect()
        }
    }

    /** Servers may ping us mid-stream; answer pings, politely refuse the rest (sampling, elicitation, roots). */
    private fun answerServerRequest(m: Map<String, Any?>) {
        val reply = if (m.str("method") == "ping") mapOf("jsonrpc" to "2.0", "id" to m["id"], "result" to emptyMap<String, Any?>())
        else mapOf("jsonrpc" to "2.0", "id" to m["id"], "error" to mapOf("code" to -32601, "message" to "Not supported by MAGIN X"))
        Thread {
            runCatching {
                val h = LinkedHashMap(headers)
                h["Content-Type"] = "application/json"
                h["Accept"] = "application/json, text/event-stream"
                sessionId?.let { h["Mcp-Session-Id"] = it }
                h["MCP-Protocol-Version"] = protocol
                val target = legacy?.endpoint ?: url
                val c = Net.open(target, "POST", h, PJson.str(reply), 10_000)
                c.responseCode
                c.disconnect()
            }
        }.start()
    }

    // ------------------------------------------------------------------ legacy HTTP+SSE transport

    private inner class Legacy(private val sseUrl: String) {
        @Volatile var endpoint: String? = null
        private val pending = ConcurrentHashMap<Long, CompletableFuture<Map<String, Any?>>>()
        private var conn: HttpURLConnection? = null
        private var thread: Thread? = null
        private val ready = CompletableFuture<String>()

        fun open() {
            val h = LinkedHashMap(headers)
            h["Accept"] = "text/event-stream"
            h["Cache-Control"] = "no-cache"
            val c = Net.open(sseUrl, "GET", h, null, 0)
            c.connectTimeout = 15_000
            c.readTimeout = 0
            val code = c.responseCode
            if (code == 401 || code == 403) throw McpError("The server needs a valid token (HTTP $code). Add it in the plugin's settings.", code, c.getHeaderField("WWW-Authenticate"))
            if (code !in 200..299) throw McpError("HTTP $code opening the event stream", code)
            if (!c.contentType.orEmpty().contains("event-stream")) throw McpError("Not an MCP server (no event stream at this URL)", 415)
            conn = c
            thread = Thread {
                try {
                    readSse(BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8))) { event, data ->
                        if (event == "endpoint") {
                            val ep = URL(URL(sseUrl), data.trim()).toString()
                            endpoint = ep
                            ready.complete(ep)
                        } else {
                            val m = PJson.parseOrNull(data).asObj()
                            if (m != null) {
                                val mid = (m["id"] as? Number)?.toLong()
                                if (mid != null && (m.containsKey("result") || m.containsKey("error"))) pending.remove(mid)?.complete(m)
                                else if (m.containsKey("method") && m.containsKey("id")) answerServerRequest(m)
                            }
                        }
                        null
                    }
                } catch (_: Exception) {
                } finally {
                    val gone = McpError("The server closed the event stream")
                    ready.completeExceptionally(gone)
                    pending.values.forEach { it.completeExceptionally(gone) }
                }
            }.apply { isDaemon = true; name = "mcp-sse"; start() }
            try {
                ready.get(15, TimeUnit.SECONDS)
            } catch (e: Exception) {
                throw McpError("The server never said where to send messages (no endpoint event)")
            }
        }

        fun send(method: String, params: Map<String, Any?>?, id: Long?, tmo: Int = timeoutMs): Map<String, Any?>? {
            val ep = endpoint ?: throw McpError("Not connected")
            val future = if (id != null) CompletableFuture<Map<String, Any?>>().also { pending[id] = it } else null
            val h = LinkedHashMap(headers)
            h["Content-Type"] = "application/json"
            val c = Net.open(ep, "POST", h, message(method, params, id), tmo)
            val code = c.responseCode
            c.disconnect()
            if (code !in 200..299) {
                id?.let { pending.remove(it) }
                throw McpError("HTTP $code", code)
            }
            if (future == null) return null
            return try {
                future.get(tmo.toLong(), TimeUnit.MILLISECONDS)
            } catch (e: java.util.concurrent.TimeoutException) {
                pending.remove(id)
                throw McpError("$method timed out")
            } catch (e: java.util.concurrent.ExecutionException) {
                throw (e.cause as? IOException) ?: McpError(e.cause?.message ?: "failed")
            }
        }

        /** Non-blocking: disconnect() waits for the reader thread's lock on some JVMs, so do it on the side. */
        fun close() {
            val c = conn
            conn = null
            thread?.interrupt()
            Thread { runCatching { c?.disconnect() } }.apply { isDaemon = true; start() }
        }
    }

    companion object {
        const val PROTOCOL = "2025-06-18"

        /** Reads SSE events; [onEvent] returns non-null to stop and return that value. */
        fun <T> readSse(r: BufferedReader, onEvent: (event: String, data: String) -> T?): T? {
            var event = ""
            val data = StringBuilder()
            while (true) {
                val line = r.readLine() ?: break
                if (line.isEmpty()) {
                    if (data.isNotEmpty()) {
                        val v = onEvent(event, data.toString())
                        if (v != null) return v
                    }
                    event = ""
                    data.setLength(0)
                    continue
                }
                if (line.startsWith(":")) continue
                val field = line.substringBefore(':')
                var value = if (line.contains(':')) line.substringAfter(':') else ""
                if (value.startsWith(" ")) value = value.substring(1)
                when (field) {
                    "event" -> event = value
                    "data" -> { if (data.isNotEmpty()) data.append('\n'); data.append(value) }
                }
            }
            if (data.isNotEmpty()) return onEvent(event, data.toString())
            return null
        }

        /** MCP CallToolResult -> text for the model. */
        fun toolResult(r: Map<String, Any?>): ToolResult {
            val images = ArrayList<ToolImage>()
            fun isImageType(m: String?) = m?.lowercase()?.startsWith("image/") == true && !m.lowercase().contains("svg")
            fun isWebImage(u: String?) = u != null && Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(u) &&
                Regex("\\.(png|jpe?g|webp|gif)(\\?|#|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)
            fun add(img: ToolImage): String {
                if (images.size >= MAX_IMAGES || images.any { it.url.isNotEmpty() && it.url == img.url }) return ""
                images += img
                return "[image ${images.size} (${img.mime})]"
            }
            val parts = r.list("content").mapNotNull { it.asObj() }.map { c ->
                when (c.str("type")) {
                    "text" -> c.str("text").orEmpty()
                    "image" -> {
                        val d = c.str("data").orEmpty().substringAfter("base64,").trim()
                        if (d.length in 100..MAX_IMAGE_CHARS) add(ToolImage(c.str("mimeType") ?: "image/png", data = d))
                        else "[image ${c.str("mimeType") ?: ""}, ${d.length * 3 / 4 / 1024} KB, not shown]"
                    }
                    "audio" -> "[audio ${c.str("mimeType") ?: ""}]"
                    "resource_link" -> {
                        val u = c.str("uri")
                        if (isImageType(c.str("mimeType")) && u?.startsWith("http", true) == true || isWebImage(u)) add(ToolImage(c.str("mimeType") ?: "image/*", url = u!!))
                        else "[${c.str("name") ?: c.str("title") ?: "link"}](${u.orEmpty()})"
                    }
                    "resource" -> c.obj("resource").let { res ->
                        val blob = res.str("blob").orEmpty()
                        val u = res.str("uri")
                        when {
                            isImageType(res.str("mimeType")) && blob.length in 100..MAX_IMAGE_CHARS -> add(ToolImage(res.str("mimeType")!!, data = blob))
                            res.str("text") != null -> res.str("text")!!
                            isWebImage(u) -> add(ToolImage(res.str("mimeType") ?: "image/*", url = u!!))
                            else -> "[resource ${u.orEmpty()}]"
                        }
                    }
                    else -> PJson.str(c)
                }
            }.filter { it.isNotBlank() }
            // Some servers only put the picture's address in structuredContent ({"imageUrl": "https://…png"}).
            if (images.isEmpty()) imageUrls(r["structuredContent"]).forEach { add(ToolImage("image/*", url = it)) }
            val text = parts.joinToString("\n\n").ifBlank { r["structuredContent"]?.let { PJson.str(it, pretty = true) } ?: if (images.isNotEmpty()) "(image)" else "(no output)" }
            return ToolResult(text, r.bool("isError") ?: false, images)
        }

        /** http(s) image addresses anywhere in a JSON value (keys like url/imageUrl/image, or values ending .png/.jpg/.webp). */
        fun imageUrls(v: Any?, depth: Int = 0): List<String> {
            if (v == null || depth > 6) return emptyList()
            return when (v) {
                is String -> if (Regex("^https?://\\S+\\.(png|jpe?g|webp|gif)(\\?\\S*)?$", RegexOption.IGNORE_CASE).matches(v.trim())) listOf(v.trim()) else emptyList()
                is Map<*, *> -> v.entries.flatMap { (k, x) ->
                    val key = k.toString().lowercase()
                    if (x is String && x.startsWith("http", true) && (key.contains("image") || key.contains("img") || key == "thumbnail")) listOf(x.trim())
                    else imageUrls(x, depth + 1)
                }
                is List<*> -> v.flatMap { imageUrls(it, depth + 1) }
                else -> emptyList()
            }.distinct().take(MAX_IMAGES)
        }

        const val MAX_IMAGES = 4
        /** ~15 MB of picture. */
        const val MAX_IMAGE_CHARS = 20_000_000
    }
}
