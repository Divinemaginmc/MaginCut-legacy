package com.absolute.maginx.voice

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * 100 % client-side Microsoft Edge neural voices (the "Read aloud" endpoint) over an OkHttp
 * WebSocket. Kotlin (not the WebView) owns the socket because only native code can send the
 * `Origin: chrome-extension://…` header the service insists on. No proxy, no server, no key.
 *
 * Returns 24 kHz / 48 kbps mono MP3 bytes, or null (the voice engine then falls back).
 */
object EdgeTts {
    private const val TAG = "EdgeTts"
    private const val WSS =
        "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken=${EdgeTtsDrm.TRUSTED_CLIENT_TOKEN}"
    private val MAJOR = EdgeTtsDrm.CHROMIUM_FULL_VERSION.substringBefore('.')
    private val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/$MAJOR.0.0.0 Safari/537.36 Edg/$MAJOR.0.0.0"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .pingInterval(0, TimeUnit.SECONDS)
            .build()
    }

    /** Consecutive failures → short bench so a broken endpoint doesn't add latency to every line. */
    @Volatile private var failStreak = 0
    @Volatile private var benchedUntil = 0L

    val isBenched: Boolean get() = System.currentTimeMillis() < benchedUntil

    private fun jsDate(): String {
        val f = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date())
    }

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    /**
     * [rate] like "+5%", [pitch] like "-8Hz", [volume] like "+0%". [text] must already be clean
     * plain words (see PromptBuilder.voiceText); it is XML-escaped here. Long text is truncated to ~900 chars.
     */
    suspend fun synthesize(
        text: String,
        voice: String,
        rate: String = "+0%",
        pitch: String = "+0Hz",
        volume: String = "+0%",
        timeoutMs: Long = 9_000L
    ): ByteArray? {
        if (text.isBlank() || isBenched) return null
        val hq = !hqRejected
        val first = attempt(text, voice, rate, pitch, volume, timeoutMs, hq)
        var out = when {
            first.audio != null -> first.audio
            first.skewFixed -> attempt(text, voice, rate, pitch, volume, timeoutMs, hq).audio
            else -> null
        }
        // 🔊 96 kbps is crisper (48 kbps MP3 smears consonants into a crackly hiss). If the endpoint
        // refuses it, remember and use the classic 48 kbps stream from now on.
        if (out == null && hq) {
            out = attempt(text, voice, rate, pitch, volume, minOf(timeoutMs, 6_000L), hq = false).audio
            if (out != null) { hqRejected = true; Log.d(TAG, "edge: 96 kbps refused, using 48 kbps") }
        }
        if (out == null) {
            failStreak++
            if (failStreak >= 3) { benchedUntil = System.currentTimeMillis() + 90_000L; failStreak = 0 }
        } else failStreak = 0
        return out
    }

    private class Outcome(val audio: ByteArray?, val skewFixed: Boolean = false)

    @Volatile private var hqRejected = false
    private const val FORMAT_HQ = "audio-24khz-96kbitrate-mono-mp3"
    private const val FORMAT_STD = "audio-24khz-48kbitrate-mono-mp3"

    private suspend fun attempt(text: String, voice: String, rate: String, pitch: String, volume: String, timeoutMs: Long, hq: Boolean = false): Outcome {
        val format = if (hq) FORMAT_HQ else FORMAT_STD
        val connId = UUID.randomUUID().toString().replace("-", "")
        val url = "$WSS&ConnectionId=$connId&Sec-MS-GEC=${EdgeTtsDrm.token()}&Sec-MS-GEC-Version=${EdgeTtsDrm.SEC_MS_GEC_VERSION}"
        val req = Request.Builder()
            .url(url)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("User-Agent", UA)
            .header("Accept-Encoding", "gzip, deflate, br, zstd")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", "muid=${EdgeTtsDrm.muid()};")
            .build()
        val audio = ByteArrayOutputStream()
        val done = CompletableDeferred<Outcome>()
        val safeText = xmlEscape(text.take(900))
        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
            "<voice name='$voice'><prosody pitch='$pitch' rate='$rate' volume='$volume'>$safeText</prosody></voice></speak>"

        val ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val ts = jsDate()
                webSocket.send(
                    "X-Timestamp:$ts\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
                        "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"}," +
                        "\"outputFormat\":\"$format\"}}}}\r\n"
                )
                webSocket.send(
                    "X-RequestId:${UUID.randomUUID().toString().replace("-", "")}\r\nContent-Type:application/ssml+xml\r\n" +
                        "X-Timestamp:${ts}Z\r\nPath:ssml\r\n\r\n$ssml"
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    val bytes = audio.toByteArray()
                    done.complete(Outcome(bytes.takeIf { it.size > 600 }))
                    webSocket.close(1000, null)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size < 2) return
                val raw = bytes.toByteArray()
                val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                if (headerLen + 2 > raw.size) return
                val header = String(raw, 2, headerLen, Charsets.US_ASCII)
                if (!header.contains("Path:audio")) return
                val start = 2 + headerLen
                if (start < raw.size) audio.write(raw, start, raw.size - start)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                var fixed = false
                if (response?.code == 403) {
                    // Expired token window → the phone clock is off; resync from the server date once.
                    val before = EdgeTtsDrm.clockSkewSeconds
                    EdgeTtsDrm.adjustFromServerDate(response.header("Date"))
                    fixed = EdgeTtsDrm.clockSkewSeconds != before
                }
                Log.d(TAG, "edge ws failed (${response?.code}): ${t.message}")
                done.complete(Outcome(null, fixed))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!done.isCompleted) done.complete(Outcome(audio.toByteArray().takeIf { it.size > 600 }))
            }
        })
        val res = withTimeoutOrNull(timeoutMs) { done.await() }
        if (res == null) runCatching { ws.cancel() }
        return res ?: Outcome(null)
    }
}

/**
 * Second keyless online voice: StreamElements' public Amazon Polly endpoint (plain GET → MP3).
 * Used when the Edge socket is down. Voices are Polly names (Brian, Matthew, Joey, Amy…).
 */
object StreamElementsTts {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(9, TimeUnit.SECONDS).build()
    }
    @Volatile private var benchedUntil = 0L

    suspend fun synthesize(text: String, voice: String): ByteArray? = suspendCancellableCoroutine { cont ->
        if (System.currentTimeMillis() < benchedUntil || text.isBlank()) { cont.resume(null); return@suspendCancellableCoroutine }
        val url = okhttp3.HttpUrl.Builder().scheme("https").host("api.streamelements.com")
            .addPathSegments("kappa/v2/speech").addQueryParameter("voice", voice)
            .addQueryParameter("text", text.take(480)).build()
        val call = client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14)").build())
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                benchedUntil = System.currentTimeMillis() + 60_000L
                if (cont.isActive) cont.resume(null)
            }

            override fun onResponse(call: okhttp3.Call, response: Response) {
                val bytes = response.use { r ->
                    val type = r.header("Content-Type").orEmpty()
                    if (r.isSuccessful && (type.contains("audio") || type.contains("mpeg") || type.contains("octet"))) r.body?.bytes() else null
                }
                if (bytes == null || bytes.size < 600) benchedUntil = System.currentTimeMillis() + 120_000L
                if (cont.isActive) cont.resume(bytes?.takeIf { it.size >= 600 })
            }
        })
    }
}
