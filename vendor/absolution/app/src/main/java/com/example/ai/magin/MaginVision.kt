package com.example.ai.magin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.util.LruCache
import com.example.data.MemeFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.ByteArrayOutputStream

/** What MAGIN-X "sees": one JPEG (a frame strip for GIFs / videos) plus a hint for the prompt. */
data class VisualInput(val base64Jpeg: String, val kind: Kind, val frames: Int) {
    enum class Kind(val label: String) { IMAGE("image"), GIF("GIF"), VIDEO("video") }

    /** Text that tells the model how to read the picture. */
    fun promptHint(): String = when (kind) {
        Kind.IMAGE -> "[ATTACHED IMAGE — look at it carefully: read any text/caption, recognise the meme format, characters, mood and the joke.]"
        Kind.GIF -> "[ATTACHED GIF — shown as $frames frames left→right in time order. Describe the motion/reaction and the joke.]"
        Kind.VIDEO -> "[ATTACHED VIDEO — shown as $frames key frames left→right in time order. Work out what happens.]"
    }
}

/**
 * What we know about memes this phone sent (title + small preview), keyed by the URL that went into the chat.
 * The chat message is only the URL, so without this MAGIN-X has nothing to go on when a big GIF won't load.
 */
object MemeCaptions {
    data class Info(val title: String, val thumb: String?)
    private val map = LruCache<String, Info>(96)
    fun remember(url: String, title: String, thumb: String?) {
        if (url.isBlank()) return
        map.put(url.trim(), Info(title.trim(), thumb?.takeIf { it.isNotBlank() && it.trim() != url.trim() }))
    }
    fun of(url: String): Info? = map.get(url.trim())
}

/**
 * Eyes for MAGIN-X. Turns an image / GIF / video (http(s) URL or content:// URI) into a compact
 * JPEG that every vision model can read. GIFs and videos become a strip of key frames so the
 * model understands motion. Results are cached, so re-asking about the same meme is instant.
 */
object MaginVision {
    private const val TAG = "MaginVision"
    private const val MAX_BYTES = 18 * 1024 * 1024
    /** Multi-frame decoding (Movie) is slow on big GIFs; above this size we read the first frame only. */
    private const val GIF_FRAMES_MAX_BYTES = 5 * 1024 * 1024
    private val cache = LruCache<String, VisualInput>(24)

    private val videoExt = listOf(".mp4", ".webm", ".mov", ".m4v", ".3gp", ".mkv")

    fun isVideoUrl(text: String): Boolean {
        val t = text.trim()
        if (t.contains(' ') || !t.startsWith("http")) return false
        val path = t.substringBefore('?').lowercase()
        return videoExt.any { path.endsWith(it) } || path.endsWith(".gifv") || t.contains("v.redd.it/")
    }

    /** True when a chat message body is something MAGIN-X can look at. */
    fun isVisual(text: String): Boolean = com.example.ui.chat.isImageMessage(text) || isVideoUrl(text)

    suspend fun load(context: Context, source: String): VisualInput? {
        val key = source.trim()
        cache.get(key)?.let { return it }
        val result = loadOnce(context, key)
            // The full GIF failed or was too slow: the small preview the picker showed is enough to judge a meme.
            ?: MemeCaptions.of(key)?.thumb?.let { thumb -> loadOnce(context, thumb.trim()) }
        if (result != null) cache.put(key, result)
        return result
    }

