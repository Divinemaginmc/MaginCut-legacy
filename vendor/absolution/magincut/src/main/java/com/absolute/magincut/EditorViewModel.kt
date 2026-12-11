package com.absolute.magincut

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.data.CutDatabase
import com.absolute.magincut.data.CutRepository
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.data.ProjectEntity
import com.absolute.magincut.data.TimelineSnapshot
import com.absolute.magincut.export.ExportOutcome
import com.absolute.magincut.export.ProjectExporter
import com.absolute.magincut.motion.MotionPreset
import com.absolute.magincut.motion.TitlePlacement
import com.absolute.magincut.timeline.AspectRatioPreset
import com.absolute.magincut.timeline.SourceRange
import com.absolute.magincut.timeline.StudioTemplate
import com.absolute.magincut.timeline.TransitionPreset
import com.absolute.magincut.timeline.buildTimelineSpans
import com.absolute.magincut.timeline.effectiveDurationUs
import com.absolute.magincut.timeline.hitAtTimelineUs
import com.absolute.magincut.timeline.totalTimelineDurationUs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class MainTab { EDIT, TEMPLATES, PROJECTS, ME }

enum class EditorToolSheet {
    NONE,
    AUDIO,
    TEXT,
    STICKER,
    FILTER,
    ADJUST,
    FORMAT,
    CANVAS,
    SPEED,
    TRIM,
    TRANSFORM,
    TRANSITION,
    VOLUME
}

data class ExportState(
    val running: Boolean = false,
    val progress: Int? = null,
    val outcome: ExportOutcome? = null,
    val error: String? = null
)

