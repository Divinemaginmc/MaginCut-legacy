package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.net.http.SslError
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.MediaController
import android.media.MediaMetadataRetriever
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import coil.request.ImageRequest
import com.example.model.AppSettings
import com.example.model.ElementMood
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.SharedList
import com.example.model.YouTubeUtils
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.YtAmber
import com.example.ui.theme.YtRed
import com.example.ui.theme.fontFamilyForPreset
import com.example.util.BitmapStudioUtils
import com.example.util.MaginMusicEngine
import com.example.util.TimeUtils
import com.example.util.WebNavigationDecision
import com.example.util.WebSearchUtils
import com.example.util.WebViewSafety
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen Pinterest-inspired Pin Detail Preview matching the user's reference:
 * Overlaid circular `<` back arrow & visual search icon, tall rounded hero visual
 * that immediately auto-plays local videos or embedded YouTube videos,
 * metadata + creator row with Share, `...`, bold `#E60023` Save pill,
 * expandable `v` note chevron, and "More to explore" 2-column grid below.
 */
@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PinterestPinDetailDialog(
    item: MemoryItem,
    allMemories: List<MemoryItem>,
    creatorName: String,
    creatorAvatarUri: String?,
    settings: AppSettings,
    onSelectRelated: (MemoryItem) -> Unit,
    onOpenComplexSettings: (MemoryItem) -> Unit,
    onToggleArchive: (MemoryItem) -> Unit,
    onOpenReminderPicker: (MemoryItem) -> Unit,
    onOpenYouTube: ((String) -> Unit)? = null,
    onAddTimestampPin: ((MemoryItem, String) -> Unit)? = null,
    onShowToast: ((String) -> Unit)? = null,
    spaces: List<SharedList> = emptyList(),
    onAssignToBoard: (MemoryItem, SharedList) -> Unit = { _, _ -> },
    onUpdateElementAndShadow: (MemoryItem, ElementMood?, Boolean) -> Unit = { _, _, _ -> },
    onMinimizeToMiniPlayer: ((MemoryItem) -> Unit)? = null,
    boardQueue: List<MemoryItem> = emptyList(),
    boardQueueIndex: Int = 0,
    onAdvanceBoardQueue: (Int) -> Unit = {},
    onSetAsProfileAvatar: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val activeFont = remember(settings.fontStylePreset) { fontFamilyForPreset(settings.fontStylePreset) }
    val scaleAnim = remember(item.id) { Animatable(if (settings.reducedMotion) 1f else 0.96f) }
    val alphaAnim = remember(item.id) { Animatable(if (settings.reducedMotion) 1f else 0f) }

    val ytVideoId = remember(item.youtubeUrl) { YouTubeUtils.extractVideoId(item.youtubeUrl) }
    val ytThumb = remember(item.youtubeUrl) { YouTubeUtils.getThumbnailUrl(item.youtubeUrl) }
    val hasPlayableMedia = !item.videoUri.isNullOrBlank() || ytVideoId != null

    DisposableEffect(item.id, hasPlayableMedia) {
        if (hasPlayableMedia) {
            MaginMusicEngine.pauseForMedia(scope)
        }
        onDispose {
            if (hasPlayableMedia) {
                MaginMusicEngine.resumeAfterMedia()
            }
        }
    }

    LaunchedEffect(item.id, settings.reducedMotion) {
        if (!settings.reducedMotion) {
            launch {
                // Critically-damped spring: settles quickly without the wobble that read as "stiff".
                scaleAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.92f,
                        stiffness = 420f
                    )
                )
            }
            launch {
                alphaAnim.animateTo(1f, tween(durationMillis = 220, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            }
        }
    }

    BackHandler(onBack = onDismiss)

    val relatedPins = remember(item.id, allMemories) {
        allMemories.filter { it.id != item.id }.take(8)
    }
    val leftRelated = remember(relatedPins) { relatedPins.filterIndexed { i, _ -> i % 2 == 0 } }
    val rightRelated = remember(relatedPins) { relatedPins.filterIndexed { i, _ -> i % 2 == 1 } }
    val isArchived = item.statusEnum == MemoryStatus.COMPLETED
    var expandNotes by remember(item.id) { mutableStateOf(false) }
    var customWebFullscreenView by remember(item.id) { mutableStateOf<View?>(null) }
    var customWebFullscreenCallback by remember(item.id) { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var isLocalVideoFullscreen by remember(item.id) { mutableStateOf(false) }
    var isYouTubeInlineFullscreen by remember(item.id) { mutableStateOf(false) }
    var isMediaLightboxOpen by remember(item.id) { mutableStateOf(false) }
    var userVideoRatioOverride by remember(item.id) { mutableStateOf<Float?>(null) }
    var showAnimeSaveOverlay by remember { mutableStateOf(false) }
    var ytMuted by remember(item.id) { mutableStateOf(true) }
    var ytStartSeconds by remember(item.id) { mutableIntStateOf(0) }
    var ytSeekNonce by remember(item.id) { mutableIntStateOf(0) }
    var ytSpeed by remember(item.id) { mutableFloatStateOf(1f) }
    var ytLoopEnabled by remember(item.id) { mutableStateOf(false) }
    var ytRelativeSeek by remember(item.id) { mutableStateOf<Pair<Float, Int>?>(null) }
    var seekFlashLabel by remember(item.id) { mutableStateOf<String?>(null) }
    var kunaiTimeInput by remember(item.id) { mutableStateOf("00:30") }
    var kunaiNoteInput by remember(item.id) { mutableStateOf("") }
    var paletteHexes by remember(item.photoUri, ytThumb) { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(seekFlashLabel) {
        if (seekFlashLabel != null) {
            delay(750L)
            seekFlashLabel = null
        }
    }

    LaunchedEffect(item.photoUri, ytThumb) {
        val targetMedia = item.photoUri?.takeIf { it.isNotBlank() } ?: ytThumb
        if (!targetMedia.isNullOrBlank()) {
            paletteHexes = BitmapStudioUtils.extractPaletteHexColors(context, targetMedia)
        }
    }

    val isYouTubeShorts = remember(item.youtubeUrl, item.tags, item.title) {
        val url = item.youtubeUrl?.lowercase().orEmpty()
        val title = item.title.lowercase()
        val tags = item.tags.joinToString(" ").lowercase()
        url.contains("/shorts/") || url.contains("shorts") ||
            title.contains("#short") || title.contains("#shorts") || title.contains("#tadc") ||
            tags.contains("short") || tags.contains("shorts") || tags.contains("tiktok") || tags.contains("reel")
    }
    // Real orientation from YouTube (cached): portrait Shorts shared as normal links are shown 9:16,
    // landscape videos 16:9. The title/tag hint is only the first guess while that resolves.
    val detectedYtRatio = com.example.util.rememberYouTubeAspectRatio(
        url = item.youtubeUrl,
        fallbackGuess = if (isYouTubeShorts) (9f / 16f) else (16f / 9f)
    )
    val effectiveYtRatio = userVideoRatioOverride ?: detectedYtRatio
    // Portrait players are capped so a 9:16 video fits on screen (centred on black) instead of
    // stretching far below the fold.
    val maxPortraitPlayerHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.74f).dp

    // Read the video's real proportions off the main thread (this used to block the UI thread while
    // the detail sheet opened) and cache them so re-opening the same clip is instant.
    val detectedLocalRatio by androidx.compose.runtime.produceState<Float?>(
        initialValue = item.videoUri?.let { LocalVideoRatioCache.get(it) },
        key1 = item.videoUri
    ) {
        val uriForRatio = item.videoUri
        if (uriForRatio.isNullOrBlank() || value != null) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, Uri.parse(uriForRatio))
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull()
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull()
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                retriever.release()
                if (width != null && height != null && width > 0 && height > 0) {
                    if (rotation == 90 || rotation == 270) (height / width).coerceIn(0.45f, 2.2f)
                    else (width / height).coerceIn(0.45f, 2.2f)
                } else null
            } catch (_: Throwable) { null }
        }?.also { LocalVideoRatioCache.put(uriForRatio, it) }
    }
    val effectiveLocalRatio = userVideoRatioOverride ?: detectedLocalRatio ?: (9f / 16f)

    fun exitWebFullscreen() {
        val v = customWebFullscreenView
        (v?.parent as? ViewGroup)?.removeView(v)
        runCatching { customWebFullscreenCallback?.onCustomViewHidden() }
        customWebFullscreenView = null
        customWebFullscreenCallback = null
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ImmersiveDialogSystemBarsEffect()

        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                    alpha = alphaAnim.value
                }
                .testTag("pinterest_pin_detail_dialog")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp)
            ) {
                // Tall Rounded Hero Visual (flush with the top edge: no gap above it) with overlaid circular `<` Back & Visual Search buttons
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .clip(nexusCutShape(12.dp))
                ) {
                    when {
                        !item.videoUri.isNullOrBlank() -> {
                            var isPlayingVideo by remember(item.videoUri) { mutableStateOf(true) }
                            var isMuted by remember(item.videoUri) { mutableStateOf(false) }
                            var mediaPlayerRef by remember(item.videoUri) { mutableStateOf<MediaPlayer?>(null) }
                            var hasVideoError by remember(item.videoUri) { mutableStateOf(false) }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(effectiveLocalRatio)
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                if (hasVideoError) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(20.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayCircle,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.8f),
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Text(
                                            text = "Video preview unavailable on this device",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                } else {
                                    if (!isLocalVideoFullscreen) {
                                        AndroidView(
                                            factory = { ctx ->
                                                VideoView(ctx).apply {
                                                    layoutParams = ViewGroup.LayoutParams(
                                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                                        ViewGroup.LayoutParams.MATCH_PARENT
                                                    )
                                                    val controller = MediaController(ctx)
                                                    controller.setAnchorView(this)
                                                    setMediaController(controller)
                                                    setOnErrorListener { _, _, _ ->
                                                        hasVideoError = true
                                                        true
                                                    }
                                                    setOnPreparedListener { mp ->
                                                        mediaPlayerRef = mp
                                                        mp.isLooping = true
                                                        val vol = if (isMuted) 0f else 1f
                                                        runCatching { mp.setVolume(vol, vol) }
                                                        if (isPlayingVideo) start()
                                                    }
                                                    setVideoURI(Uri.parse(item.videoUri))
                                                }
                                            },
                                            update = { vv ->
                                                mediaPlayerRef?.let { mp ->
                                                    val vol = if (isMuted) 0f else 1f
                                                    runCatching { mp.setVolume(vol, vol) }
                                                }
                                                if (!hasVideoError) {
                                                    if (isPlayingVideo && !vv.isPlaying) {
                                                        vv.start()
                                                    } else if (!isPlayingVideo && vv.isPlaying) {
                                                        vv.pause()
                                                    }
                                                }
                                            },
                                            onRelease = { vv ->
                                                mediaPlayerRef = null
                                                runCatching { vv.stopPlayback() }
                                            },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(14.dp)
                                    ) {
                                        Surface(
                                            onClick = { isMuted = !isMuted },
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.56f),
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = if (isMuted) "Unmute video" else "Mute video",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = {
                                                userVideoRatioOverride = cycleAspectRatio(effectiveLocalRatio)
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.56f),
                                            modifier = Modifier.height(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(
                                                    text = formatAspectRatioLabel(effectiveLocalRatio),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = { isLocalVideoFullscreen = true },
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.56f),
                                            modifier = Modifier
                                                .size(38.dp)
                                                .testTag("pinterest_detail_video_fullscreen_btn")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Fullscreen,
                                                    contentDescription = "Fullscreen video",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(21.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        ytVideoId != null -> {
                            val mobileWatchUrl = remember(ytVideoId) {
                                YouTubeUtils.buildMobileWatchUrl(ytVideoId)
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth().background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(max = maxPortraitPlayerHeight)
                                        .aspectRatio(effectiveYtRatio)
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!isYouTubeInlineFullscreen && customWebFullscreenView == null) {
                                        SafeYouTubeWatchWebView(
                                            videoId = ytVideoId,
                                            watchUrl = mobileWatchUrl,
                                            isMuted = ytMuted,
                                            seekSeconds = ytStartSeconds,
                                            seekNonce = ytSeekNonce,
                                            playbackSpeed = ytSpeed,
                                            relativeSeek = ytRelativeSeek,
                                            loopEnabled = ytLoopEnabled,
                                            onVideoEnded = {
                                                if (boardQueue.size > 1) {
                                                    onAdvanceBoardQueue(1)
                                                }
                                            },
                                            onShowCustomView = { view, callback ->
                                                if (view == null) {
                                                    callback?.onCustomViewHidden()
                                                } else if (customWebFullscreenView != null) {
                                                    callback?.onCustomViewHidden()
                                                } else {
                                                    customWebFullscreenView = view
                                                    customWebFullscreenCallback = callback
                                                }
                                            },
                                            onHideCustomView = { exitWebFullscreen() },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("pinterest_detail_yt_autoplay_webview")
                                        )
                                        // Transparent tap / double-tap overlay: single-tap toggles mute, double-tap left/right jumps -5s/+5s
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(item.id) {
                                                    detectTapGestures(
                                                        onTap = { ytMuted = !ytMuted },
                                                        onDoubleTap = { offset ->
                                                            val delta = if (offset.x < size.width / 2f) -5f else 5f
                                                            val nextNonce = (ytRelativeSeek?.second ?: 0) + 1
                                                            ytRelativeSeek = delta to nextNonce
                                                            seekFlashLabel = if (delta < 0f) "-5s" else "+5s"
                                                            triggerHapticPulse(context, 12L)
                                                        }
                                                    )
                                                }
                                        )
                                    }
    
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = !seekFlashLabel.isNullOrBlank(),
                                        modifier = Modifier.align(Alignment.Center)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.78f),
                                            border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.7f))
                                        ) {
                                            Text(
                                                text = seekFlashLabel.orEmpty(),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = IchigoCyan,
                                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
    
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(start = 12.dp, end = 54.dp, bottom = 12.dp, top = 8.dp)
                                    ) {
                                        Surface(
                                            onClick = { ytMuted = !ytMuted },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.74f),
                                            modifier = Modifier.testTag("pinterest_detail_yt_mute_btn")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (ytMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = if (ytMuted) "Unmute" else "Mute",
                                                    tint = if (ytMuted) Color.White else IchigoCyan,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = if (ytMuted) "Unmute" else "Sound On",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
    
                                        // Speed cycle pill (0.5x / 1x / 1.5x)
                                        Surface(
                                            onClick = {
                                                ytSpeed = when {
                                                    ytSpeed < 0.8f -> 1f
                                                    ytSpeed < 1.2f -> 1.5f
                                                    else -> 0.5f
                                                }
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.74f),
                                            modifier = Modifier.testTag("pinterest_detail_yt_speed_btn")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Speed,
                                                    contentDescription = "Cycle speed",
                                                    tint = if (ytSpeed != 1f) IchigoCyan else Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = if (ytSpeed == 1f) "1x" else "${ytSpeed}x",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
    
                                        // Precision Frame Step -0.1s / +0.1s
                                        Surface(
                                            onClick = {
                                                val nextNonce = (ytRelativeSeek?.second ?: 0) + 1
                                                ytRelativeSeek = (-0.1f) to nextNonce
                                                seekFlashLabel = "-0.1s"
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.74f),
                                            modifier = Modifier.testTag("pinterest_detail_frame_back_btn")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Rounded.FastRewind, contentDescription = "Back 0.1s", tint = Color.White, modifier = Modifier.size(14.dp))
                                                Text("0.1s", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
    
                                        Surface(
                                            onClick = {
                                                val nextNonce = (ytRelativeSeek?.second ?: 0) + 1
                                                ytRelativeSeek = 0.1f to nextNonce
                                                seekFlashLabel = "+0.1s"
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.74f),
                                            modifier = Modifier.testTag("pinterest_detail_frame_fwd_btn")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Text("0.1s", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                                Icon(Icons.Rounded.FastForward, contentDescription = "Forward 0.1s", tint = Color.White, modifier = Modifier.size(14.dp))
                                            }
                                        }
    
                                        // A-B Loop pill
                                        Surface(
                                            onClick = {
                                                ytLoopEnabled = !ytLoopEnabled
                                                onShowToast?.invoke(if (ytLoopEnabled) "8s A-B Loop active" else "A-B Loop off")
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = if (ytLoopEnabled) IchigoCyan.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.74f),
                                            border = if (ytLoopEnabled) BorderStroke(1.dp, IchigoCyan) else null,
                                            modifier = Modifier.testTag("pinterest_detail_ab_loop_btn")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Rounded.Repeat, contentDescription = null, tint = if (ytLoopEnabled) IchigoCyan else Color.White, modifier = Modifier.size(14.dp))
                                                Text("A-B", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
    
                                        if (onOpenYouTube != null && !item.youtubeUrl.isNullOrBlank()) {
                                            Surface(
                                                onClick = {
                                                    onDismiss()
                                                    onOpenYouTube(item.youtubeUrl)
                                                },
                                                shape = RoundedCornerShape(50),
                                                color = Color.Black.copy(alpha = 0.74f)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = YtRed,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Text(
                                                        text = "Watch Tab",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
    
                                        Surface(
                                            onClick = {
                                                userVideoRatioOverride = cycleAspectRatio(effectiveYtRatio)
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.74f),
                                            modifier = Modifier.testTag("pinterest_detail_aspect_toggle_btn")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = formatAspectRatioLabel(effectiveYtRatio),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
    
                                        Surface(
                                            onClick = { isYouTubeInlineFullscreen = true },
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.74f),
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("pinterest_detail_yt_fullscreen_btn")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Fullscreen,
                                                    contentDescription = "Fullscreen YouTube video",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        !item.photoUri.isNullOrBlank() -> {
                            val req = remember(item.photoUri, context) {
                                ImageRequest.Builder(context).data(item.photoUri).crossfade(180).build()
                            }
                            // Track the load so the hero keeps a stable size while loading (no layout
                            // jump) and shows a clear placeholder instead of collapsing to nothing
                            // when the image can't be read.
                            var photoState by remember(item.photoUri) {
                                mutableStateOf<coil.compose.AsyncImagePainter.State?>(null)
                            }
                            val photoLoaded = photoState is coil.compose.AsyncImagePainter.State.Success
                            val photoFailed = photoState is coil.compose.AsyncImagePainter.State.Error
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (photoLoaded) Modifier
                                        else Modifier
                                            .heightIn(min = 280.dp)
                                            .background(Color(0xFF160E26))
                                    )
                                    .clickable { isMediaLightboxOpen = true }
                            ) {
                                AsyncImage(
                                    model = req,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.FillWidth,
                                    onState = { photoState = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wrapContentHeight()
                                )
                                if (photoFailed) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.BrokenImage,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.6f),
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Text(
                                            text = "Image unavailable on this device",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White.copy(alpha = 0.7f)
                                        )
                                    }
                                } else if (!photoLoaded) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Surface(
                                    onClick = { isMediaLightboxOpen = true },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.56f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp)
                                        .size(36.dp)
                                        .testTag("pinterest_detail_lightbox_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Fullscreen,
                                            contentDescription = "Open full screen image",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        !ytThumb.isNullOrBlank() -> {
                            val req = remember(ytThumb, context) {
                                ImageRequest.Builder(context).data(ytThumb).build()
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth().background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(max = maxPortraitPlayerHeight)
                                        .aspectRatio(effectiveYtRatio)
                                        .background(Color.Black)
                                        .clickable {
                                            item.youtubeUrl?.let { yt ->
                                                if (onOpenYouTube != null) {
                                                    onDismiss()
                                                    onOpenYouTube(yt)
                                                } else {
                                                    YouTubeUtils.openExternalUrl(context, yt)
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = req,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.28f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = YtRed,
                                            shape = CircleShape,
                                            modifier = Modifier.size(58.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Open on YouTube",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(32.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            Surface(
                                shape = nexusCutShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.surfaceContainerLow,
                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                )
                                            )
                                        )
                                        .padding(start = 24.dp, end = 24.dp, top = 62.dp, bottom = 28.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            text = item.categoryEnum.displayName.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = item.title.ifBlank { "Saved Note" },
                                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = activeFont),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (item.content.isNotBlank() && item.content != item.title) {
                                            Text(
                                                text = item.content,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = activeFont),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Overlaid circular `<` Back button matching Pinterest detail screenshot 3
                    Surface(
                        onClick = onDismiss,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.56f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .size(40.dp)
                            .testTag("pinterest_detail_back_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Memories",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    ) {
                        if (item.reminderAtMillis != null) {
                            Surface(
                                onClick = { onOpenReminderPicker(item) },
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.68f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = TimeUtils.formatReminderRelative(item.reminderAtMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        if (ytVideoId != null && onMinimizeToMiniPlayer != null) {
                            Surface(
                                onClick = {
                                    onMinimizeToMiniPlayer(item)
                                    onDismiss()
                                },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.68f),
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("pinterest_detail_minimize_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureInPictureAlt,
                                        contentDescription = "Minimize to corner player",
                                        tint = IchigoCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Visual Search floating icon bottom-end inside hero visual
                    Surface(
                        onClick = {
                            val q = item.title.ifBlank { item.content }.take(60)
                            WebSearchUtils.openGoogleImages(context, q)
                        },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ImageSearch,
                                contentDescription = "Search similar images",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // Active Board Queue Bar (when Play All is active)
                if (boardQueue.size > 1) {
                    Surface(
                        shape = nexusCutShape(8.dp),
                        color = IchigoCyan.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "BOARD QUEUE ${boardQueueIndex + 1}/${boardQueue.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = IchigoCyan
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onAdvanceBoardQueue(-1) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous video")
                                }
                                IconButton(
                                    onClick = { onAdvanceBoardQueue(1) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next video")
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Pinterest Bottom Action Row: Metadata Left + Share + `•••` + `#E60023` Save Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = buildString {
                            append(item.categoryEnum.displayName)
                            if (item.tags.isNotEmpty()) {
                                append(" · ")
                                append(item.tags.take(2).joinToString(" ") { "#$it" })
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val shareText = buildString {
                                    append(item.title)
                                    if (item.content.isNotBlank() && item.content != item.title) {
                                        append("\n\n")
                                        append(item.content)
                                    }
                                    item.youtubeUrl?.let { append("\n$it") }
                                    item.photoUri?.let { append("\n$it") }
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Memory"))
                            },
                            modifier = Modifier.testTag("pinterest_detail_share_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share Memory",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        IconButton(
                            onClick = { onOpenComplexSettings(item) },
                            modifier = Modifier.testTag("pinterest_detail_more_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "More image settings & edit",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Button(
                            onClick = {
                                showAnimeSaveOverlay = true
                                onToggleArchive(item)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isArchived) MaterialTheme.colorScheme.surfaceVariant else Color(0xFFE60023),
                                contentColor = if (isArchived) MaterialTheme.colorScheme.onSurface else Color.White
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("pinterest_detail_save_pill")
                        ) {
                            NarutoShurikenIcon(
                                modifier = Modifier.size(17.dp),
                                tint = if (isArchived) MaterialTheme.colorScheme.onSurface else Color.White,
                                ringGleam = Color(0xFF22D3EE)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isArchived) "Saved" else "Save",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Creator avatar + uppercase creator name + bold Pin title + expandable `v` chevron
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileAvatar(
                            avatarUri = creatorAvatarUri,
                            displayName = creatorName.ifBlank { item.sharedListName },
                            size = 26.dp
                        )
                        Text(
                            text = creatorName.ifBlank { item.sharedListName }.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(nexusCutShape(6.dp))
                            .clickable { expandNotes = !expandNotes }
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = item.title.ifBlank { item.sharedListName }.uppercase(),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = activeFont),
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (expandNotes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expandNotes) "Collapse details" else "Expand details",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    AnimatedVisibility(visible = expandNotes || (item.photoUri.isNullOrBlank() && item.videoUri.isNullOrBlank() && ytThumb.isNullOrBlank())) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.content.isNotBlank() && item.content != item.title) {
                                Text(
                                    text = item.content,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = activeFont),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!item.aiNote.isNullOrBlank()) {
                                Text(
                                    text = item.aiNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // 5-Color Bitmap Palette Swatches (tap to copy hex)
                    if (paletteHexes.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = "Extracted Color Palette",
                                tint = IchigoCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            paletteHexes.forEach { hex ->
                                val swatchColor = remember(hex) {
                                    runCatching { Color(android.graphics.Color.parseColor(hex)) }
                                        .getOrDefault(IchigoCyan)
                                }
                                Surface(
                                    onClick = {
                                        triggerHapticPulse(context, 12L)
                                        clipboardManager.setText(AnnotatedString(hex))
                                        onShowToast?.invoke("Copied $hex")
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.testTag("palette_swatch_$hex")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(swatchColor)
                                        )
                                        Text(
                                            text = hex,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val avatarCandidate = remember(item.photoUri, ytThumb) {
                        item.photoUri?.takeIf { it.isNotBlank() } ?: ytThumb
                    }
                    if (avatarCandidate != null && onSetAsProfileAvatar != null) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                triggerHapticPulse(context, 14L)
                                onSetAsProfileAvatar(avatarCandidate)
                                onShowToast?.invoke("Set pin as Profile Avatar")
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("pinterest_detail_set_avatar_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = IchigoCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Set as Profile Avatar",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Quick Board Assignment + Element Mood + Shadow Vault Controls
                    Spacer(Modifier.height(6.dp))
                    if (spaces.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderSpecial,
                                contentDescription = "Save to Board",
                                tint = ObsidianMemoryAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            spaces.forEach { board ->
                                val isMember = item.sharedListName == board.name
                                FilterChip(
                                    selected = isMember,
                                    onClick = {
                                        triggerHapticPulse(context, 12L)
                                        onAssignToBoard(item, board)
                                    },
                                    label = { Text(board.name) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = IchigoCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = IchigoCyan
                                    )
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            ElementMoodChipRow(
                                selectedMood = item.primaryElementMood,
                                onSelectMood = { mood ->
                                    onUpdateElementAndShadow(item, mood, item.isShadowVault)
                                }
                            )
                        }
                        FilterChip(
                            selected = item.isShadowVault,
                            onClick = {
                                triggerHapticPulse(context, 15L)
                                onUpdateElementAndShadow(item, item.primaryElementMood, !item.isShadowVault)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (item.isShadowVault) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = { Text(if (item.isShadowVault) "Shadow" else "Lock") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFFA855F7).copy(alpha = 0.22f),
                                selectedLabelColor = Color(0xFFA855F7)
                            )
                        )
                    }

                    // Kunai Timestamp Pinning for Videos
                    if (ytVideoId != null || !item.videoUri.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = nexusCutShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PushPin,
                                        contentDescription = null,
                                        tint = YtAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Throw Kunai Timestamp Pins",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                if (item.subtasks.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        item.subtasks.forEach { pinText ->
                                            val parsedSeconds = remember(pinText) { parseTimestampSeconds(pinText) }
                                            Surface(
                                                onClick = {
                                                    if (parsedSeconds != null) {
                                                        ytStartSeconds = parsedSeconds
                                                        ytSeekNonce++
                                                        onShowToast?.invoke("Kunai jumped to ${pinText.substringBefore(" ")}")
                                                    }
                                                },
                                                shape = RoundedCornerShape(50),
                                                color = YtAmber.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, YtAmber.copy(alpha = 0.55f))
                                            ) {
                                                Text(
                                                    text = pinText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (onAddTimestampPin != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedTextField(
                                            value = kunaiTimeInput,
                                            onValueChange = { kunaiTimeInput = it.take(5) },
                                            placeholder = { Text("04:12") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            shape = nexusCutShape(7.dp),
                                            modifier = Modifier.width(86.dp)
                                        )
                                        OutlinedTextField(
                                            value = kunaiNoteInput,
                                            onValueChange = { kunaiNoteInput = it },
                                            placeholder = { Text("Moment note...") },
                                            singleLine = true,
                                            shape = nexusCutShape(7.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                val cleanTime = kunaiTimeInput.trim().ifBlank { "00:30" }
                                                val cleanNote = kunaiNoteInput.trim().ifBlank { "Key moment" }
                                                val formatted = "$cleanTime - $cleanNote"
                                                onAddTimestampPin(item, formatted)
                                                kunaiNoteInput = ""
                                            },
                                            shape = nexusCutShape(7.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "Pin timestamp", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Pin", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (relatedPins.isNotEmpty()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    Text(
                        text = "More to explore",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            leftRelated.forEach { rel ->
                                RelatedExplorePin(item = rel, onClick = { onSelectRelated(rel) })
                            }
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            rightRelated.forEach { rel ->
                                RelatedExplorePin(item = rel, onClick = { onSelectRelated(rel) })
                            }
                        }
                    }
                }
            }

            NarutoCinematicSaveOverlay(
                visible = showAnimeSaveOverlay,
                onDismiss = { showAnimeSaveOverlay = false },
                titleText = if (isArchived) "RESTORED TO ACTIVE" else "SAVED TO MEMORY",
                subText = item.title.ifBlank { "Shinobi Memory Vault" }
            )
            }
        }
    }

    // Full-Screen Artist Reference Studio Lightbox Dialog (Zoom/Pan, Mirror, Grid, Grayscale, Sobel Lineart)
    if (isMediaLightboxOpen && !item.photoUri.isNullOrBlank()) {
        ArtistReferenceLightboxDialog(
            imageUrl = item.photoUri,
            title = item.title,
            onDismiss = { isMediaLightboxOpen = false }
        )
    }

    // Fullscreen players (YouTube native fullscreen, YouTube player, local video). They use a real
    // edge-to-edge window that follows rotation; wide videos lock to landscape and only ✕ closes.
    val fsView = customWebFullscreenView
    if (fsView != null) {
        val lockLandscape = effectiveYtRatio > 1.05f
        FullscreenVideoDialog(
            landscape = lockLandscape,
            videoAspectRatio = effectiveYtRatio,
            onClose = { exitWebFullscreen() },
            testTag = "pinterest_yt_native_fullscreen_dialog"
        ) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        addView(
                            fsView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                },
                onRelease = { container -> container.removeAllViews() },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (isYouTubeInlineFullscreen && ytVideoId != null) {
        val fsWatchUrl = remember(ytVideoId) { YouTubeUtils.buildMobileWatchUrl(ytVideoId) }
        val lockLandscape = effectiveYtRatio > 1.05f
        FullscreenVideoDialog(
            landscape = lockLandscape,
            videoAspectRatio = effectiveYtRatio,
            onClose = { isYouTubeInlineFullscreen = false },
            testTag = "pinterest_yt_compose_fullscreen_dialog"
        ) {
            SafeYouTubeWatchWebView(
                videoId = ytVideoId,
                watchUrl = fsWatchUrl,
                isMuted = false,
                seekSeconds = ytStartSeconds,
                seekNonce = ytSeekNonce,
                playbackSpeed = ytSpeed,
                onShowCustomView = { _, callback -> callback?.onCustomViewHidden() },
                onHideCustomView = {},
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (isLocalVideoFullscreen && !item.videoUri.isNullOrBlank()) {
        val lockLandscape = effectiveLocalRatio > 1.05f
        FullscreenVideoDialog(
            landscape = lockLandscape,
            videoAspectRatio = effectiveLocalRatio,
            onClose = { isLocalVideoFullscreen = false },
            testTag = "pinterest_local_video_fullscreen_dialog"
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.Gravity.CENTER
                        )
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            start()
                        }
                        setVideoURI(Uri.parse(item.videoUri))
                    }
                },
                onRelease = { vv -> runCatching { vv.stopPlayback() } },
                // No fill modifier: VideoView then sizes itself to the clip's aspect ratio inside the
                // screen and the surface centres it (fillMaxSize pinned it to the top-left corner).
                modifier = Modifier
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SafeYouTubeWatchWebView(
    videoId: String,
    watchUrl: String,
    isMuted: Boolean,
    seekSeconds: Int = 0,
    seekNonce: Int = 0,
    playbackSpeed: Float = 1f,
    relativeSeek: Pair<Float, Int>? = null,
    loopEnabled: Boolean = false,
    onVideoEnded: (() -> Unit)? = null,
    onShowCustomView: (View?, WebChromeClient.CustomViewCallback?) -> Unit,
    onHideCustomView: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var webViewInstanceKey by remember { mutableIntStateOf(0) }
    // Set when the user taps "Sign in" inside the player; once Google hands back a YouTube
    // session the embed is rebuilt so playback continues signed in.
    var signInReturnPending by remember { mutableStateOf(false) }
    var rendererCrashCount by remember { mutableIntStateOf(0) }
    var useSoftwareLayer by remember { mutableStateOf(WebViewSafety.defaultUseSoftwareLayer()) }
    var webViewUnavailable by remember { mutableStateOf(false) }
    var webErrorMessage by remember { mutableStateOf<String?>(null) }
    var fallbackToMobileWatch by remember(videoId) { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val safeId = remember(videoId) { videoId.replace(Regex("[^A-Za-z0-9_-]"), "") }
    val cleanEmbedHtml = remember(safeId) {
        buildCleanYouTubeEmbedHtml(videoId = safeId, startSeconds = seekSeconds, initialMuted = isMuted)
    }

    LaunchedEffect(isMuted, webViewRef, fallbackToMobileWatch) {
        if (!fallbackToMobileWatch) {
            val cmd = if (isMuted) "mute" else "unMute"
            webViewRef?.evaluateJavascript(
                "window.postYtCommand && window.postYtCommand('$cmd', []);",
                null
            )
        }
    }

    LaunchedEffect(seekNonce, webViewRef, fallbackToMobileWatch) {
        if (seekNonce > 0 && !fallbackToMobileWatch) {
            webViewRef?.evaluateJavascript(
                "window.__ytCurrentTime = $seekSeconds; window.postYtCommand && window.postYtCommand('seekTo', [$seekSeconds, true]); window.postYtCommand && window.postYtCommand('playVideo', []);",
                null
            )
        }
    }

    LaunchedEffect(playbackSpeed, webViewRef, fallbackToMobileWatch) {
        if (!fallbackToMobileWatch) {
            webViewRef?.evaluateJavascript(
                "window.postYtCommand && window.postYtCommand('setPlaybackRate', [$playbackSpeed]);",
                null
            )
        }
    }

    LaunchedEffect(relativeSeek?.second, webViewRef, fallbackToMobileWatch) {
        val delta = relativeSeek?.first ?: return@LaunchedEffect
        if (!fallbackToMobileWatch) {
            val fn = if (kotlin.math.abs(delta) <= 0.2f) "frameStepYt" else "seekRelativeYt"
            webViewRef?.evaluateJavascript(
                "window.$fn && window.$fn($delta);",
                null
            )
        }
    }

    LaunchedEffect(loopEnabled, webViewRef, fallbackToMobileWatch) {
        if (!fallbackToMobileWatch) {
            webViewRef?.evaluateJavascript(
                "window.setYtLoopBounds && window.setYtLoopBounds($loopEnabled);",
                null
            )
        }
    }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (webViewUnavailable || webErrorMessage != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = YtRed,
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = if (webViewUnavailable) "Video Renderer Paused" else "Video Failed to Load",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = webErrorMessage
                        ?: "The embedded player stopped on this device. Reload in safe mode or open YouTube externally.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            rendererCrashCount = 0
                            useSoftwareLayer = true
                            webErrorMessage = null
                            webViewUnavailable = false
                            webViewInstanceKey++
                        }
                    ) {
                        Text("Reload Safe")
                    }
                    Button(
                        onClick = { YouTubeUtils.openExternalUrl(context, watchUrl) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YtRed,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Open YouTube")
                    }
                }
            }
        } else {
            key(safeId, fallbackToMobileWatch, webViewInstanceKey) {
                AndroidView(
                    factory = { ctx ->
                        try {
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(android.graphics.Color.BLACK)
                                WebViewSafety.configureLayerAndRenderer(this, useSoftwareLayer)
                                WebViewSafety.applyStandardSettings(this, enableCookies = true)
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onEmbedError(code: Int) {
                                            post {
                                                fallbackToMobileWatch = true
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onVideoEnded() {
                                            post {
                                                onVideoEnded?.invoke()
                                            }
                                        }
                                    },
                                    "AbsolutionYtBridge"
                                )
                                webChromeClient = object : WebChromeClient() {
                                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                        onShowCustomView(view, callback)
                                    }

                                    override fun onHideCustomView() {
                                        onHideCustomView()
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        if (reqUrl.contains("accounts.google.com", ignoreCase = true) ||
                                            reqUrl.contains("accounts.youtube.com", ignoreCase = true)
                                        ) {
                                            // Google sign-in is allowed when the user asked for it (tap on
                                            // "Sign in" / "confirm you're not a bot"); silent redirects that
                                            // would hijack the player are still ignored.
                                            val userInitiated = request?.hasGesture() == true || signInReturnPending
                                            if (userInitiated && request?.isForMainFrame == true) {
                                                signInReturnPending = true
                                                return false
                                            }
                                            return true
                                        }
                                        return when (val decision = WebViewSafety.resolveNavigationUrl(reqUrl)) {
                                            WebNavigationDecision.AllowInWebView -> false
                                            is WebNavigationDecision.LoadRedirect -> {
                                                view?.loadUrl(decision.safeUrl)
                                                true
                                            }
                                            WebNavigationDecision.Block -> true
                                        }
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        webErrorMessage = null
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        runCatching { CookieManager.getInstance().flush() }
                                        val finished = url.orEmpty()
                                        if (signInReturnPending &&
                                            !finished.contains("accounts.google.com", ignoreCase = true) &&
                                            !finished.contains("accounts.youtube.com", ignoreCase = true) &&
                                            finished.contains("youtube", ignoreCase = true) &&
                                            com.example.auth.YouTubeAccountLink.hasYouTubeSession()
                                        ) {
                                            signInReturnPending = false
                                            webViewInstanceKey += 1 // rebuild the embed, now signed in
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        val code = error?.errorCode ?: 0
                                        if (WebViewSafety.shouldSurfaceMainFrameError(code, request?.isForMainFrame == true)) {
                                            webErrorMessage = WebViewSafety.formatWebErrorMessage(error)
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?
                                    ) {
                                        val status = errorResponse?.statusCode ?: 0
                                        if (request?.isForMainFrame == true && status >= 500) {
                                            webErrorMessage = "YouTube returned a temporary server error ($status). Tap Reload Safe to retry."
                                        }
                                    }

                                    override fun onReceivedSslError(
                                        view: WebView?,
                                        handler: SslErrorHandler?,
                                        error: SslError?
                                    ) {
                                        handler?.cancel()
                                        webErrorMessage = "Secure connection to YouTube failed. Please verify your network."
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        val crashed = WebViewSafety.didRenderProcessCrash(detail)
                                        Log.e(
                                            "PinterestPreview",
                                            "WebView renderer process gone (didCrash=$crashed, crashCount=$rendererCrashCount)"
                                        )
                                        WebViewSafety.destroyWebViewSafely(view, jsInterfaceName = "AbsolutionYtBridge")
                                        if (webViewRef === view) webViewRef = null
                                        if (rendererCrashCount < 2) {
                                            rendererCrashCount += 1
                                            useSoftwareLayer = true
                                            webViewInstanceKey += 1
                                        } else {
                                            webViewUnavailable = true
                                        }
                                        return true
                                    }
                                }
                                if (fallbackToMobileWatch) {
                                    loadUrl(watchUrl)
                                } else {
                                    loadDataWithBaseURL(
                                        "https://www.youtube-nocookie.com",
                                        cleanEmbedHtml,
                                        "text/html",
                                        "UTF-8",
                                        null
                                    )
                                }
                                webViewRef = this
                            }
                        } catch (t: Throwable) {
                            Log.e("PinterestPreview", "Failed to initialize WebView", t)
                            webViewUnavailable = true
                            FrameLayout(ctx)
                        }
                    },
                    onRelease = { view ->
                        (view as? WebView)?.let { wv ->
                            if (webViewRef === wv) webViewRef = null
                            WebViewSafety.destroyWebViewSafely(wv, jsInterfaceName = "AbsolutionYtBridge")
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private fun buildCleanYouTubeEmbedHtml(
    videoId: String,
    startSeconds: Int,
    initialMuted: Boolean
): String {
    val muteFlag = if (initialMuted) 1 else 0
    val safeStart = startSeconds.coerceAtLeast(0)
    val embedSrc =
        "https://www.youtube-nocookie.com/embed/$videoId?autoplay=1&mute=$muteFlag&loop=1&playlist=$videoId&controls=0&modestbranding=1&rel=0&showinfo=0&iv_load_policy=3&playsinline=1&disablekb=1&enablejsapi=1&start=$safeStart"
    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
        <style>
        html, body {
            margin: 0;
            padding: 0;
            width: 100%;
            height: 100%;
            background: #000;
            overflow: hidden;
        }
        .crop-wrap {
            position: relative;
            width: 100%;
            height: 100%;
            overflow: hidden;
            background: #000;
        }
        /* Fill the player box exactly so the video keeps its true proportions
           (the old 135% crop zoomed the picture and cut off the edges). */
        #ytplayer {
            position: absolute;
            left: 0;
            top: 0;
            width: 100%;
            height: 100%;
            border: 0;
            pointer-events: none;
            background: #000;
        }
        </style>
        </head>
        <body>
        <div class="crop-wrap">
            <iframe id="ytplayer"
                src="$embedSrc"
                allow="autoplay; encrypted-media; picture-in-picture"
                allowfullscreen>
            </iframe>
        </div>
        <script>
        window.__ytCurrentTime = $safeStart;
        window.__ytLoopA = null;
        window.__ytLoopB = null;
        window.postYtCommand = function(func, args) {
            var frame = document.getElementById('ytplayer');
            if (frame && frame.contentWindow) {
                frame.contentWindow.postMessage(JSON.stringify({
                    event: 'command',
                    func: func,
                    args: args || []
                }), '*');
            }
        };
        window.seekRelativeYt = function(delta) {
            var t = Math.max(0, (window.__ytCurrentTime || 0) + Number(delta || 0));
            window.__ytCurrentTime = t;
            window.postYtCommand('seekTo', [t, true]);
        };
        window.frameStepYt = function(delta) {
            window.postYtCommand('pauseVideo', []);
            var t = Math.max(0, (window.__ytCurrentTime || 0) + Number(delta || 0));
            window.__ytCurrentTime = t;
            window.postYtCommand('seekTo', [t, true]);
        };
        window.setYtLoopBounds = function(enabled) {
            if (!enabled) {
                window.__ytLoopA = null;
                window.__ytLoopB = null;
            } else {
                var a = Math.max(0, Math.floor(window.__ytCurrentTime || 0));
                window.__ytLoopA = a;
                window.__ytLoopB = a + 8;
            }
        };
        var __ytListenTimer = null;
        function sendListening() {
            var frame = document.getElementById('ytplayer');
            if (frame && frame.contentWindow) {
                frame.contentWindow.postMessage(JSON.stringify({ event: 'listening', id: 1 }), '*');
            }
        }
        function onYtPlayerLoad() {
            sendListening();
            if (__ytListenTimer) clearTimeout(__ytListenTimer);
            __ytListenTimer = setTimeout(sendListening, 1000);
        }
        function onYtMessage(e) {
            try {
                var data = typeof e.data === 'string' ? JSON.parse(e.data) : e.data;
                if (data && data.event === 'infoDelivery' && data.info) {
                    if (typeof data.info.currentTime === 'number') {
                        window.__ytCurrentTime = data.info.currentTime;
                        if (window.__ytLoopA !== null && window.__ytLoopB !== null &&
                            data.info.currentTime >= window.__ytLoopB) {
                            window.__ytCurrentTime = window.__ytLoopA;
                            window.postYtCommand('seekTo', [window.__ytLoopA, true]);
                        }
                    }
                    if (data.info.playerState === 0) {
                        window.AbsolutionYtBridge && window.AbsolutionYtBridge.onVideoEnded();
                    }
                }
                if (data && data.event === 'onError') {
                    var errCode = Number(data.info || 0);
                    if (errCode === 101 || errCode === 150 || errCode === 153 || errCode === 100) {
                        window.AbsolutionYtBridge && window.AbsolutionYtBridge.onEmbedError(errCode);
                    }
                }
            } catch (err) {}
        }
        var __ytFrame = document.getElementById('ytplayer');
        if (__ytFrame) __ytFrame.addEventListener('load', onYtPlayerLoad);
        window.addEventListener('message', onYtMessage);
        window.addEventListener('pagehide', function cleanupYtEmbed() {
            if (__ytListenTimer) { clearTimeout(__ytListenTimer); __ytListenTimer = null; }
            if (__ytFrame) __ytFrame.removeEventListener('load', onYtPlayerLoad);
            window.removeEventListener('message', onYtMessage);
            window.removeEventListener('pagehide', cleanupYtEmbed);
        });
        </script>
        </body>
        </html>
    """.trimIndent()
}

private fun cycleAspectRatio(current: Float): Float = when {
    current < 0.85f -> 16f / 9f
    current < 2.2f -> 19f / 7f
    else -> 9f / 16f
}

private fun formatAspectRatioLabel(ratio: Float): String = when {
    ratio < 0.85f -> "9:16 Shorts"
    ratio < 2.2f -> "16:9 Wide"
    else -> "19:7 Cinema"
}

private fun parseTimestampSeconds(pinText: String): Int? {
    val match = Regex("^(\\d{1,2}):(\\d{2})").find(pinText.trim()) ?: return null
    val mins = match.groupValues[1].toIntOrNull() ?: return null
    val secs = match.groupValues[2].toIntOrNull() ?: return null
    return (mins * 60 + secs).coerceAtLeast(0)
}

@Composable
private fun RelatedExplorePin(
    item: MemoryItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val mediaUrl = remember(item.photoUri, item.youtubeUrl) {
        item.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(item.youtubeUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(nexusCutShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        if (!mediaUrl.isNullOrBlank()) {
            val req = remember(mediaUrl, context) {
                ImageRequest.Builder(context).data(mediaUrl).build()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (item.id.hashCode() % 2 == 0) 0.78f else 0.96f)
                    .clip(nexusCutShape(10.dp))
            ) {
                AsyncImage(
                    model = req,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (!item.youtubeUrl.isNullOrBlank() && item.photoUri.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                    )
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = nexusCutShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.title.ifBlank { item.content },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

/** Caches detected local-video aspect ratios by URI (see PinterestPinDetailDialog). */
private object LocalVideoRatioCache {
    private val map = HashMap<String, Float>()

    @Synchronized
    fun get(uri: String): Float? = map[uri]

    @Synchronized
    fun put(uri: String, ratio: Float) {
        if (map.size > 64) map.clear()
        map[uri] = ratio
    }
}
