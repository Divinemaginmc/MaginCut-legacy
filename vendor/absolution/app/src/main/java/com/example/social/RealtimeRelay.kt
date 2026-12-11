package com.example.social

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal Supabase Realtime **Broadcast** client (Phoenix protocol over one OkHttp WebSocket).
 * No tables, no auth session: public broadcast channels keyed by a hash of the chat topic, so
 * only phones that are in the same room/DM land on the same channel.
 *
 * Used for live game state + Hangout Lounge sync. The chat's MQTT side channel carries the very
 * same messages in parallel (dedup by message id), so a blocked/overloaded Realtime never breaks a match.
 */
object RealtimeRelay {
    private const val TAG = "RealtimeRelay"

    data class Incoming(val channelKey: String, val event: String, val payload: JSONObject)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
    private val baseUrl: String by lazy { runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/') }
    private val apiKey: String by lazy { runCatching { BuildConfig.SUPABASE_ANON_KEY }.getOrDefault("").trim() }

    private val wanted = ConcurrentHashMap<String, Int>() // channelKey → refcount
    private val joined = ConcurrentHashMap.newKeySet<String>()
    private val ref = AtomicInteger(1)
    @Volatile private var ws: WebSocket? = null
    @Volatile private var open = false
    @Volatile private var connecting = false
    private var heartbeat: Job? = null
    private var backoffMs = 1_500L

    private val _incoming = MutableSharedFlow<Incoming>(extraBufferCapacity = 512)
    val incoming: SharedFlow<Incoming> = _incoming.asSharedFlow()

    val isConnected: Boolean get() = open

    val available: Boolean get() = baseUrl.startsWith("https://") && apiKey.isNotBlank()

    /** Stable, opaque channel key for a chat topic (same on every phone). */
    fun keyFor(sharedTopic: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(("absolution:" + sharedTopic).toByteArray(Charsets.UTF_8))
        return "abx-" + d.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun join(channelKey: String) {
        if (!available) return
        wanted.merge(channelKey, 1, Int::plus)
        if (open) sendJoin(channelKey) else connect()
    }

    fun leave(channelKey: String) {
        val left = wanted.computeIfPresent(channelKey) { _, n -> if (n <= 1) null else n - 1 }
        if (left == null && joined.remove(channelKey)) {
            send(JSONObject().put("topic", "realtime:$channelKey").put("event", "phx_leave").put("payload", JSONObject()).put("ref", ref.getAndIncrement().toString()))
        }
    }

    fun broadcast(channelKey: String, event: String, payload: JSONObject) {
        if (!available || !open || channelKey !in joined) return
        send(
            JSONObject()
                .put("topic", "realtime:$channelKey")
                .put("event", "broadcast")
                .put("payload", JSONObject().put("type", "broadcast").put("event", event).put("payload", payload))
                .put("ref", ref.getAndIncrement().toString())
        )
    }

    private fun send(obj: JSONObject) {
        runCatching { ws?.send(obj.toString()) }
    }

    private fun sendJoin(channelKey: String) {
        val config = JSONObject()
            .put("broadcast", JSONObject().put("self", false).put("ack", false))
            .put("presence", JSONObject().put("key", ""))
            .put("private", false)
        val r = ref.getAndIncrement().toString()
        send(
            JSONObject()
                .put("topic", "realtime:$channelKey")
                .put("event", "phx_join")
                .put("payload", JSONObject().put("config", config))
                .put("ref", r)
                .put("join_ref", r)
        )
        joined.add(channelKey)
    }

    @Synchronized
    private fun connect() {
        if (open || connecting || !available || wanted.isEmpty()) return
        connecting = true
        val wsUrl = baseUrl.replaceFirst("https://", "wss://") + "/realtime/v1/websocket?apikey=" + apiKey + "&vsn=1.0.0"
        val req = runCatching { Request.Builder().url(wsUrl).build() }.getOrNull() ?: run { connecting = false; return }
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                open = true
                connecting = false
                backoffMs = 1_500L
                joined.clear()
                wanted.keys.forEach { sendJoin(it) }
                heartbeat?.cancel()
                heartbeat = scope.launch {
                    while (isActive && open) {
                        delay(25_000)
                        send(JSONObject().put("topic", "phoenix").put("event", "heartbeat").put("payload", JSONObject()).put("ref", ref.getAndIncrement().toString()))
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = runCatching { JSONObject(text) }.getOrNull() ?: return
                val topic = o.optString("topic")
                if (!topic.startsWith("realtime:")) return
                if (o.optString("event") == "phx_reply") {
                    val status = o.optJSONObject("payload")?.optString("status")
                    if (status != null && status != "ok") Log.w(TAG, "join $topic → $status")
                    return
                }
                if (o.optString("event") != "broadcast") return
                val p = o.optJSONObject("payload") ?: return
                val inner = p.optJSONObject("payload") ?: return
                _incoming.tryEmit(Incoming(topic.removePrefix("realtime:"), p.optString("event"), inner))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped()
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "realtime down: ${t.message}")
                dropped()
            }
        })
    }

    private fun dropped() {
        open = false
        connecting = false
        joined.clear()
        heartbeat?.cancel()
        ws = null
        if (wanted.isEmpty()) return
        val wait = backoffMs
        backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        scope.launch {
            delay(wait)
            connect()
        }
    }
}