    private suspend fun loadOnce(context: Context, key: String): VisualInput? {
        return withTimeoutOrNull(15_000L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val lower = key.substringBefore('?').lowercase()
                    when {
                        key.startsWith("content://") || key.startsWith("file://") -> fromUri(context, Uri.parse(key))
                        isVideoUrl(key) -> fromVideo { r -> r.setDataSource(normalizeVideoUrl(key), HashMap()) }
                        lower.endsWith(".gif") -> fetchBytes(context, key)?.let { gifInput(it) }
                        else -> fetchBytes(context, key)?.let { bytes ->
                            if (isGif(bytes)) gifInput(bytes) else fromImageBytes(bytes)
                        }
                    }
                }.onFailure { Log.w(TAG, "vision load failed: ${it.message}") }.getOrNull()
            }
        }
    }

    /** Frames for small GIFs; the first frame (still shows the caption) for big ones or when frames fail. */
    private fun gifInput(bytes: ByteArray): VisualInput? {
        if (bytes.size <= GIF_FRAMES_MAX_BYTES) runCatching { fromGifBytes(bytes) }.getOrNull()?.let { return it }
        return fromImageBytes(bytes)
    }

    private fun normalizeVideoUrl(url: String): String =
        if (url.substringBefore('?').lowercase().endsWith(".gifv")) url.substringBefore('?').dropLast(5) + ".mp4" else url

    /** Coil's disk cache first (the bubble already downloaded it), network only as a fallback. */
    private fun fetchBytes(context: Context, url: String): ByteArray? =
        com.example.ui.chat.ChatImages.cachedBytes(context, url) ?: download(url)

    private fun download(url: String): ByteArray? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AbsolutionMaginX/1.0")
            .build()
        MemeFeed.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val body = r.body ?: return null
            val len = body.contentLength()
            if (len > MAX_BYTES) return null
            return body.bytes().takeIf { it.size <= MAX_BYTES }
        }
    }

    private fun isGif(b: ByteArray) = b.size > 6 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()

    private fun fromUri(context: Context, uri: Uri): VisualInput? {
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (mime.startsWith("video/")) return fromVideo { it.setDataSource(context, uri) }
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return if (mime == "image/gif" || isGif(bytes)) fromGifBytes(bytes) ?: fromImageBytes(bytes) else fromImageBytes(bytes)
    }

    private fun fromImageBytes(bytes: ByteArray, maxDim: Int = 768): VisualInput? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scaled = scaleDown(bmp, maxDim)
        return encode(scaled)?.let { VisualInput(it, VisualInput.Kind.IMAGE, 1) }
    }

    @Suppress("DEPRECATION")
    private fun fromGifBytes(bytes: ByteArray): VisualInput? {
        val movie = android.graphics.Movie.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val w = movie.width(); val h = movie.height()
        if (w <= 0 || h <= 0) return null
        val duration = movie.duration().coerceAtLeast(1)
        val count = if (duration < 400) 1 else 3
        // Draw each frame straight into a small bitmap (max 512 px): far less memory and time on big GIFs.
        val s = minOf(1f, 512f / maxOf(w, h))
        val fw = (w * s).toInt().coerceAtLeast(1); val fh = (h * s).toInt().coerceAtLeast(1)
        val frames = (0 until count).mapNotNull { i ->
            runCatching {
                val bmp = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(Color.WHITE)
                c.scale(s, s)
                movie.setTime(((duration - 1) * (i + 0.5f) / count).toInt())
                movie.draw(c, 0f, 0f)
                bmp
            }.getOrNull()
        }
        if (frames.isEmpty()) return null
        val strip = strip(frames)
        return encode(strip)?.let { VisualInput(it, VisualInput.Kind.GIF, frames.size) }
    }

    private fun fromVideo(setSource: (MediaMetadataRetriever) -> Unit): VisualInput? {
        val r = MediaMetadataRetriever()
        try {
            setSource(r)
            val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val points = if (durMs <= 0) listOf(0L) else listOf(0.12, 0.5, 0.88).map { (durMs * it * 1000).toLong() }
            val frames = points.mapNotNull { us ->
                runCatching { r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
            }
            if (frames.isEmpty()) return null
            return encode(strip(frames))?.let { VisualInput(it, VisualInput.Kind.VIDEO, frames.size) }
        } catch (e: Exception) {
            Log.w(TAG, "video frames failed: ${e.message}")
            return null
        } finally {
            runCatching { r.release() }
        }
    }

    /** Lays frames side by side (each ≤ 420 px tall) with thin white separators. */
    private fun strip(frames: List<Bitmap>): Bitmap {
        if (frames.size == 1) return scaleDown(frames[0], 768)
        val targetH = 360
        val scaled = frames.map { b ->
            val s = targetH.toFloat() / b.height
            Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), targetH, true)
        }
        val gap = 6
        val total = scaled.sumOf { it.width } + gap * (scaled.size - 1)
        val out = Bitmap.createBitmap(total, targetH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        var x = 0f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        scaled.forEach { b -> c.drawBitmap(b, x, 0f, paint); x += b.width + gap }
        return scaleDown(out, 1152)
    }

    private fun scaleDown(b: Bitmap, maxDim: Int): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= maxDim) return b
        val s = maxDim.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
    }

    private fun encode(b: Bitmap, quality: Int = 74): String? = runCatching {
        ByteArrayOutputStream().use { out ->
            b.compress(Bitmap.CompressFormat.JPEG, quality, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }.getOrNull()
}
