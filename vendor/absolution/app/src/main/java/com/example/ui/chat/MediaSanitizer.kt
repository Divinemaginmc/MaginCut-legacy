package com.example.ui.chat

import android.content.ClipboardManager
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Strict media sanitizer. Every chat image / GIF / video URL goes through [clean] before it is loaded:
 *  - HTML entities decoded (`&amp;` → `&`, plus `&#38;`, `&quot;`, `&#x2F;` …), common in Reddit / imgur links
 *  - `.gifv` → `.gif` (imgur serves the real GIF at the same path)
 *  - `.mp4` / `.webm` / `.m4v` / `.mov` render as an inline video: tap to play (v-2:2: no auto-play), loop, muted
 *  - no-referrer: media requests never carry a `Referer` header, the equivalent of referrerPolicy="no-referrer"
 *    (hotlink-protected hosts like imgur / reddit reject requests that do)
 *  - failed images hide themselves and fall back to an imgflip link ([fallbackFor])
 */
object MediaSanitizer {
    const val FALLBACK = "https://imgflip.com"

    private val ENTITY = Regex("&(amp|quot|apos|lt|gt|#38|#x26|#39|#x27|#34|#x2F|#47);", RegexOption.IGNORE_CASE)

    fun decodeEntities(s: String): String {
        var out = s
        // Repeat: Reddit double-encodes ("&amp;amp;").
        repeat(3) {
            val next = ENTITY.replace(out) { m ->
                when (m.groupValues[1].lowercase(Locale.ROOT)) {
                    "amp", "#38", "#x26" -> "&"
                    "quot", "#34" -> "\""
                    "apos", "#39", "#x27" -> "'"
                    "lt" -> "<"
                    "gt" -> ">"
                    "#x2f", "#47" -> "/"
                    else -> m.value
                }
            }
            if (next == out) return out
            out = next
        }
        return out
    }

    /** The sanitized URL to actually load. */
    fun clean(raw: String): String {
        var u = decodeEntities(raw.trim()).trim().trim('"', '\'', '<', '>')
        if (u.startsWith("//")) u = "https:$u"
        val path = u.substringBefore('?').substringBefore('#')
        val tail = u.removePrefix(path)
        if (path.lowercase(Locale.ROOT).endsWith(".gifv")) u = path.dropLast(5) + ".gif" + tail
        return u
    }

    fun isVideo(url: String): Boolean {
        val p = clean(url).substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return p.endsWith(".mp4") || p.endsWith(".webm") || p.endsWith(".m4v") || p.endsWith(".mov")
    }

    /** Where a failed image falls back to: the imgflip page for imgflip memes, imgflip.com otherwise. */
    fun fallbackFor(url: String): String {
        val u = clean(url)
        val host = runCatching { Uri.parse(u).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        if (host == "i.imgflip.com") {
            val id = u.substringAfterLast('/').substringBefore('.').substringBefore('?')
            if (id.isNotBlank()) return "$FALLBACK/i/$id"
        }
        return FALLBACK
    }

    /** Headers for media requests: a browser UA and deliberately NO Referer. */
    val HEADERS: Map<String, String> = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36",
        "Accept" to "image/avif,image/webp,image/apng,image/*,video/*,*/*;q=0.8"
    )

    // ------------------------------------------------------------------ clipboard image auto-catch

    data class ClipImage(val key: String, val uri: Uri?, val url: String?, val mime: String?)

    private var lastOfferedKey: String? = null
    private var lastStamp = 0L

