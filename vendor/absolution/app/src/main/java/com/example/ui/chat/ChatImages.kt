package com.example.ui.chat

import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.MemeFeed
import com.example.data.MemeItem

/**
 * TURBO image loader for chat + meme picker: animated GIFs, video frames, a big shared disk cache,
 * 25 % RAM cache and the meme feed's high-parallelism OkHttp client (20 connections per host
 * instead of OkHttp's default 5 — so a grid of i.redd.it thumbnails loads all at once).
 */
object ChatImages {
    @Volatile private var loader: ImageLoader? = null

    fun loader(context: Context): ImageLoader = loader ?: synchronized(this) {
        loader ?: ImageLoader.Builder(context.applicationContext)
            // Same pool/dispatcher as the feed, but no hard call deadline: a 6 MB GIF on a slow
            // network must finish instead of being killed at 10 s (that left blank tiles/bubbles).
            .okHttpClient {
                MemeFeed.client.newBuilder()
                    .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
            }
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache { MemoryCache.Builder(context.applicationContext).maxSizePercent(0.25).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.applicationContext.cacheDir.resolve("chat_images"))
                    .maxSizeBytes(300L * 1024 * 1024)
                    .build()
            }
            .crossfade(120)
            .respectCacheHeaders(false)
            .build()
            .also { loader = it }
    }

    /** Request for a grid thumbnail: small decode size, cached everywhere. */
    fun thumbRequest(context: Context, meme: MemeItem, attempt: Int = 0): ImageRequest =
        ImageRequest.Builder(context)
            // attempt 0 → small preview, 1 → original file (some preview links expire / 403)
            .data(if (attempt == 0) meme.gridUrl else meme.url)
            .size(360)
            // Data Saver: GIF tiles stay still (first frame) until tapped.
            .apply { if (com.example.engine.settings.MediaPrefs.dataSaver) decoderFactory(coil.decode.BitmapFactoryDecoder.Factory()) }
            .allowHardware(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(120)
            .build()

    /**
     * Bytes of an image the chat already downloaded (Coil disk cache), so MAGIN-X can "look" at a
     * meme / GIF / photo instantly instead of downloading it a second time. Null when not cached.
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun cachedBytes(context: Context, url: String): ByteArray? = runCatching {
        val cache = loader(context).diskCache ?: return null
        cache.openSnapshot(url)?.use { snap -> cache.fileSystem.read(snap.data) { readByteArray() } }
    }.getOrNull()

    /** Fire-and-forget warm-up of thumbnails (disk + memory) before they scroll into view. */
    fun warm(context: Context, memes: List<MemeItem>) {
        if (com.example.engine.settings.MediaPrefs.dataSaver) return // Data Saver: no pre-loading
        val l = loader(context)
        memes.forEach { l.enqueue(thumbRequest(context, it)) }
    }
}
