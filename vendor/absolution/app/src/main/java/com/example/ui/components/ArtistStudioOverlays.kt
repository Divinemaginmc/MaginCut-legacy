package com.example.ui.components

import android.graphics.Bitmap
import android.view.View
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.MemoryItem
import com.example.model.YouTubeUtils
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianPrimaryText
import com.example.util.BitmapStudioUtils
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.delay

/**
 * Full-Screen Vault Story Viewer with segmented progress bars, tap left/right navigation,
 * Ken Burns zoom on images, and cropped YouTube playback.
 */
@Composable
fun VaultStoryViewerDialog(
    storyTitle: String,
    memories: List<MemoryItem>,
    onOpenPin: (MemoryItem) -> Unit,
    onDismiss: () -> Unit
) {
    if (memories.isEmpty()) {
        onDismiss()
        return
    }
    val context = LocalContext.current
    var currentIndex by remember { mutableIntStateOf(0) }
    val item = memories[currentIndex.coerceIn(0, memories.lastIndex)]
    val ytId = remember(item.youtubeUrl) { YouTubeUtils.extractVideoId(item.youtubeUrl) }
    val mediaUrl = remember(item.photoUri, item.youtubeUrl) {
        item.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(item.youtubeUrl)
    }

    var storyProgress by remember(currentIndex) { mutableFloatStateOf(0f) }
    LaunchedEffect(currentIndex, memories.size) {
        storyProgress = 0f
        val stepMs = 60L
        val totalMs = if (ytId != null) 12000L else 5200L
        val steps = (totalMs / stepMs).toInt()
        for (i in 1..steps) {
            delay(stepMs)
            storyProgress = i.toFloat() / steps.toFloat()
        }
        if (currentIndex < memories.lastIndex) {
            currentIndex++
        } else {
            onDismiss()
        }
    }

    val kenBurnsTransition = rememberInfiniteTransition(label = "story_ken_burns")
    val kenBurnsScale by kenBurnsTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.11f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Reverse),
        label = "ken_burns_scale"
    )

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("vault_story_viewer_dialog")
        ) {
            if (ytId != null) {
                CroppedYouTubeMiniWebView(
                    videoId = ytId,
                    isMuted = false,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (!mediaUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(mediaUrl).build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = kenBurnsScale
                            scaleY = kenBurnsScale
                        }
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF0B1120), Color(0xFF0A0612))
                            )
                        )
                        .padding(32.dp)
                ) {
                    Text(
                        text = item.content.ifBlank { item.title },
                        style = MaterialTheme.typography.headlineSmall,
                        color = ObsidianPrimaryText
                    )
                }
            }

            // Tap zones Left = Previous / Right = Next
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            triggerHapticPulse(context, 12L)
                            if (currentIndex > 0) currentIndex-- else onDismiss()
                        }
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            triggerHapticPulse(context, 12L)
                            if (currentIndex < memories.lastIndex) currentIndex++ else onDismiss()
                        }
                )
            }

            // Segmented Top Progress & Header
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    memories.indices.forEach { idx ->
                        val prog = when {
                            idx < currentIndex -> 1f
                            idx == currentIndex -> storyProgress
                            else -> 0f
                        }
                        LinearProgressIndicator(
                            progress = { prog },
                            color = IchigoCyan,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = storyTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = IchigoCyan
                        )
                        Text(
                            text = item.title.ifBlank { "Vault Story" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Story", tint = Color.White)
                    }
                }
            }

            // Bottom: Open Pin action only (no caption text over the artwork).
            Button(
                onClick = { onOpenPin(item) },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xCC0B0814),
                    contentColor = Color.White
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    Brush.horizontalGradient(listOf(IchigoCyan, Color(0xFFFF3DA8)))
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 18.dp)
                    .height(44.dp)
                    .testTag("story_open_pin_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = IchigoCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Pin", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Full-Screen Artist Reference Studio Lightbox with Pinch/Double-Tap Zoom & Pan,
 * Mirror Flip (scaleX = -1f), Rule-of-Thirds & Anatomy Grid, Grayscale Value Check,
 * and on-device Sobel Edge-Detection Lineart Extractor.
 */
@Composable
fun ArtistReferenceLightboxDialog(
    imageUrl: String,
    title: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var isMirrored by remember { mutableStateOf(false) }
    var showGridOverlay by remember { mutableStateOf(false) }
    var isGrayscale by remember { mutableStateOf(false) }
    var isLineartMode by remember { mutableStateOf(false) }
    var sobelBitmap by remember(imageUrl) { mutableStateOf<Bitmap?>(null) }
    var isProcessingSobel by remember { mutableStateOf(false) }

    LaunchedEffect(isLineartMode, imageUrl) {
        if (isLineartMode && sobelBitmap == null && !isProcessingSobel) {
            isProcessingSobel = true
            val loaded = BitmapStudioUtils.loadBitmapForAnalysis(context, imageUrl, maxDimension = 760)
            if (loaded != null) {
                val edge = BitmapStudioUtils.generateSobelLineartBitmap(loaded)
                if (edge !== loaded) loaded.recycle()
                sobelBitmap = edge
            }
            isProcessingSobel = false
        }
    }

    val grayFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("artist_reference_lightbox")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            if (newScale > 1.02f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
            ) {
                val mediaMod = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale * (if (isMirrored) -1f else 1f)
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    }

                val currentSobel = sobelBitmap
                if (isLineartMode && currentSobel != null) {
                    Image(
                        bitmap = currentSobel.asImageBitmap(),
                        contentDescription = "$title lineart",
                        contentScale = ContentScale.Fit,
                        modifier = mediaMod
                    )
                } else {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(imageUrl).build(),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        colorFilter = if (isGrayscale) grayFilter else null,
                        modifier = mediaMod
                    )
                }

                // Rule-of-Thirds & Anatomy Symmetry Centerlines Overlay
                if (showGridOverlay) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gridColor = IchigoCyan.copy(alpha = 0.55f)
                        val centerColor = Color(0xFFF59E0B).copy(alpha = 0.65f)
                        // Vertical thirds
                        drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), strokeWidth = 2f)
                        drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), strokeWidth = 2f)
                        // Horizontal thirds
                        drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), strokeWidth = 2f)
                        drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), strokeWidth = 2f)
                        // Center anatomy axes
                        drawLine(centerColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), strokeWidth = 2.5f)
                        drawLine(centerColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 2.5f)
                    }
                }
            }

            // Top HUD Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ARTIST REFERENCE STUDIO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = IchigoCyan
                    )
                    Text(
                        text = title.ifBlank { "Reference Frame" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close studio", tint = Color.White)
                }
            }

            // Bottom Reference Toolbar
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = Color(0xD9120B1F),
                border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    FilterChip(
                        selected = isMirrored,
                        onClick = { isMirrored = !isMirrored },
                        leadingIcon = { Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Mirror") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = IchigoCyan.copy(alpha = 0.22f), selectedLabelColor = IchigoCyan),
                        modifier = Modifier.testTag("studio_mirror_chip")
                    )
                    FilterChip(
                        selected = showGridOverlay,
                        onClick = { showGridOverlay = !showGridOverlay },
                        leadingIcon = { Icon(Icons.Rounded.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Grid") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = IchigoCyan.copy(alpha = 0.22f), selectedLabelColor = IchigoCyan),
                        modifier = Modifier.testTag("studio_grid_chip")
                    )
                    FilterChip(
                        selected = isGrayscale,
                        onClick = { isGrayscale = !isGrayscale },
                        leadingIcon = { Icon(Icons.Rounded.Contrast, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Values") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = IchigoCyan.copy(alpha = 0.22f), selectedLabelColor = IchigoCyan),
                        modifier = Modifier.testTag("studio_grayscale_chip")
                    )
                    FilterChip(
                        selected = isLineartMode,
                        onClick = { isLineartMode = !isLineartMode },
                        leadingIcon = { Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isProcessingSobel) "Sobel..." else "Lineart") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = IchigoCyan.copy(alpha = 0.22f), selectedLabelColor = IchigoCyan),
                        modifier = Modifier.testTag("studio_sobel_chip")
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                            isMirrored = false
                            isGrayscale = false
                            isLineartMode = false
                            showGridOverlay = false
                        },
                        leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Reset") }
                    )
                }
            }
        }
    }
}

