package com.absolute.magincut

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.absolute.magincut.timeline.StudioTemplate
import com.absolute.magincut.ui.EditorScreen
import com.absolute.magincut.ui.MaginCutTheme
import com.absolute.magincut.ui.StudioHomeScaffold

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaginCutApp()
        }
    }
}

@UnstableApi
@Composable
fun MaginCutApp(vm: EditorViewModel = viewModel()) {
    val context = LocalContext.current
    val tab by vm.tab.collectAsStateWithLifecycle()
    val projects by vm.projectSummaries.collectAsStateWithLifecycle()
    val currentProject by vm.currentProject.collectAsStateWithLifecycle()
    val clips by vm.clips.collectAsStateWithLifecycle()
    val overlays by vm.overlays.collectAsStateWithLifecycle()
    val selectedClipId by vm.selectedClipId.collectAsStateWithLifecycle()
    val selectedOverlayId by vm.selectedOverlayId.collectAsStateWithLifecycle()
    val activeSheet by vm.activeSheet.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val exportState by vm.export.collectAsStateWithLifecycle()
    val defaults by vm.defaults.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()

    var pendingTemplate by remember { mutableStateOf<StudioTemplate?>(null) }

    val newProjectPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(15)
    ) { uris ->
        val tpl = pendingTemplate
        pendingTemplate = null
        if (uris.isNotEmpty()) {
            if (tpl != null) vm.createFromTemplate(tpl, uris) else vm.createProjectWithMedia(uris)
        }
    }

    val photoReelPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) vm.createProjectWithMedia(uris, title = "Photo Reel")
    }

    val appendMediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(15)
    ) { uris ->
        if (uris.isNotEmpty()) vm.importMedia(uris)
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importBackgroundAudio(uri)
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) vm.exportToUri(uri)
    }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            vm.dismissMessage()
        }
    }

    val project = currentProject
    MaginCutTheme(darkEditor = project != null) {
        if (project == null) {
            StudioHomeScaffold(
                currentTab = tab,
                projects = projects,
                defaults = defaults,
                busy = busy,
                onSelectTab = vm::setTab,
                onStartNewVideoProject = {
                    pendingTemplate = null
                    newProjectPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onStartNewPhotoProject = {
                    photoReelPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onCreateEmptyProject = { vm.createProjectWithMedia(emptyList()) },
                onUseTemplate = { tpl ->
                    pendingTemplate = tpl
                    newProjectPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onOpenProject = vm::openProject,
                onRenameProject = vm::renameProject,
                onDuplicateProject = vm::duplicateProject,
                onDeleteProject = vm::deleteProject,
                onUpdateDefaults = { h, fps, ratio -> vm.updateDefaults(h, fps, ratio) },
                onClearCache = vm::clearTempCache
            )
        } else {
            BackHandler(enabled = true) {
                if (activeSheet != EditorToolSheet.NONE) {
                    vm.closeSheet()
                } else {
                    vm.closeProject()
                }
            }
            EditorScreen(
                project = project,
                clips = clips,
                overlays = overlays,
                selectedClipId = selectedClipId,
                selectedOverlayId = selectedOverlayId,
                activeSheet = activeSheet,
                busy = busy,
                canUndo = canUndo,
                canRedo = canRedo,
                exportState = exportState,
                onBack = vm::closeProject,
                onRenameProject = { newName -> vm.renameProject(project.id, newName) },
                onUndo = vm::undo,
                onRedo = vm::redo,
                onAddMedia = {
                    appendMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onPickAudio = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                onUpdateAudio = vm::updateAudioSettings,
                onRemoveAudio = vm::removeBackgroundAudio,
                onSelectClip = vm::selectClip,
                onSelectOverlay = vm::selectOverlay,
                onOpenSheet = vm::openSheet,
                onCloseSheet = vm::closeSheet,
                onSplit = vm::splitAtTimeline,
                onFreeze = vm::freezeFrameAtTimeline,
                onTrimClip = vm::trimClip,
                onSetSpeed = vm::setClipSpeed,
                onSetVolume = vm::setClipVolume,
                onSetTransform = vm::setClipTransform,
                onSetFilter = vm::setClipFilter,
                onSetAdjust = vm::setClipAdjust,
                onSetTransition = vm::setClipTransition,
                onDuplicateClip = vm::duplicateClip,
                onMoveClip = vm::moveClip,
                onReverseAllClips = vm::reverseClipsOrder,
                onDeleteClip = vm::deleteClip,
                onUpdateCanvas = vm::updateCanvasAndExportConfig,
                onSaveOverlay = vm::saveOverlay,
                onDeleteOverlay = vm::deleteOverlay,
                onExportGallery = vm::exportToGallery,
                onExportSaveAs = {
                    val safeName = project.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "MaginCut" }
                    saveAsLauncher.launch("$safeName.mp4")
                },
                onCancelExport = vm::cancelExport,
                onDismissExport = vm::dismissExport,
                onShareExported = { uri ->
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(share, "Share exported video"))
                }
            )
        }
    }
}
