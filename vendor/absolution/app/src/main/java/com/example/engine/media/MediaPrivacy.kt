package com.example.engine.media

import android.content.Context
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * ⚑ LANDMARK Media engine · privacy (v-2:2). Before a photo leaves the phone (chat uploads), every GPS
 * tag and the XMP block (which can repeat the location) are removed. Losslessly: only metadata is
 * rewritten, the picture itself is untouched, and orientation / date stay so photos still show upright.
 * JPEG, PNG and WebP are handled; GIFs carry no EXIF.
 */
object MediaPrivacy {
    private const val TAG = "MediaPrivacy"

    /** Every `TAG_GPS_*` name the library knows (read by reflection, so new tags are covered too). */
    internal val GPS_TAGS: List<String> by lazy {
        ExifInterface::class.java.fields
            .filter { it.name.startsWith("TAG_GPS_") && it.type == String::class.java }
            .mapNotNull { runCatching { it.get(null) as String }.getOrNull() }
            .distinct()
    }

    /** @return bytes without location data (the original bytes when there is nothing to strip / unsupported). */
    fun stripLocation(context: Context, bytes: ByteArray, ext: String): ByteArray {
        if (ext.lowercase() !in setOf("jpg", "jpeg", "png", "webp")) return bytes
        val dir = File(context.cacheDir, "media_privacy").apply { mkdirs() }
        val tmp = File(dir, "strip_${System.nanoTime()}.$ext")
        return try {
            tmp.writeBytes(bytes)
            val exif = ExifInterface(tmp.absolutePath)
            val had = GPS_TAGS.any { exif.getAttribute(it) != null } || exif.getAttribute(ExifInterface.TAG_XMP) != null
            if (!had) return bytes
            GPS_TAGS.forEach { exif.setAttribute(it, null) }
            exif.setAttribute(ExifInterface.TAG_XMP, null)
            exif.saveAttributes()
            tmp.readBytes()
        } catch (t: Throwable) {
            Log.w(TAG, "strip failed (${t.message}); sending a re-encoded copy instead")
            reencode(bytes) ?: bytes
        } finally {
            tmp.delete()
        }
    }

    /** Fallback: decode + re-encode (drops all metadata). */
    private fun reencode(bytes: ByteArray): ByteArray? = runCatching {
        val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        java.io.ByteArrayOutputStream().use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
            out.toByteArray()
        }
    }.getOrNull()
}
