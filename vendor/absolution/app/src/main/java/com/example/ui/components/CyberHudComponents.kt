package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.engine.theme.frostedGlass
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.ElementMood
import com.example.model.MemoryItem
import com.example.model.MusicTrack
import com.example.model.YouTubeUtils
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianCardSurface
import com.example.ui.theme.ObsidianHairlineBorder
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.ObsidianPrimaryText
import com.example.ui.theme.ObsidianYouTubeRed
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.delay

/**
 * Angled Cyber Anime HUD framed panel with chamfered CutCornerShape and glowing corner brackets.
 */
@Composable
fun CyberHudFrameCard(
    modifier: Modifier = Modifier,
    cutCorner: Dp = 14.dp,
    accentColor: Color = IchigoCyan,
    secondaryAccent: Color = com.example.ui.theme.NeonMagenta,
    backgroundColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = CutCornerShape(topStart = cutCorner, bottomEnd = cutCorner, topEnd = 6.dp, bottomStart = 6.dp)
    if (com.example.engine.theme.LocalFrostedGlass.current) {
        // Deluxe: pure frosted glass, no HUD brackets; the accent survives as a faint wash.
        Surface(
            shape = shape,
            color = Color.Transparent,
            modifier = modifier.frostedGlass(shape, tint = accentColor.copy(alpha = 0.05f))
        ) {
            Column(content = content)
        }
        return
    }
    Surface(
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(accentColor.copy(alpha = 0.6f), secondaryAccent.copy(alpha = 0.45f)))
        ),
        modifier = modifier.drawWithContent {
            drawContent()
            val cutPx = cutCorner.toPx()
            val tick = 14.dp.toPx()
            // Top-left cyan HUD bracket
            drawLine(
                color = accentColor,
                start = Offset(cutPx, 1f),
                end = Offset(cutPx + tick, 1f),
                strokeWidth = 2.4f
            )
            // Bottom-right magenta HUD bracket
            drawLine(
                color = secondaryAccent,
                start = Offset(size.width - cutPx - tick, size.height - 1f),
                end = Offset(size.width - cutPx, size.height - 1f),
                strokeWidth = 2.4f
            )
        }
    ) {
        Column(content = content)
    }
}

fun ElementMood.iconVector(): ImageVector = when (this) {
    ElementMood.FIRE -> Icons.Rounded.LocalFireDepartment
    ElementMood.WATER -> Icons.Rounded.WaterDrop
    ElementMood.SHADOW -> Icons.Rounded.NightsStay
    ElementMood.LIGHTNING -> Icons.Rounded.Bolt
}

fun ElementMood.accentColor(): Color = Color(accentHex)

