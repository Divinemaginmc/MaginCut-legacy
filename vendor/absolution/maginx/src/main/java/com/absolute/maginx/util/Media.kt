package com.absolute.maginx.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object Media {

    /** Copies a picked photo, scaled to ≤ [maxSide] px, as JPEG into [outDir]. */
    fun importPhoto(ctx: Context, uri: Uri, outDir: File, maxSide: Int = 1280): File? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        saveBitmap(bmp, outDir, maxSide)
    }.getOrNull()

    fun saveBitmap(src: Bitmap, outDir: File, maxSide: Int = 1280): File? = runCatching {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        val f = File(outDir, "ph_${System.currentTimeMillis()}.jpg")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        f
    }.getOrNull()

    /** Small base64 JPEG for vision models. */
    fun base64Jpeg(path: String, maxSide: Int = 1024): String? = runCatching {
        val src = BitmapFactory.decodeFile(path) ?: return null
        val scale = minOf(1f, maxSide.toFloat() / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, bos)
        Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    fun displayName(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: "file_${System.currentTimeMillis()}"

    /** Copies any picked document into the Library folder. */
    fun importFile(ctx: Context, uri: Uri, outDir: File): File? = runCatching {
        val name = displayName(ctx, uri).replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val f = File(outDir, name)
        ctx.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(f).use { input.copyTo(it) } } ?: return null
        f
    }.getOrNull()

    private val textExt = listOf(
        "txt", "md", "csv", "json", "kt", "kts", "java", "js", "jsx", "ts", "tsx", "py", "html", "htm", "css", "xml", "log", "yaml", "yml",
        "gradle", "toml", "sql", "sh", "go", "rs", "c", "h", "cpp", "swift", "dart", "php", "rb", "properties", "ini", "env", "srt", "vtt"
    )

    /** Text content of a text-like file or a PDF (capped), or null for binaries / scanned PDFs. */
    fun readText(file: File, cap: Int = 24_000): String? {
        val ext = file.extension.lowercase()
        if (ext == "pdf" || (ext !in textExt && isPdf(file))) {
            return runCatching {
                if (file.length() > 40_000_000) return null
                com.absolute.maginx.plugins.PdfText.extract(file.readBytes(), cap).takeIf { it.isNotBlank() }
                    ?.let { "[PDF text]\n$it" } ?: "[This PDF has no selectable text: it is probably scanned images.]"
            }.getOrNull()
        }
        if (ext !in textExt) return null
        return runCatching { file.readText().take(cap) }.getOrNull()
    }

    fun isPdf(file: File): Boolean = runCatching {
        file.inputStream().use { val b = ByteArray(5); it.read(b) == 5 && String(b, Charsets.ISO_8859_1) == "%PDF-" }
    }.getOrDefault(false)

    fun isImage(path: String): Boolean = path.lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") || it.endsWith(".webp") }

    /** Saves into Pictures/MAGIN X. Returns true on success (Android 10+). */
    fun saveToGallery(ctx: Context, file: File): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < 29) return false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MAGIN X")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
        true
    }.getOrDefault(false)

    /** Saves text (an artifact from a reply) into Downloads/MAGIN X. Android 9 and older: shares it instead. */
    fun saveTextToDownloads(ctx: Context, name: String, text: String): Boolean = runCatching {
        val safe = name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "artifact.txt" }
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safe)
                put(MediaStore.Downloads.MIME_TYPE, if (safe.endsWith(".html")) "text/html" else "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MAGIN X")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: return false
            true
        } else {
            val f = File(File(ctx.filesDir, "library").apply { mkdirs() }, safe)
            f.writeText(text)
            share(ctx, f, "text/plain")
            true
        }
    }.getOrDefault(false)

    fun share(ctx: Context, file: File, mime: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun shareText(ctx: Context, text: String) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
