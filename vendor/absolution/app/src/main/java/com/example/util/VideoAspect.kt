package com.example.util

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.model.YouTubeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Real video orientation, so portrait videos are shown portrait and landscape ones landscape.
 *
 * YouTube: links rarely say whether a video is vertical (a Short shared as `watch?v=` or
 * `youtu.be/` looks like any other video, and titles/tags are unreliable). YouTube itself knows:
 * `https://www.youtube.com/shorts/<id>` answers 200 for a real (vertical) Short and redirects to
 * `/watch?v=<id>` for a normal (landscape) video. The answer is cached in memory and on disk per
 * video id, so each video is probed at most once.
 *
 * Local videos: width/height/rotation from [MediaMetadataRetriever], cached per URI.
 */
object VideoAspect {
    const val PORTRAIT = 9f / 16f
    const val LANDSCAPE = 16f / 9f

    private const val TAG = "VideoAspect"
    private const val PREFS = "video_aspect_cache_v1"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

    private val memory = ConcurrentHashMap<String, Float>()
    private val probeLocks = ConcurrentHashMap<String, Mutex>()

    // ───────────────────────────── YouTube ─────────────────────────────

    /** Instant answer from the URL alone: `/shorts/` links are always vertical. */
    fun youtubeUrlHint(url: String?): Float? =
        if (url != null && url.contains("/shorts/", ignoreCase = true)) PORTRAIT else null

    /** Cached answer for a YouTube URL (memory, then disk), or the URL hint. */
    fun cachedYouTube(context: Context?, url: String?): Float? {
        youtubeUrlHint(url)?.let { return it }
        val id = YouTubeUtils.extractVideoId(url) ?: return null
        memory["yt:$id"]?.let { return it }
        val stored = context?.applicationContext
            ?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getFloat("yt:$id", -1f)
            ?: -1f
        return stored.takeIf { it > 0f }?.also { memory["yt:$id"] = it }
    }

    /** Resolves the real orientation of a YouTube video (network probe once, then cached). */
    suspend fun resolveYouTube(context: Context, url: String?): Float? {
        cachedYouTube(context, url)?.let { return it }
        val id = YouTubeUtils.extractVideoId(url) ?: return null
        val lock = probeLocks.getOrPut(id) { Mutex() }
        return lock.withLock {
            memory["yt:$id"]?.let { return@withLock it }
            val ratio = withContext(Dispatchers.IO) {
                val shorts = probeShorts(id)
                // Long vertical uploads aren't Shorts (so /shorts/ redirects) but are still portrait:
                // YouTube's oEmbed reports the player size, which is taller than wide for them.
                if (shorts == PORTRAIT) PORTRAIT else probeOEmbed(id) ?: shorts
            } ?: return@withLock null
            memory["yt:$id"] = ratio
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putFloat("yt:$id", ratio)
                .apply()
            ratio
        }
    }

    /** 200 on /shorts/<id> → vertical Short; redirect to /watch → landscape; anything else → unknown. */
    private fun probeShorts(id: String): Float? {
        var target = "https://www.youtube.com/shorts/$id"
        repeat(4) {
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 6_000
                readTimeout = 6_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept-Language", "en-US,en;q=0.8")
                // Skip the EU consent interstitial if it applies.
                setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
            }
            try {
                val code = conn.responseCode
                when {
                    code == 200 -> return if (target.contains("/shorts/")) PORTRAIT else null
                    code in 300..399 -> {
                        val location = conn.getHeaderField("Location") ?: return null
                        val next = URL(URL(target), location).toString()
                        when {
                            next.contains("/watch") -> return LANDSCAPE
                            next.contains("/shorts/") -> target = next // e.g. www → m. host hop
                            else -> return null // consent / sign-in walls: unknown
                        }
                    }
                    else -> return null
                }
            } catch (t: Throwable) {
                Log.d(TAG, "Shorts probe failed for $id: ${t.message}")
                return null
            } finally {
                runCatching { conn.inputStream?.close() }
                conn.disconnect()
            }
        }
        return null
    }

    /** oEmbed width/height → portrait when taller than wide; null when unknown. */
    private fun probeOEmbed(id: String): Float? {
        val conn = (URL(
            "https://www.youtube.com/oembed?format=json&url=" +
                java.net.URLEncoder.encode("https://www.youtube.com/watch?v=$id", "UTF-8")
        ).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", UA)
        }
        return try {
            if (conn.responseCode != 200) return null
            val json = org.json.JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val w = json.optDouble("width", 0.0)
            val h = json.optDouble("height", 0.0)
            when {
                w <= 0.0 || h <= 0.0 -> null
                h > w * 1.05 -> PORTRAIT
                w > h * 1.05 -> LANDSCAPE
                else -> 1f
            }
        } catch (t: Throwable) {
            Log.d(TAG, "oEmbed probe failed for $id: ${t.message}")
            null
        } finally {
            conn.disconnect()
        }
    }

    // ───────────────────────────── Local videos ─────────────────────────────

    fun cachedLocal(uri: String?): Float? = uri?.let { memory["file:$it"] }

    /** Real display aspect ratio (width / height, rotation applied) of a local video. */
    suspend fun resolveLocal(context: Context, uri: String?): Float? {
        if (uri.isNullOrBlank()) return null
        memory["file:$uri"]?.let { return it }
        val ratio = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uri))
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull()
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull()
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (w != null && h != null && w > 0f && h > 0f) {
                    (if (rotation == 90 || rotation == 270) h / w else w / h).coerceIn(0.45f, 2.4f)
                } else null
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        } ?: return null
        if (memory.size > 400) memory.keys.filter { it.startsWith("file:") }.forEach { memory.remove(it) }
        memory["file:$uri"] = ratio
        return ratio
    }
}

/**
 * Aspect ratio (width / height) to show a YouTube video at. Starts from the cache / URL /
 * [fallbackGuess] and switches to the real orientation as soon as it's known.
 */
@Composable
fun rememberYouTubeAspectRatio(url: String?, fallbackGuess: Float = VideoAspect.LANDSCAPE): Float {
    val context = LocalContext.current
    val initial = remember(url) { VideoAspect.cachedYouTube(context, url) ?: fallbackGuess }
    val state = produceState(initialValue = initial, key1 = url) {
        VideoAspect.resolveYouTube(context, url)?.let { value = it }
    }
    return state.value
}

/** Real aspect ratio of a local video, or null until known. */
@Composable
fun rememberLocalVideoAspectRatio(uri: String?): Float? {
    val context = LocalContext.current
    val state = produceState(initialValue = VideoAspect.cachedLocal(uri), key1 = uri) {
        if (value == null) value = VideoAspect.resolveLocal(context, uri)
    }
    return state.value
}