@Composable
fun ElementMoodBadge(
    mood: ElementMood,
    modifier: Modifier = Modifier
) {
    val color = mood.accentColor()
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Icon(
                imageVector = mood.iconVector(),
                contentDescription = mood.displayName,
                tint = color,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = mood.displayName,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ElementMoodChipRow(
    selectedMood: ElementMood?,
    onSelectMood: (ElementMood?) -> Unit,
    includeAllChip: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        if (includeAllChip) {
            FilterChip(
                selected = selectedMood == null,
                onClick = { onSelectMood(null) },
                label = { Text("All Moods", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("element_mood_all")
            )
        }
        ElementMood.entries.forEach { mood ->
            val selected = selectedMood == mood
            val accent = mood.accentColor()
            FilterChip(
                selected = selected,
                onClick = { onSelectMood(if (selected) null else mood) },
                leadingIcon = {
                    Icon(
                        imageVector = mood.iconVector(),
                        contentDescription = null,
                        tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = mood.displayName,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = accent.copy(alpha = 0.18f),
                    selectedLabelColor = accent
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = ObsidianHairlineBorder,
                    selectedBorderColor = accent.copy(alpha = 0.65f)
                ),
                modifier = Modifier.testTag("element_mood_${mood.name.lowercase()}")
            )
        }
    }
}

/**
 * Compact Mini Music Studio Equalizer Card wired to MaginMusicEngine inside the Vault.
 */
@Composable
fun MiniMusicStudioEqualizerCard(
    activeTrack: MusicTrack,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onOpenStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Only animate while music is playing (idle EQ bars are static), and read the phase in the draw
    // phase so the card never recomposes per frame.
    val phaseState = if (isPlaying) {
        rememberInfiniteTransition(label = "mini_music_eq").animateFloat(
            initialValue = 0f,
            targetValue = 6.283f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "eq_phase"
        )
    } else null

    val displayTrack = activeTrack.takeIf { it != MusicTrack.OFF } ?: MusicTrack.NEON_RAIN_LOFI

    CyberHudFrameCard(
        cutCorner = 12.dp,
        accentColor = if (isPlaying) IchigoCyan else ObsidianHairlineBorder,
        backgroundColor = ObsidianCardSurface.copy(alpha = 0.94f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("mini_music_studio_equalizer_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            // Animated EQ bars visualizer
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(nexusCutShape(6.dp))
                    .background(IchigoCyan.copy(alpha = 0.12f))
                    .clickable(onClick = onOpenStudio)
            ) {
                Canvas(modifier = Modifier.size(28.dp)) {
                    val phase = phaseState?.value ?: 0f
                    val barCount = 5
                    val gap = 3.dp.toPx()
                    val barWidth = (size.width - gap * (barCount - 1)) / barCount
                    for (i in 0 until barCount) {
                        val factor = if (isPlaying) {
                            (0.28f + 0.72f * kotlin.math.abs(kotlin.math.sin(phase + i * 0.95f)))
                        } else {
                            0.22f + (i % 3) * 0.12f
                        }
                        val barH = (size.height * factor).coerceAtLeast(4f)
                        val x = i * (barWidth + gap)
                        drawLine(
                            color = if (isPlaying) IchigoCyan else Color(0xFF9CA3AF),
                            start = Offset(x + barWidth / 2f, size.height),
                            end = Offset(x + barWidth / 2f, size.height - barH),
                            strokeWidth = barWidth
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenStudio)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = null,
                        tint = IchigoCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isPlaying) "STUDIO SYNTH ACTIVE" else "MINI MUSIC STUDIO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = IchigoCyan,
                        maxLines = 1
                    )
                }
                Text(
                    text = "${displayTrack.displayName} · ${displayTrack.bpm} BPM",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ObsidianPrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrevTrack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_music_prev_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = ObsidianPrimaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = if (isPlaying) IchigoCyan else Color(0xFF232632),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_music_play_pause_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause synth" else "Play synth",
                            tint = if (isPlaying) Color(0xFF002026) else ObsidianPrimaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onNextTrack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_music_next_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = ObsidianPrimaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * 3D Gacha Card-Flip Random Recall Modal with neon particles & tactile haptics.
 */
@Composable
fun GachaRecallModal(
    memory: MemoryItem,
    onPullAgain: () -> Unit,
    onOpenPin: (MemoryItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var flipped by remember(memory.id) { mutableStateOf(false) }

    LaunchedEffect(memory.id) {
        triggerHapticPulse(context, 15L)
        delay(180)
        flipped = true
        delay(220)
        triggerHapticPulse(context, 15L)
    }

    val rotationY by animateFloatAsState(
        targetValue = if (flipped) 0f else 180f,
        animationSpec = tween(durationMillis = 520, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "gacha_card_flip"
    )
    val spinTransition = rememberInfiniteTransition(label = "gacha_shuriken")
    val shurikenAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "gacha_shuriken_angle"
    )

    val mediaUrl = remember(memory.id, memory.photoUri, memory.youtubeUrl) {
        memory.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(memory.youtubeUrl)
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE609050F))
                .clickable(onClick = onDismiss)
                .padding(24.dp)
                .testTag("gacha_recall_modal")
        ) {
            CyberHudFrameCard(
                cutCorner = 18.dp,
                accentColor = IchigoCyan,
                backgroundColor = Color(0xFF140D22),
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .clickable(enabled = false) {}
                    .graphicsLayer {
                        this.rotationY = rotationY
                        cameraDistance = 14f * density
                    }
            ) {
                if (rotationY > 90f) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                    ) {
                        NarutoShurikenIcon(
                            modifier = Modifier.size(84.dp),
                            tint = ObsidianMemoryAmber,
                            ringGleam = IchigoCyan,
                            rotationDegrees = shurikenAngle
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = ObsidianMemoryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "GACHA MEMORY PULL",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IchigoCyan
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ObsidianPrimaryText)
                            }
                        }

                        if (!mediaUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(mediaUrl).build(),
                                contentDescription = memory.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(nexusCutShape(7.dp))
                            )
                        }

                        Text(
                            text = memory.title.ifBlank { "Vault Memory" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ObsidianPrimaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (memory.content.isNotBlank()) {
                            Text(
                                text = memory.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF9CA3AF),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    triggerHapticPulse(context, 15L)
                                    onPullAgain()
                                },
                                border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gacha_pull_again_btn")
                            ) {
                                Icon(Icons.Rounded.Casino, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pull Again")
                            }
                            Button(
                                onClick = { onOpenPin(memory) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = IchigoCyan,
                                    contentColor = Color(0xFF002026)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gacha_open_pin_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Pin", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 4-Digit Shadow Vault PIN Keypad Dialog (default PIN "0000", supports unlocking or updating PIN).
 */
@Composable
fun ShadowVaultPinDialog(
    expectedPin: String,
    isSettingNewPin: Boolean = false,
    onUnlocked: () -> Unit,
    onSaveNewPin: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        BackHandler(onBack = onDismiss)
        CyberHudFrameCard(
            cutCorner = 16.dp,
            accentColor = Color(0xFFA855F7),
            backgroundColor = Color(0xFF120B20),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("shadow_vault_pin_dialog")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isSettingNewPin) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color(0xFFA855F7)
                    )
                    Text(
                        text = if (isSettingNewPin) "Set New 4-Digit Vault PIN" else "Shadow Vault PIN",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ObsidianPrimaryText
                    )
                }

                Text(
                    text = if (isSettingNewPin) "Choose a 4-digit passcode for private pins"
                    else "Enter 4-digit PIN (default 0000)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9CA3AF),
                    textAlign = TextAlign.Center
                )

                // 4 PIN Dots
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { idx ->
                        val filled = idx < entered.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(if (filled) Color(0xFFA855F7) else Color(0xFF26262C))
                        )
                    }
                }

                AnimatedVisibility(visible = !errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        color = ObsidianYouTubeRed,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("C", "0", "DEL")
                )
                rows.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.forEach { key ->
                            Surface(
                                onClick = {
                                    triggerHapticPulse(context, 12L)
                                    errorMsg = null
                                    when (key) {
                                        "C" -> entered = ""
                                        "DEL" -> if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                        else -> {
                                            if (entered.length < 4) {
                                                val next = entered + key
                                                entered = next
                                                if (next.length == 4) {
                                                    if (isSettingNewPin) {
                                                        onSaveNewPin(next)
                                                    } else if (next == expectedPin) {
                                                        onUnlocked()
                                                    } else {
                                                        errorMsg = "Incorrect PIN — try again"
                                                        entered = ""
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                shape = nexusCutShape(7.dp),
                                color = Color(0xFF1A1C26),
                                border = BorderStroke(1.dp, ObsidianHairlineBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pin_key_$key")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (key == "DEL") {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                            contentDescription = "Backspace",
                                            tint = ObsidianPrimaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Text(
                                            text = key,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = ObsidianPrimaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}