    /**
     * Reads the clipboard once (on focus / resume) and returns a copied image that hasn't been
     * offered yet: a content:// image (screenshot, "Copy image") or an image / GIF / video URL.
     */
    fun peekClipboardImage(context: Context): ClipImage? = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        if (!cm.hasPrimaryClip()) return null
        // Look at the description first (no "pasted from clipboard" toast) and only read a clip
        // we haven't looked at yet.
        val pre = cm.primaryClipDescription ?: return null
        val stamp = clipStamp(pre)
        if (stamp != 0L && stamp == lastStamp) return null
        val hasImage = (0 until pre.mimeTypeCount).any { pre.getMimeType(it).startsWith("image/") }
        val hasText = pre.hasMimeType("text/*")
        val hasUri = pre.hasMimeType("text/uri-list")
        if (!hasImage && !hasText && !hasUri) return null
        lastStamp = stamp
        val clip = cm.primaryClip ?: return null
        val desc = clip.description
        if (clip.itemCount == 0) return null
        val item = clip.getItemAt(0)
        val uri = item.uri
        val isImageMime = (0 until desc.mimeTypeCount).any { desc.getMimeType(it).startsWith("image/") }
        val found = when {
            uri != null && (isImageMime || context.contentResolver.getType(uri)?.startsWith("image/") == true) -> {
                val mime = context.contentResolver.getType(uri) ?: desc.getMimeType(0)
                ClipImage("u:$uri:${clipStamp(desc)}", uri, null, mime)
            }
            else -> {
                val text = item.text?.toString()?.trim().orEmpty()
                val cleaned = clean(text)
                if (text.length in 10..2048 && (isImageMessage(cleaned) || isVideoLink(cleaned))) ClipImage("t:$cleaned", null, cleaned, null) else null
            }
        } ?: return null
        if (found.key == lastOfferedKey) return null
        found
    }.getOrNull()

    fun markOffered(c: ClipImage) { lastOfferedKey = c.key }

    private fun clipStamp(d: android.content.ClipDescription): Long =
        if (android.os.Build.VERSION.SDK_INT >= 26) d.timestamp else 0L

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(40, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Uploads a copied local image so everybody in the chat can see it. catbox.moe (anonymous,
     * permanent) first, with litterbox (72 h) as backup. Returns the public URL or null.
     */
    suspend fun upload(context: Context, uri: Uri, mime: String?): String? = withContext(Dispatchers.IO) {
        val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return@withContext null
        if (raw.isEmpty() || raw.size > 20 * 1024 * 1024) return@withContext null
        val type = (mime ?: "image/png").takeIf { it.startsWith("image/") } ?: "image/png"
        val ext = when {
            type.contains("gif") -> "gif"
            type.contains("webp") -> "webp"
            type.contains("jpeg") || type.contains("jpg") -> "jpg"
            else -> "png"
        }
        // v-2:2 Media privacy: location (GPS/XMP) removed before the photo goes public (Settings → Media & Data).
        com.example.engine.settings.MediaPrefs.init(context)
        val bytes = if (com.example.engine.settings.MediaPrefs.stripLocation) com.example.engine.media.MediaPrivacy.stripLocation(context, raw, ext) else raw
        val hosts = listOf(
            "https://catbox.moe/user/api.php" to null,
            "https://litterbox.catbox.moe/resources/internals/api.php" to "72h"
        )
        for ((endpoint, time) in hosts) {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("reqtype", "fileupload")
                .apply { if (time != null) addFormDataPart("time", time) }
                .addFormDataPart("fileToUpload", "clip.$ext", bytes.toRequestBody(type.toMediaTypeOrNull()))
                .build()
            val res = runCatching {
                http.newCall(Request.Builder().url(endpoint).post(body).header("User-Agent", HEADERS.getValue("User-Agent")).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.string()?.trim() else null
                }
            }.onFailure { Log.d("MediaSanitizer", "upload to $endpoint failed: ${it.message}") }.getOrNull()
            if (res != null && res.startsWith("https://")) return@withContext res
        }
        null
    }
}

/**
 * Inline chat video: starts when shown — callers show it only after a tap (no auto-play) — loop, muted (TextureView, so it scrolls and clips
 * smoothly inside the bubble list). [onError] lets the caller hide it / fall back.
 */
@Composable
fun InlineLoopVideo(url: String, modifier: Modifier = Modifier, onError: () -> Unit = {}, onReady: () -> Unit = {}) {
    val context = LocalContext.current
    var aspect by remember(url) { mutableFloatStateOf(16f / 9f) }
    val holder = remember(url) { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(url) {
        onDispose {
            runCatching { holder[0]?.stop() }
            runCatching { holder[0]?.release() }
            holder[0] = null
        }
    }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val mp = MediaPlayer()
                        holder[0] = mp
                        runCatching {
                            mp.setDataSource(context, Uri.parse(MediaSanitizer.clean(url)), MediaSanitizer.HEADERS)
                            mp.setSurface(Surface(st))
                            mp.isLooping = true
                            mp.setVolume(0f, 0f)
                            mp.setOnPreparedListener { p ->
                                if (p.videoWidth > 0 && p.videoHeight > 0) aspect = (p.videoWidth.toFloat() / p.videoHeight).coerceIn(0.5f, 2.2f)
                                p.start()
                                onReady()
                            }
                            mp.setOnErrorListener { _, _, _ -> onError(); true }
                            mp.prepareAsync()
                        }.onFailure { onError() }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { holder[0]?.release() }
                        holder[0] = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier.width(240.dp).aspectRatio(aspect)
    )
}
