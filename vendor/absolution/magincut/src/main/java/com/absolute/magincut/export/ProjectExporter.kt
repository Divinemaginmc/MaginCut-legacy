package com.absolute.magincut.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.data.ProjectEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ExportOutcome(
    val uri: Uri,
    val displayLabel: String,
    val fileSizeBytes: Long
)

/**
 * Full-project MP4 exporter using Jetpack Media3 Transformer.
 * Renders all sequential clips, images, speed curves, filters, color grading,
 * transitions, background music, and burned-in animated titles & stickers.
 */
@UnstableApi
class ProjectExporter(private val context: Context) {

    suspend fun exportToUri(
        project: ProjectEntity,
        clips: List<ClipEntity>,
        overlays: List<OverlayLayerEntity>,
        destination: Uri,
        progress: (Int?) -> Unit
    ): ExportOutcome {
        require(clips.isNotEmpty()) { "Add at least one clip before exporting." }
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val temp = File.createTempFile("magincut-render-", ".mp4", exportDir)
        var writingDestination = false
        try {
            val composition = ProjectCompositionFactory.build(
                project = project,
                clips = clips,
                overlays = overlays,
                includeBurnedOverlays = true,
                targetShortEdge = project.exportHeight.coerceIn(480, 1080)
            )
            render(composition, temp, progress)
            progress(null)
            val sizeBytes = withContext(Dispatchers.IO) { validateFile(temp) }

            writingDestination = true
            withContext(Dispatchers.IO) {
                val resolver = context.contentResolver
                temp.inputStream().use { input ->
                    val output = resolver.openOutputStream(destination, "wt")
                        ?: error("Could not open the destination file.")
                    output.use { out ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                        out.flush()
                    }
                }
            }
            return ExportOutcome(
                uri = destination,
                displayLabel = "Saved MP4 (${formatMb(sizeBytes)})",
                fileSizeBytes = sizeBytes
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val suffix = if (writingDestination) " Output file may be incomplete." else ""
            throw IllegalStateException((e.message ?: "Export failed.") + suffix, e)
        } finally {
            temp.delete()
        }
    }

    /** Zero-permission save into Movies/MaginCut on Android 10+ (API 29+) or app shareable file cache fallback. */
    suspend fun exportToGalleryOrShare(
        project: ProjectEntity,
        clips: List<ClipEntity>,
        overlays: List<OverlayLayerEntity>,
        progress: (Int?) -> Unit
    ): ExportOutcome {
        require(clips.isNotEmpty()) { "Add at least one clip before exporting." }
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "MaginCut" }
        val fileName = "${safeName}_${System.currentTimeMillis() / 1000}.mp4"
        val temp = File.createTempFile("magincut-render-", ".mp4", exportDir)

        try {
            val composition = ProjectCompositionFactory.build(
                project = project,
                clips = clips,
                overlays = overlays,
                includeBurnedOverlays = true,
                targetShortEdge = project.exportHeight.coerceIn(480, 1080)
            )
            render(composition, temp, progress)
            progress(null)
            val sizeBytes = withContext(Dispatchers.IO) { validateFile(temp) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = withContext(Dispatchers.IO) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MaginCut")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val inserted = resolver.insert(collection, values)
                        ?: error("Could not create video entry in Movies/MaginCut.")
                    try {
                        temp.inputStream().use { input ->
                            resolver.openOutputStream(inserted)?.use { out ->
                                input.copyTo(out, 128 * 1024)
                                out.flush()
                            } ?: error("Could not write video to gallery.")
                        }
                        values.clear()
                        values.put(MediaStore.Video.Media.IS_PENDING, 0)
                        resolver.update(inserted, values, null, null)
                        inserted
                    } catch (e: Exception) {
                        resolver.delete(inserted, null, null)
                        throw e
                    }
                }
                return ExportOutcome(
                    uri = uri,
                    displayLabel = "Saved to Movies/MaginCut ($fileName · ${formatMb(sizeBytes)})",
                    fileSizeBytes = sizeBytes
                )
            } else {
                val shareFile = File(exportDir, fileName)
                withContext(Dispatchers.IO) {
                    temp.copyTo(shareFile, overwrite = true)
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", shareFile)
                return ExportOutcome(
                    uri = uri,
                    displayLabel = "Rendered $fileName (${formatMb(sizeBytes)})",
                    fileSizeBytes = sizeBytes
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(e.message ?: "Export failed.", e)
        } finally {
            temp.delete()
        }
    }

    private suspend fun render(composition: Composition, output: File, progress: (Int?) -> Unit) =
        withContext(Dispatchers.Main.immediate) {
            var transformer: Transformer? = null
            try {
                coroutineScope {
                    suspendCancellableCoroutine<Unit> { continuation ->
                        var reporter: Job? = null
                        val listener = object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                reporter?.cancel()
                                if (continuation.isActive) continuation.resume(Unit)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException
                            ) {
                                reporter?.cancel()
                                if (continuation.isActive) continuation.resumeWithException(exportException)
                            }
                        }
                        val engine = Transformer.Builder(context)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .addListener(listener)
                            .build()
                        transformer = engine
                        reporter = launch {
                            val holder = ProgressHolder()
                            while (true) {
                                val state = engine.getProgress(holder)
                                progress(if (state == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress else null)
                                delay(220)
                            }
                        }
                        continuation.invokeOnCancellation { reporter.cancel() }
                        try {
                            engine.start(composition, output.absolutePath)
                        } catch (e: Exception) {
                            reporter.cancel()
                            if (continuation.isActive) continuation.resumeWithException(e)
                        }
                    }
                }
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    transformer?.cancel()
                }
            }
        }

    private fun validateFile(file: File): Long {
        require(file.isFile && file.length() > 0L) { "Export produced an empty file." }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var hasVideo = false
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)
                val dur = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                if (mime?.startsWith("video/") == true && dur > 0L) hasVideo = true
            }
            check(hasVideo) { "Export validation failed: no playable video track found." }
            return file.length()
        } finally {
            extractor.release()
        }
    }

    private fun formatMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.ROOT, "%.1f MB", mb)
    }
}