data class StudioDefaults(
    val exportHeight: Int = 1080,
    val exportFps: Int = 30,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_9_16
)

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val db = CutDatabase.get(application)
    private val repo = CutRepository(db)

    private val _tab = MutableStateFlow(MainTab.EDIT)
    val tab: StateFlow<MainTab> = _tab

    val projectSummaries = repo.projectSummaries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _projectId = MutableStateFlow<String?>(null)
    val projectId: StateFlow<String?> = _projectId

    val currentProject = _projectId.flatMapLatest { id ->
        if (id == null) flowOf(null) else repo.observeProject(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val clips = _projectId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repo.observeClips(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val overlays = _projectId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repo.observeOverlays(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId

    private val _selectedOverlayId = MutableStateFlow<String?>(null)
    val selectedOverlayId: StateFlow<String?> = _selectedOverlayId

    private val _activeSheet = MutableStateFlow(EditorToolSheet.NONE)
    val activeSheet: StateFlow<EditorToolSheet> = _activeSheet

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _export = MutableStateFlow(ExportState())
    val export: StateFlow<ExportState> = _export

    private val _defaults = MutableStateFlow(StudioDefaults())
    val defaults: StateFlow<StudioDefaults> = _defaults

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo

    private val undoStack = ArrayDeque<TimelineSnapshot>()
    private val redoStack = ArrayDeque<TimelineSnapshot>()
    private var exportJob: Job? = null

    fun setTab(tab: MainTab) {
        _tab.value = tab
    }

    fun dismissMessage() {
        _message.value = null
    }

    fun showMessage(msg: String) {
        _message.value = msg
    }

    fun updateDefaults(height: Int = _defaults.value.exportHeight, fps: Int = _defaults.value.exportFps, aspect: AspectRatioPreset = _defaults.value.aspectRatio) {
        _defaults.value = StudioDefaults(height, fps, aspect)
    }

    fun selectClip(id: String?) {
        _selectedClipId.value = id
        if (id != null) _selectedOverlayId.value = null
        if (id == null && _activeSheet.value in listOf(
                EditorToolSheet.SPEED, EditorToolSheet.TRIM, EditorToolSheet.TRANSFORM,
                EditorToolSheet.TRANSITION, EditorToolSheet.VOLUME
            )
        ) {
            _activeSheet.value = EditorToolSheet.NONE
        }
    }

    fun selectOverlay(id: String?) {
        _selectedOverlayId.value = id
        if (id != null) _selectedClipId.value = null
    }

    fun openSheet(sheet: EditorToolSheet) {
        _activeSheet.value = sheet
    }

    fun closeSheet() {
        _activeSheet.value = EditorToolSheet.NONE
    }

    fun openProject(id: String) {
        undoStack.clear()
        redoStack.clear()
        refreshHistoryFlags()
        _selectedClipId.value = null
        _selectedOverlayId.value = null
        _activeSheet.value = EditorToolSheet.NONE
        _projectId.value = id
    }

    fun closeProject() {
        _projectId.value = null
        _selectedClipId.value = null
        _selectedOverlayId.value = null
        _activeSheet.value = EditorToolSheet.NONE
        undoStack.clear()
        redoStack.clear()
        refreshHistoryFlags()
    }

    private fun uuid() = UUID.randomUUID().toString()

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = e.message ?: "Something went wrong. Please try again."
            }
        }
    }

    private suspend fun recordUndoPoint(projectId: String) {
        val snap = repo.captureSnapshot(projectId) ?: return
        if (undoStack.size >= 25) undoStack.removeFirst()
        undoStack.addLast(snap)
        redoStack.clear()
        refreshHistoryFlags()
    }

    private fun refreshHistoryFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun undo() = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val prev = undoStack.removeLastOrNull() ?: return@launchSafely
        repo.captureSnapshot(pid)?.let { current ->
            if (redoStack.size >= 25) redoStack.removeFirst()
            redoStack.addLast(current)
        }
        repo.restoreSnapshot(prev)
        refreshHistoryFlags()
    }

    fun redo() = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val next = redoStack.removeLastOrNull() ?: return@launchSafely
        repo.captureSnapshot(pid)?.let { current ->
            if (undoStack.size >= 25) undoStack.removeFirst()
            undoStack.addLast(current)
        }
        repo.restoreSnapshot(next)
        refreshHistoryFlags()
    }

    fun createProjectWithMedia(uris: List<Uri>, title: String = "Untitled project") {
        launchSafely {
            val d = _defaults.value
            val id = uuid()
            val project = ProjectEntity(
                id = id,
                name = title,
                updatedAt = System.currentTimeMillis(),
                aspectRatio = d.aspectRatio.id,
                exportHeight = d.exportHeight,
                exportFps = d.exportFps
            )
            repo.createProject(project)
            openProject(id)
            if (uris.isNotEmpty()) {
                importMediaInternal(id, uris, template = null)
            }
        }
    }

    fun createFromTemplate(template: StudioTemplate, uris: List<Uri>) {
        launchSafely {
            val d = _defaults.value
            val id = uuid()
            val project = ProjectEntity(
                id = id,
                name = template.title,
                updatedAt = System.currentTimeMillis(),
                aspectRatio = template.aspectRatio.id,
                exportHeight = d.exportHeight,
                exportFps = d.exportFps,
                templateName = template.id
            )
            val intro = OverlayLayerEntity(
                id = uuid(),
                projectId = id,
                kind = "TEXT",
                text = template.introTitle,
                preset = template.introPreset,
                placement = TitlePlacement.CENTER.name,
                colorHex = 0xFFFFFFFFL,
                bgColorHex = 0x77000000L,
                scale = 1.0f,
                startUs = 200_000L,
                endUs = 2_800_000L,
                zIndex = 0
            )
            repo.createProject(project, intro)
            openProject(id)
            if (uris.isNotEmpty()) {
                importMediaInternal(id, uris, template = template)
            }
        }
    }

    fun renameProject(projectId: String, name: String) = launchSafely {
        val cleaned = name.trim().take(60)
        require(cleaned.isNotEmpty()) { "Enter a project name." }
        val current = repo.getProject(projectId) ?: return@launchSafely
        repo.updateProject(current.copy(name = cleaned))
    }

    fun duplicateProject(projectId: String) = launchSafely {
        repo.duplicateProject(projectId)
        _message.value = "Project duplicated."
    }

    fun deleteProject(projectId: String) = launchSafely {
        repo.deleteProject(projectId)
        if (_projectId.value == projectId) closeProject()
    }

    fun importMedia(uris: List<Uri>) {
        val pid = _projectId.value ?: return
        if (uris.isEmpty() || _busy.value) return
        launchSafely {
            importMediaInternal(pid, uris, template = null)
        }
    }

    private suspend fun importMediaInternal(projectId: String, uris: List<Uri>, template: StudioTemplate?) {
        if (_busy.value) return
        _busy.value = true
        try {
            recordUndoPoint(projectId)
            val existingCount = repo.getClips(projectId).size
            val importedClips = mutableListOf<ClipEntity>()
            val failures = mutableListOf<String>()

            for ((idx, uri) in uris.distinct().withIndex()) {
                try {
                    val clip = withContext(Dispatchers.IO) {
                        readMediaClip(uri, projectId, existingCount + idx, template)
                    }
                    importedClips += clip
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += e.message ?: "Unsupported media"
                }
            }

            if (importedClips.isNotEmpty()) {
                repo.appendClips(projectId, importedClips)
                if (_selectedClipId.value == null) {
                    _selectedClipId.value = importedClips.first().id
                }
            }
            if (failures.isNotEmpty()) {
                _message.value = "Imported ${importedClips.size}. ${failures.size} skipped: ${failures.first()}"
            }
        } finally {
            _busy.value = false
        }
    }

    private fun resolveDurableUri(uri: Uri, prefix: String): String {
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        return try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            uri.toString()
        } catch (_: SecurityException) {
            // Photo Picker on some OS builds denies persistable grants; cache a local durable copy cleanly.
            val dir = File(app.filesDir, "project_media").apply { mkdirs() }
            val ext = resolver.getType(uri)?.substringAfterLast('/')?.take(6)?.replace(Regex("[^a-zA-Z0-9]"), "") ?: "bin"
            val dest = File(dir, "${prefix}_${UUID.randomUUID()}.$ext")
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out, 128 * 1024)
                    out.flush()
                }
            } ?: error("Could not read selected file.")
            Uri.fromFile(dest).toString()
        }
    }

    private fun displayNameForUri(uri: Uri, fallback: String): String {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun readMediaClip(
        uri: Uri,
        projectId: String,
        posIndex: Int,
        template: StudioTemplate?
    ): ClipEntity {
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val name = displayNameForUri(uri, "Media")
        val isImage = mime.startsWith("image/")
        val durableUri = resolveDurableUri(uri, if (isImage) "img" else "vid")

        val transIn = if (template != null && posIndex > 0) template.transition.id else TransitionPreset.NONE.id
        val filterId = template?.filter?.id ?: "NONE"
        val speed = template?.defaultSpeed ?: 1.0f

        if (isImage) {
            val defaultDurUs = 3_500_000L
            return ClipEntity(
                id = uuid(),
                projectId = projectId,
                uri = durableUri,
                name = name,
                mediaType = "IMAGE",
                sourceDurationUs = 60_000_000L,
                inUs = 0L,
                outUs = defaultDurUs,
                position = posIndex,
                speed = 1.0f,
                filterPreset = filterId,
                transitionIn = transIn
            )
        }

        val retriever = MediaMetadataRetriever()
        val durationMs = try {
            retriever.setDataSource(app, Uri.parse(durableUri))
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            require(hasVideo && duration != null && duration > 0L) {
                "$name has no readable video track."
            }
            duration
        } finally {
            retriever.release()
        }

        val durUs = durationMs * 1000L
        return ClipEntity(
            id = uuid(),
            projectId = projectId,
            uri = durableUri,
            name = name,
            mediaType = "VIDEO",
            sourceDurationUs = durUs,
            inUs = 0L,
            outUs = durUs,
            position = posIndex,
            speed = speed,
            filterPreset = filterId,
            transitionIn = transIn
        )
    }

    fun importBackgroundAudio(uri: Uri) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val project = repo.getProject(pid) ?: return@launchSafely
        _busy.value = true
        try {
            val (durableUri, name, durationUs) = withContext(Dispatchers.IO) {
                val n = displayNameForUri(uri, "Music track")
                val u = resolveDurableUri(uri, "aud")
                val r = MediaMetadataRetriever()
                val durMs = try {
                    r.setDataSource(getApplication(), Uri.parse(u))
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } finally {
                    r.release()
                }
                require(durMs > 100L) { "$n is too short or unreadable." }
                Triple(u, n, durMs * 1000L)
            }
            recordUndoPoint(pid)
            repo.updateProject(
                project.copy(
                    bgAudioUri = durableUri,
                    bgAudioName = name,
                    bgAudioDurationUs = durationUs
                )
            )
        } finally {
            _busy.value = false
        }
    }

    fun updateAudioSettings(
        bgVolume: Float? = null,
        bgLoop: Boolean? = null,
        bgFadeIn: Boolean? = null,
        bgFadeOut: Boolean? = null,
        muteVideoAudio: Boolean? = null
    ) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val project = repo.getProject(pid) ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateProject(
            project.copy(
                bgAudioVolume = bgVolume ?: project.bgAudioVolume,
                bgAudioLoop = bgLoop ?: project.bgAudioLoop,
                bgAudioFadeIn = bgFadeIn ?: project.bgAudioFadeIn,
                bgAudioFadeOut = bgFadeOut ?: project.bgAudioFadeOut,
                muteVideoAudio = muteVideoAudio ?: project.muteVideoAudio
            )
        )
    }

    fun removeBackgroundAudio() = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val project = repo.getProject(pid) ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateProject(
            project.copy(bgAudioUri = null, bgAudioName = null, bgAudioDurationUs = 0L)
        )
    }

    fun splitAtTimeline(playheadUs: Long) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val list = repo.getClips(pid)
        val spans = buildTimelineSpans(list)
        val hit = hitAtTimelineUs(spans, playheadUs) ?: return@launchSafely
        val clip = hit.clip
        val range = SourceRange(clip.inUs, clip.outUs)
        val cutDelta = ((hit.sourceOffsetUs / 1000L) * 1000L)
        require(cutDelta >= 150_000L && range.durationUs - cutDelta >= 150_000L) {
            "Move the playhead inside the clip (at least 0.15s from edges) to split."
        }
        val (left, _) = range.splitAt(cutDelta)
        recordUndoPoint(pid)
        val rightId = uuid()
        repo.splitClip(clip.id, left.outUs, rightId)
        _selectedClipId.value = rightId
    }

    fun freezeFrameAtTimeline(playheadUs: Long) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val list = repo.getClips(pid)
        val spans = buildTimelineSpans(list)
        val hit = hitAtTimelineUs(spans, playheadUs) ?: return@launchSafely
        val clip = hit.clip
        _busy.value = true
        try {
            val freezeFile = withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val dir = File(app.filesDir, "project_media").apply { mkdirs() }
                val out = File(dir, "freeze_${UUID.randomUUID()}.png")
                if (clip.mediaType == "IMAGE") {
                    app.contentResolver.openInputStream(Uri.parse(clip.uri))?.use { inp ->
                        FileOutputStream(out).use { fos -> inp.copyTo(fos) }
                    } ?: error("Could not read image frame.")
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(app, Uri.parse(clip.uri))
                        val targetUs = (clip.inUs + hit.sourceOffsetUs).coerceIn(0L, clip.sourceDurationUs)
                        val bmp = retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST)
                            ?: retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: error("Could not extract frame at playhead.")
                        FileOutputStream(out).use { fos ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                        }
                        bmp.recycle()
                    } finally {
                        retriever.release()
                    }
                }
                out
            }

            recordUndoPoint(pid)
            val newId = uuid()
            val freezeClip = ClipEntity(
                id = newId,
                projectId = pid,
                uri = Uri.fromFile(freezeFile).toString(),
                name = "Freeze (${clip.name.take(12)})",
                mediaType = "IMAGE",
                sourceDurationUs = 60_000_000L,
                inUs = 0L,
                outUs = 3_000_000L,
                position = clip.position + 1,
                filterPreset = clip.filterPreset,
                brightness = clip.brightness,
                contrast = clip.contrast,
                saturation = clip.saturation,
                warmth = clip.warmth
            )
            repo.insertClipAfter(clip.id, freezeClip)
            _selectedClipId.value = newId
            _message.value = "Inserted 3.0s Freeze Frame."
        } finally {
            _busy.value = false
        }
    }

    fun trimClip(clipId: String, newInUs: Long, newOutUs: Long) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
        val maxUs = clip.sourceDurationUs.coerceAtLeast(1_000_000L)
        val clampedIn = newInUs.coerceIn(0L, maxUs - 300_000L)
        val clampedOut = newOutUs.coerceIn(clampedIn + 300_000L, maxUs)
        recordUndoPoint(pid)
        repo.updateClip(clip.copy(inUs = clampedIn, outUs = clampedOut))
    }

    fun setClipSpeed(clipId: String, speed: Float) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateClip(clip.copy(speed = speed.coerceIn(0.25f, 4.0f)))
    }

    fun setClipVolume(clipId: String, volume: Float, muted: Boolean) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateClip(clip.copy(volume = volume.coerceIn(0f, 2.0f), muted = muted))
    }

    fun setClipTransform(
        clipId: String,
        rotationDegrees: Float,
        flipHorizontal: Boolean,
        flipVertical: Boolean,
        zoomScale: Float
    ) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateClip(
            clip.copy(
                rotationDegrees = ((rotationDegrees % 360f) + 360f) % 360f,
                flipHorizontal = flipHorizontal,
                flipVertical = flipVertical,
                zoomScale = zoomScale.coerceIn(1.0f, 2.5f)
            )
        )
    }

    fun setClipFilter(clipId: String?, filterId: String, applyToAll: Boolean) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        if (applyToAll || clipId == null) {
            repo.applyFilterToAllClips(pid, filterId)
        } else {
            val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
            repo.updateClip(clip.copy(filterPreset = filterId))
        }
    }

    fun setClipAdjust(
        clipId: String?,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        warmth: Float,
        applyToAll: Boolean
    ) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        if (applyToAll || clipId == null) {
            repo.applyAdjustToAllClips(pid, brightness, contrast, saturation, warmth)
        } else {
            val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
            repo.updateClip(
                clip.copy(
                    brightness = brightness.coerceIn(-0.5f, 0.5f),
                    contrast = contrast.coerceIn(-0.5f, 0.5f),
                    saturation = saturation.coerceIn(-1.0f, 1.0f),
                    warmth = warmth.coerceIn(-0.5f, 0.5f)
                )
            )
        }
    }

    fun setClipTransition(clipId: String, transitionId: String, durationUs: Long) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val clip = repo.getClips(pid).firstOrNull { it.id == clipId } ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateClip(
            clip.copy(
                transitionIn = transitionId,
                transitionDurationUs = durationUs.coerceIn(200_000L, 1_500_000L)
            )
        )
    }

    fun duplicateClip(clipId: String) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        val newId = uuid()
        repo.duplicateClip(clipId, newId)
        _selectedClipId.value = newId
    }

    fun moveClip(clipId: String, delta: Int) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        repo.moveClip(pid, clipId, delta)
    }

    fun reverseClipsOrder() = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        repo.reverseClipOrder(pid)
    }

    fun deleteClip(clipId: String) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        repo.deleteClip(clipId)
        if (_selectedClipId.value == clipId) _selectedClipId.value = null
    }

    fun updateCanvasAndExportConfig(
        aspectRatio: AspectRatioPreset? = null,
        canvasMode: String? = null,
        canvasColorHex: Long? = null,
        exportHeight: Int? = null,
        exportFps: Int? = null
    ) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val project = repo.getProject(pid) ?: return@launchSafely
        recordUndoPoint(pid)
        repo.updateProject(
            project.copy(
                aspectRatio = aspectRatio?.id ?: project.aspectRatio,
                canvasMode = canvasMode ?: project.canvasMode,
                canvasColorHex = canvasColorHex ?: project.canvasColorHex,
                exportHeight = exportHeight ?: project.exportHeight,
                exportFps = exportFps ?: project.exportFps
            )
        )
    }

    fun saveOverlay(
        layerId: String?,
        kind: String,
        text: String,
        preset: MotionPreset,
        placement: TitlePlacement,
        colorHex: Long,
        bgColorHex: Long,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        startUs: Long,
        endUs: Long
    ) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        val totalUs = totalTimelineDurationUs(repo.getClips(pid)).coerceAtLeast(1_000_000L)
        val cleaned = text.trim()
        require(cleaned.isNotEmpty() && cleaned.length <= 160) { "Enter up to 160 characters." }

        val clampedStart = startUs.coerceIn(0L, totalUs - 200_000L)
        val clampedEnd = endUs.coerceIn(clampedStart + 300_000L, totalUs)
        recordUndoPoint(pid)
        val currentLayers = repo.getOverlays(pid)
        val id = layerId ?: uuid()
        val existing = currentLayers.firstOrNull { it.id == layerId }
        val zIndex = existing?.zIndex ?: ((currentLayers.maxOfOrNull { it.zIndex } ?: -1) + 1)
        val entity = OverlayLayerEntity(
            id = id,
            projectId = pid,
            kind = kind,
            text = cleaned,
            preset = preset.name,
            placement = placement.name,
            offsetX = offsetX.coerceIn(-0.4f, 0.4f),
            offsetY = offsetY.coerceIn(-0.4f, 0.4f),
            colorHex = colorHex,
            bgColorHex = bgColorHex,
            scale = scale.coerceIn(0.6f, 2.2f),
            startUs = clampedStart,
            endUs = clampedEnd,
            zIndex = zIndex
        )
        repo.saveOverlay(entity)
        _selectedOverlayId.value = id
    }

    fun deleteOverlay(layerId: String) = launchSafely {
        val pid = _projectId.value ?: return@launchSafely
        recordUndoPoint(pid)
        repo.deleteOverlay(pid, layerId)
        if (_selectedOverlayId.value == layerId) _selectedOverlayId.value = null
    }

    fun exportToGallery() {
        val pid = _projectId.value ?: return
        if (_export.value.running || _busy.value) return
        _export.value = ExportState(running = true, progress = 0)
        exportJob = viewModelScope.launch {
            try {
                val project = repo.getProject(pid) ?: error("Project missing.")
                val list = repo.getClips(pid)
                val layers = repo.getOverlays(pid)
                val outcome = ProjectExporter(getApplication()).exportToGalleryOrShare(project, list, layers) { p ->
                    _export.value = ExportState(running = true, progress = p)
                }
                _export.value = ExportState(running = false, outcome = outcome)
            } catch (e: CancellationException) {
                _export.value = ExportState(running = false, error = "Export cancelled.")
                throw e
            } catch (e: Exception) {
                _export.value = ExportState(running = false, error = e.message ?: "Export failed.")
            }
        }
    }

    fun exportToUri(destination: Uri) {
        val pid = _projectId.value ?: return
        if (_export.value.running || _busy.value) return
        _export.value = ExportState(running = true, progress = 0)
        exportJob = viewModelScope.launch {
            try {
                val project = repo.getProject(pid) ?: error("Project missing.")
                val list = repo.getClips(pid)
                val layers = repo.getOverlays(pid)
                val outcome = ProjectExporter(getApplication()).exportToUri(project, list, layers, destination) { p ->
                    _export.value = ExportState(running = true, progress = p)
                }
                _export.value = ExportState(running = false, outcome = outcome)
            } catch (e: CancellationException) {
                _export.value = ExportState(running = false, error = "Export cancelled.")
                throw e
            } catch (e: Exception) {
                _export.value = ExportState(running = false, error = e.message ?: "Export failed.")
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    fun dismissExport() {
        if (!_export.value.running) _export.value = ExportState()
    }

    fun clearTempCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val cache = getApplication<Application>().cacheDir
            File(cache, "exports").deleteRecursively()
            File(cache, "freeze_frames").deleteRecursively()
            _message.value = "Cleared temporary export cache."
        }
    }
}
