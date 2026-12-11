package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

object BitmapStudioUtils {

    /**
     * Compresses an incoming local/content URI image into internal app storage as WebP
     * so shared/picked pins boot 100% offline with compact disk footprint.
     */
    suspend fun compressImageToVaultWebP(
        context: Context,
        sourceUri: String,
        maxDimension: Int = 1440,
        quality: Int = 84
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(sourceUri)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth.coerceAtLeast(1)
            val origH = boundsOpts.outHeight.coerceAtLeast(1)
            var sampleSize = 1
            while ((origW / sampleSize) > maxDimension * 2 || (origH / sampleSize) > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@withContext null

            val scaled = if (decoded.width > maxDimension || decoded.height > maxDimension) {
                val ratio = min(maxDimension.toFloat() / decoded.width, maxDimension.toFloat() / decoded.height)
                val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val mediaDir = File(context.filesDir, "vault_media").apply { mkdirs() }
            val outFile = File(mediaDir, "pin_${UUID.randomUUID()}.webp")
            FileOutputStream(outFile).use { fos ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                scaled.compress(format, quality.coerceIn(50, 95), fos)
            }
            scaled.recycle()
            Uri.fromFile(outFile).toString()
        }.getOrNull()
    }

    /**
     * Loads a Bitmap safely from content://, file://, or http(s):// at modest dimensions
     * for on-device palette quantization & Sobel edge-detection.
     */
    suspend fun loadBitmapForAnalysis(
        context: Context,
        mediaUrl: String,
        maxDimension: Int = 720
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap: Bitmap? = when {
                mediaUrl.startsWith("http://", ignoreCase = true) ||
                    mediaUrl.startsWith("https://", ignoreCase = true) -> {
                    val conn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6000
                        readTimeout = 6000
                        instanceFollowRedirects = true
                    }
                    try {
                        conn.inputStream.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
                else -> {
                    val uri = Uri.parse(mediaUrl)
                    val path = if (uri.scheme == "file") uri.path else null
                    if (path != null && File(path).exists()) {
                        BitmapFactory.decodeFile(path)
                    } else {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    }
                }
            }
            val bmp = rawBitmap ?: return@withContext null
            if (bmp.width <= maxDimension && bmp.height <= maxDimension) {
                bmp
            } else {
                val ratio = min(maxDimension.toFloat() / bmp.width, maxDimension.toFloat() / bmp.height)
                val w = (bmp.width * ratio).toInt().coerceAtLeast(1)
                val h = (bmp.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bmp, w, h, true).also {
                    if (it !== bmp) bmp.recycle()
                }
            }
        }.getOrNull()
    }

    /**
     * Extracts 5 distinct dominant hex color swatches (e.g., "#00E5FF") locally via RGB binning.
     */
    suspend fun extractPaletteHexColors(
        context: Context,
        mediaUrl: String
    ): List<String> = withContext(Dispatchers.Default) {
        val bmp = loadBitmapForAnalysis(context, mediaUrl, maxDimension = 96) ?: return@withContext emptyList()
        try {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)

            // Quantize into 16x16x16 buckets while ignoring near-transparent pixels
            val bucketCounts = HashMap<Int, Int>()
            val bucketR = HashMap<Int, Long>()
            val bucketG = HashMap<Int, Long>()
            val bucketB = HashMap<Int, Long>()

            for (c in pixels) {
                val a = AndroidColor.alpha(c)
                if (a < 160) continue
                val r = AndroidColor.red(c)
                val g = AndroidColor.green(c)
                val b = AndroidColor.blue(c)
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                bucketCounts[key] = (bucketCounts[key] ?: 0) + 1
                bucketR[key] = (bucketR[key] ?: 0L) + r
                bucketG[key] = (bucketG[key] ?: 0L) + g
                bucketB[key] = (bucketB[key] ?: 0L) + b
            }

            val sortedBuckets = bucketCounts.entries.sortedByDescending { it.value }
            val chosen = mutableListOf<Triple<Int, Int, Int>>()

            for ((key, count) in sortedBuckets) {
                val avgR = ((bucketR[key] ?: 0L) / count).toInt()
                val avgG = ((bucketG[key] ?: 0L) / count).toInt()
                val avgB = ((bucketB[key] ?: 0L) / count).toInt()
                val isTooSimilar = chosen.any { (cr, cg, cb) ->
                    abs(cr - avgR) + abs(cg - avgG) + abs(cb - avgB) < 75
                }
                if (!isTooSimilar) {
                    chosen += Triple(avgR, avgG, avgB)
                    if (chosen.size == 5) break
                }
            }

            if (chosen.size < 5) {
                for ((key, count) in sortedBuckets) {
                    val avgR = ((bucketR[key] ?: 0L) / count).toInt()
                    val avgG = ((bucketG[key] ?: 0L) / count).toInt()
                    val avgB = ((bucketB[key] ?: 0L) / count).toInt()
                    val rgb = Triple(avgR, avgG, avgB)
                    if (!chosen.contains(rgb)) {
                        chosen += rgb
                        if (chosen.size == 5) break
                    }
                }
            }

            chosen.map { (r, g, b) -> String.format("#%02X%02X%02X", r, g, b) }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Runs a clean 3x3 Sobel edge-detection convolution locally on CPU to reveal lineart structure
     * on white ink-paper contrast for artist study.
     */
    suspend fun generateSobelLineartBitmap(source: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width.coerceAtLeast(3)
        val h = source.height.coerceAtLeast(3)
        val input = IntArray(w * h)
        source.getPixels(input, 0, w, 0, 0, w, h)

        val luma = IntArray(w * h)
        for (i in input.indices) {
            val c = input[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = (r * 299 + g * 587 + b * 114) / 1000
        }

        val output = IntArray(w * h)
        for (y in 1 until h - 1) {
            val rowOffset = y * w
            for (x in 1 until w - 1) {
                val tl = luma[(y - 1) * w + (x - 1)]
                val tc = luma[(y - 1) * w + x]
                val tr = luma[(y - 1) * w + (x + 1)]
                val ml = luma[rowOffset + (x - 1)]
                val mr = luma[rowOffset + (x + 1)]
                val bl = luma[(y + 1) * w + (x - 1)]
                val bc = luma[(y + 1) * w + x]
                val br = luma[(y + 1) * w + (x + 1)]

                val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
                val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
                val mag = sqrt((gx * gx + gy * gy).toFloat()).toInt().coerceIn(0, 255)
                // Dark lineart on obsidian-cyan blueprint paper or crisp ink-on-light contrast
                val ink = (255 - (mag * 1.35f).toInt()).coerceIn(0, 255)
                output[rowOffset + x] = AndroidColor.argb(255, ink, ink, ink)
            }
        }
        Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Converts small local images into base64 data URIs for standalone single-file HTML capsule export.
     */
    fun encodeThumbnailDataUri(context: Context, uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) return uriString
        return runCatching {
            val uri = Uri.parse(uriString)
            val path = if (uri.scheme == "file") uri.path else null
            val bmp = if (path != null && File(path).exists()) {
                BitmapFactory.decodeFile(path)
            } else {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } ?: return null
            val maxDim = 360
            val ratio = min(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height).coerceAtMost(1f)
            val resized = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== bmp) bmp.recycle() }
            } else bmp

            val baos = ByteArrayOutputStream()
            val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            resized.compress(fmt, 70, baos)
            resized.recycle()
            "data:image/webp;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    /**
     * Converts a local file:// or content:// avatar image into an ultra-compact ~72px JPEG data URI
     * so Photo Picker avatars sync smoothly over MQTT global presence & human chat payloads.
     */
    fun encodeCompactAvatarDataUri(context: Context, uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        if (uriString.startsWith("http://", ignoreCase = true) ||
            uriString.startsWith("https://", ignoreCase = true) ||
            uriString.startsWith("data:image/", ignoreCase = true)
        ) {
            return uriString
        }
        return runCatching {
            val uri = Uri.parse(uriString)
            val path = if (uri.scheme == "file") uri.path else null
            val targetMax = 72
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (path != null && File(path).exists()) {
                BitmapFactory.decodeFile(path, boundsOpts)
            } else {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            }
            val origW = boundsOpts.outWidth.coerceAtLeast(1)
            val origH = boundsOpts.outHeight.coerceAtLeast(1)
            var sampleSize = 1
            while ((origW / sampleSize) > targetMax * 2 || (origH / sampleSize) > targetMax * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = if (path != null && File(path).exists()) {
                BitmapFactory.decodeFile(path, decodeOpts)
            } else {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            } ?: return null

            val ratio = min(targetMax.toFloat() / bmp.width, targetMax.toFloat() / bmp.height).coerceAtMost(1f)
            val resized = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== bmp) bmp.recycle() }
            } else {
                bmp
            }

            val baos = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, 68, baos)
            resized.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    /**
     * Safely decodes base64 `data:image/...;base64,...` URIs for Compose Image rendering.
     */
    fun decodeDataImageUri(dataUri: String?): Bitmap? {
        if (dataUri.isNullOrBlank() || !dataUri.startsWith("data:image", ignoreCase = true)) return null
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx < 0 || commaIdx + 1 >= dataUri.length) return null
        return runCatching {
            val encoded = dataUri.substring(commaIdx + 1)
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
}