/**
 * 50/50 Split-Screen Compare Studio for comparing any 2 selected pins side-by-side / top-bottom.
 */
@Composable
fun SplitCompareDialog(
    first: MemoryItem,
    second: MemoryItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var mirrorRight by remember { mutableStateOf(false) }
    var grayscaleBoth by remember { mutableStateOf(false) }
    val grayFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0612))
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("split_compare_dialog")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "50/50 COMPARE STUDIO",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = IchigoCyan
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = mirrorRight,
                        onClick = { mirrorRight = !mirrorRight },
                        leadingIcon = { Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Flip B") }
                    )
                    FilterChip(
                        selected = grayscaleBoth,
                        onClick = { grayscaleBoth = !grayscaleBoth },
                        leadingIcon = { Icon(Icons.Rounded.Contrast, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Value") }
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close compare", tint = ObsidianPrimaryText)
                    }
                }
            }

            listOf(first to false, second to mirrorRight).forEachIndexed { idx, (item, flipped) ->
                val url = item.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(item.youtubeUrl)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(nexusCutShape(10.dp))
                        .background(Color(0xFF160E26))
                ) {
                    if (!url.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(url).build(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Fit,
                            colorFilter = if (grayscaleBoth) grayFilter else null,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { scaleX = if (flipped) -1f else 1f }
                        )
                    } else {
                        Text(
                            text = item.content.ifBlank { item.title },
                            style = MaterialTheme.typography.bodyLarge,
                            color = ObsidianPrimaryText,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp)
                        )
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${if (idx == 0) "A" else "B"} · ${item.title.ifBlank { "Pin" }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (idx == 0) IchigoCyan else Color(0xFFF59E0B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
