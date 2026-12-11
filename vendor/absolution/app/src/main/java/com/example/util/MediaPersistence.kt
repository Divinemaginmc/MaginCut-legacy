package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.MemoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Keeps memory media readable after the picker grant expires.
 *
 * Why previews used to disappear: a URI from the system photo/video picker
 * (`content://media/picker/...`) only works until the app process dies. A memory stored with that
 * URI looked fine right after saving, but after an edit, a move or an app restart the image or video
 * could no longer be read and the preview went blank.
 */
object MediaPersistence {

    /** Videos bigger than this aren't copied; we rely on the persistable grant instead. */
    private const val MAX_VIDEO_COPY_BYTES = 400L * 1024L * 1024L

    /**
     * Returns a URI that stays readable: either the original `content://` URI with a persistable
     * read grant, or a `file://` copy in the app's private `vault_media` folder.
     * Non-content URIs (file://, http(s)://, android.resource://) are returned unchanged.
     */
    suspend fun persist(context: Context, rawUri: String, isVideo: Boolean): String = withContext(Dispatchers.IO) {
        if (!rawUri.startsWith("content://", ignoreCase = true)) return@withContext rawUri
        val uri = Uri.parse(rawUri)

        // 1) Copy into private storage. This always survives restarts, edits and moves.
        val size = querySize(context, uri)
        val canCopy = !isVideo || size in 1..MAX_VIDEO_COPY_BYTES
        if (canCopy) {
            copyToVault(context, uri, isVideo)?.let { return@withContext it }
        }

        // 2) Fall back to a persistable read grant on the original URI (works for the photo picker
        //    and for documents from ACTION_OPEN_DOCUMENT).
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        rawUri
    }

    private fun querySize(context: Context, uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    private fun copyToVault(context: Context, uri: Uri, isVideo: Boolean): String? = runCatching {
        val mime = context.contentResolver.getType(uri).orEmpty()
        val ext = when {
            mime.contains("mp4") -> "mp4"
            mime.contains("webm") -> "webm"
            mime.contains("3gp") -> "3gp"
            mime.contains("quicktime") -> "mov"
            mime.contains("png") -> "png"
            mime.contains("gif") -> "gif"
            mime.contains("webp") -> "webp"
            isVideo -> "mp4"
            else -> "jpg"
        }
        val dir = File(context.filesDir, "vault_media").apply { mkdirs() }
        val out = File(dir, "${if (isVideo) "clip" else "pin"}_${UUID.randomUUID()}.$ext")
        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(out).use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
        } ?: return@runCatching null
        if (copied <= 0L) {
            out.delete()
            null
        } else {
            Uri.fromFile(out).toString()
        }
    }.getOrNull()

    /**
     * Repairs bundled sample-image URIs. They were written as `android.resource://com.example/...`,
     * but the installed package is `com.absolute.magin`, so Coil could never resolve them.
     */
    fun repairResourceUri(uri: String?, packageName: String?): String? {
        if (uri == null || packageName.isNullOrBlank()) return uri
        val badPrefix = "android.resource://com.example/"
        return if (packageName != "com.example" && uri.startsWith(badPrefix)) {
            "android.resource://$packageName/" + uri.removePrefix(badPrefix)
        } else {
            uri
        }
    }

    fun repair(item: MemoryItem, packageName: String?): MemoryItem {
        val fixed = repairResourceUri(item.photoUri, packageName)
        return if (fixed == item.photoUri) item else item.copy(photoUri = fixed)
    }
}
