package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import com.example.ui.components.InkMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.AiOrganizedResult
import com.example.model.AppSettings
import com.example.model.ElementMood
import com.example.model.GoogleSearchMode
import com.example.model.MemoryItem
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.SpaceCategory
import com.example.model.TrendingSuggestion
import com.example.ui.components.CyberHudFrameCard
import com.example.ui.components.ElementMoodChipRow
import com.example.ui.components.GeminiSparkleBotIcon
import com.example.ui.components.GoogleGLogo
import com.example.ui.components.GoogleImageSearchSheet
import com.example.ui.components.GuideTarget
import com.example.ui.components.NarutoShurikenIcon
import com.example.ui.components.registerGuideTarget
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.YtBlue
import com.example.ui.theme.YtRed
import com.example.ui.theme.fontFamilyForPreset
import com.example.util.ReminderPreset
import com.example.util.TimeUtils
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
fun AddMemoryScreen(
    displayName: String,
    avatarUri: String?,
    captureText: String,
    pendingPhotoUri: String?,
    pendingVideoUri: String?,
    pendingYouTubeUrl: String?,
    pendingReminderMillis: Long?,
    spaces: List<SharedList>,
    pendingSpace: SharedList?,
    aiAutoOrganizeEnabled: Boolean,
    isCapturing: Boolean,
    settings: AppSettings,
    trendingSuggestions: List<TrendingSuggestion>,
    previewInsightProvider: (String, Boolean, String?) -> AiOrganizedResult,
    onTextChange: (String) -> Unit,
    onPhotoPicked: (String?) -> Unit,
    onVideoPicked: (String?) -> Unit,
    onYouTubeUrlChange: (String?) -> Unit,
    onSelectSpace: (SharedList?) -> Unit,
    onCreateSpace: (name: String, description: String, accent: SpaceAccent, category: SpaceCategory, collaboratorUid: String?) -> Unit,
    onToggleAi: () -> Unit,
    onCycleFont: () -> Unit,
    onSelectReminderPreset: (ReminderPreset?) -> Unit,
    onSelectReminderMillis: (Long?) -> Unit,
    onApplyTrendingSuggestion: (TrendingSuggestion) -> Unit,
    onSaveMemory: () -> Unit,
    onGoToMemTab: () -> Unit,
    onOpenAssistant: () -> Unit = {},
    onUpdateAvatar: (String) -> Unit,
    onSaveImageMemory: (imageUrl: String, query: String) -> Unit = { _, _ -> },
    onWritingStateChange: (Boolean) -> Unit = {},
    pendingElementMood: ElementMood? = null,
    onSelectElementMood: (ElementMood?) -> Unit = {},
    pendingShadowVault: Boolean = false,
    onToggleShadowVault: (Boolean) -> Unit = {},
    duplicateYouTubePin: MemoryItem? = null,
    onOpenDuplicatePin: (MemoryItem) -> Unit = {},
    onDismissDuplicateGuard: () -> Unit = {},
    clipboardDetectedUrl: String? = null,
    onUseClipboardUrl: () -> Unit = {},
    onDismissClipboardUrl: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val activeFontFamily = remember(settings.fontStylePreset) {
        fontFamilyForPreset(settings.fontStylePreset)
    }

    var isComposerExpanded by rememberSaveable { mutableStateOf(false) }
    var showLeftMediaMenu by remember { mutableStateOf(false) }
    var showYouTubeField by remember(pendingYouTubeUrl) { mutableStateOf(!pendingYouTubeUrl.isNullOrBlank()) }
    var youtubeInput by remember(pendingYouTubeUrl) { mutableStateOf(pendingYouTubeUrl.orEmpty()) }
    var activeGoogleLaunch by remember { mutableStateOf<Pair<String, GoogleSearchMode>?>(null) }
    var showGoogleSearchChoice by remember { mutableStateOf(false) }

    LaunchedEffect(isComposerExpanded) {
        onWritingStateChange(isComposerExpanded)
    }
    DisposableEffect(Unit) {
        onDispose { onWritingStateChange(false) }
    }

    // Voice dictation state for microphone button
    var isListening by remember { mutableStateOf(false) }
    var partialSpeech by remember { mutableStateOf("") }
    var speechHint by remember { mutableStateOf<String?>(null) }
    val latestCaptureText by rememberUpdatedState(captureText)

    BackHandler(enabled = isComposerExpanded) {
        isComposerExpanded = false
    }

    fun appendSpokenText(spoken: String) {
        val cleaned = spoken.trim()
        if (cleaned.isEmpty()) return
        val base = latestCaptureText.trimEnd()
        val combined = if (base.isEmpty()) cleaned else "$base $cleaned"
        onTextChange(combined)
        isComposerExpanded = true
        speechHint = null
    }

    val voiceActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val transcript = matches?.firstOrNull().orEmpty()
            if (transcript.isNotBlank()) {
                appendSpokenText(transcript)
            }
        }
    }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        } else {
            null
        }
    }

    DisposableEffect(speechRecognizer) {
        if (speechRecognizer != null) {
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    partialSpeech = ""
                    speechHint = "Listening…"
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    isListening = false
                    partialSpeech = ""
                    speechHint = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that — tap mic to try again."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                        else -> "Voice input unavailable right now."
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = list?.firstOrNull().orEmpty()
                    partialSpeech = ""
                    if (spoken.isNotBlank()) {
                        appendSpokenText(spoken)
                    } else {
                        speechHint = null
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        partialSpeech = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        onDispose {
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
        }
    }

    fun startSpeechCapture() {
        speechHint = null
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a memory or reminder…")
        }
        if (speechRecognizer != null) {
            try {
                isListening = true
                speechRecognizer.startListening(intent)
                return
            } catch (_: SecurityException) {
                isListening = false
            } catch (_: Exception) {
                isListening = false
            }
        }
        try {
            voiceActivityLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            isListening = false
            speechHint = "Speech recognition service not available on this device."
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSpeechCapture()
        } else {
            speechHint = "Allow microphone access to dictate memories."
        }
    }

    fun onMicButtonClick() {
        showLeftMediaMenu = false
        if (isListening) {
            isListening = false
            partialSpeech = ""
            speechHint = null
            runCatching { speechRecognizer?.stopListening() }
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startSpeechCapture()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPhotoPicked(uri.toString())
            isComposerExpanded = true
            showLeftMediaMenu = false
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onVideoPicked(uri.toString())
            isComposerExpanded = true
            showLeftMediaMenu = false
        }
    }

    val hasAnyMedia = !pendingPhotoUri.isNullOrBlank() || !pendingVideoUri.isNullOrBlank()
    val canSave = (captureText.isNotBlank() || hasAnyMedia || !pendingYouTubeUrl.isNullOrBlank()) && !isCapturing

    // 650ms typing pause debounce before evaluating live AI suggestions
    var settledCaptureText by remember { mutableStateOf(captureText) }
    LaunchedEffect(captureText) {
        if (captureText.isBlank()) {
            settledCaptureText = ""
        } else {
            delay(650L)
            settledCaptureText = captureText
        }
    }

    val liveInsight = remember(settledCaptureText, pendingPhotoUri, pendingVideoUri, pendingYouTubeUrl) {
        previewInsightProvider(settledCaptureText, hasAnyMedia, pendingYouTubeUrl)
    }

    val sparkleScale = if (settings.reducedMotion) {
        1f
    } else {
        val pulseTransition = rememberInfiniteTransition(label = "assistant_badge_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = InkMotion.EaseInOut),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sparkle_scale"
        ).value
    }

    val conversationalFeedback = remember(
        settledCaptureText,
        pendingPhotoUri,
        pendingVideoUri,
        pendingYouTubeUrl,
        pendingReminderMillis,
        liveInsight,
        displayName
    ) {
        when {
            !pendingVideoUri.isNullOrBlank() && settledCaptureText.isBlank() ->
                "Video ready. Tap the writing bar to add context or save."
            !pendingPhotoUri.isNullOrBlank() && settledCaptureText.isBlank() ->
                "Image attached. Tap the writing bar to add context or save."
            !pendingYouTubeUrl.isNullOrBlank() && settledCaptureText.isBlank() ->
                "YouTube link linked cleanly. Ready to save into Memory."
            settledCaptureText.isBlank() ->
                "Ready, ${displayName.ifBlank { "Creator" }}. Tap below to write or search."
            else -> buildString {
                append("${liveInsight.category.displayName}")
                if (liveInsight.tags.isNotEmpty()) {
                    append(" • ")
                    append(liveInsight.tags.take(3).joinToString(" ") { "#$it" })
                }
                append(" · ${liveInsight.aiNote}")
            }
        }
    }

    // Hero ink-writing cycling suggestion state
    var suggestionIdx by rememberIntStateOfCompat(trendingSuggestions.size)
    val inkProgress = remember { Animatable(0f) }
    val suggestionAlpha = remember { Animatable(0f) }

    LaunchedEffect(trendingSuggestions, settings.aiTrendingSuggestions, settings.reducedMotion) {
        if (!settings.aiTrendingSuggestions || trendingSuggestions.isEmpty()) return@LaunchedEffect
        while (true) {
            if (settings.reducedMotion) {
                inkProgress.snapTo(1f)
                suggestionAlpha.snapTo(1f)
                delay(4200L)
            } else {
                inkProgress.snapTo(0f)
                suggestionAlpha.snapTo(1f)
                inkProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 900, easing = InkMotion.EaseOut)
                )
                delay(3200L)
                suggestionAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 420, easing = InkMotion.EaseIn)
                )
                delay(300L)
            }
            suggestionIdx = (suggestionIdx + 1) % trendingSuggestions.size
        }
    }

    val currentSuggestion = trendingSuggestions.getOrNull(
        if (trendingSuggestions.isEmpty()) 0 else suggestionIdx % trendingSuggestions.size
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Borderless Studio Layout sitting cleanly on the atmospheric backdrop
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. TOP EDGE METADATA (Shrunk & pushed cleanly to outer left/right edges, zero heavy border)
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .registerGuideTarget(GuideTarget.MAGIN_ASSISTANT)
                    .absEditable("add.feedback", "AI feedback card").testTag("add_top_gemini_feedback_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Shrunk left badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .scale(sparkleScale)
                        ) {
                            GeminiSparkleBotIcon(size = 15.dp)
                        }
                        Text(
                            text = "Magin Assistant",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                        )
                    }

                    // Shrunk right controls (Auto AI + Full AI)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = onToggleAi,
                            shape = RoundedCornerShape(50),
                            color = if (aiAutoOrganizeEnabled) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Toggle Auto-Organize",
                                    tint = if (aiAutoOrganizeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = if (aiAutoOrganizeEnabled) "Auto AI" else "Manual",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (aiAutoOrganizeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenAssistant,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.testTag("plus_open_fullscreen_ai_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Full AI",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Open Full-Screen Gemini AI",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }

                // ENLARGED HERO CENTERPIECE: AI Daily Suggestion / Writing Prompt (No Codex, No Heavy Box Border)
                if (settings.aiTrendingSuggestions && currentSuggestion != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(nexusCutShape(10.dp))
                            .clickable {
                                onApplyTrendingSuggestion(currentSuggestion)
                                isComposerExpanded = true
                            }
                            .padding(horizontal = 6.dp, vertical = 10.dp)
                            .alpha(suggestionAlpha.value.coerceIn(0f, 1f))
                            .testTag("ink_cycling_suggestion")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawWithContent {
                                    clipRect(right = size.width * inkProgress.value.coerceIn(0f, 1f)) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = currentSuggestion.title,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFamily = activeFontFamily,
                                        fontSize = 23.sp,
                                        lineHeight = 30.sp
                                    ),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = currentSuggestion.body,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = activeFontFamily,
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Subtle live assistant status line (quiet & focused)
                AnimatedContent(
                    targetState = conversationalFeedback,
                    transitionSpec = {
                        com.example.ui.components.InkTransitions.swap()
                    },
                    label = "assistant_feedback_transition"
                ) { feedbackText ->
                    Text(
                        text = feedbackText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = activeFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (liveInsight.suggestedReminderMillis != null && pendingReminderMillis == null && captureText.isNotBlank()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            onClick = { onSelectReminderMillis(liveInsight.suggestedReminderMillis) },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Set recall: ${liveInsight.suggestedReminderLabel ?: "Scheduled"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Bottom edge controls pushed to outer left & right (smallest profile)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onCycleFont)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("plus_switch_font_btn")
                    ) {
                        Text(
                            text = settings.fontStylePreset.badge,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = activeFontFamily),
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = settings.fontStylePreset.displayName,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
                        )
                    }

                    if (pendingReminderMillis != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = TimeUtils.formatReminderRelative(pendingReminderMillis),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 2. CYBER HUD CAPTURE BAR + CLIPBOARD/DUPLICATE GUARD
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedVisibility(visible = !clipboardDetectedUrl.isNullOrBlank() && pendingYouTubeUrl != clipboardDetectedUrl, enter = com.example.ui.components.InkTransitions.expand(), exit = com.example.ui.components.InkTransitions.shrink()) {
                    CyberHudFrameCard(
                        cutCorner = 10.dp,
                        accentColor = IchigoCyan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clipboard_youtube_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = IchigoCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "YouTube link on clipboard",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    triggerHapticPulse(context, 15L)
                                    onUseClipboardUrl()
                                    isComposerExpanded = true
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Pin Link", fontWeight = FontWeight.Bold, color = IchigoCyan)
                            }
                            IconButton(onClick = onDismissClipboardUrl, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss clipboard link", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = duplicateYouTubePin != null, enter = com.example.ui.components.InkTransitions.expand(), exit = com.example.ui.components.InkTransitions.shrink()) {
                    duplicateYouTubePin?.let { dup ->
                        CyberHudFrameCard(
                            cutCorner = 10.dp,
                            accentColor = ObsidianMemoryAmber,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("duplicate_youtube_guard_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = ObsidianMemoryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Already in Vault: ${dup.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ObsidianMemoryAmber,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { onOpenDuplicatePin(dup) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Jump", fontWeight = FontWeight.Bold, color = IchigoCyan)
                                }
                                IconButton(onClick = onDismissDuplicateGuard, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss duplicate warning", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                CyberHudFrameCard(
                    cutCorner = 16.dp,
                    accentColor = IchigoCyan,
                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.84f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .registerGuideTarget(GuideTarget.UNIFIED_CAPTURE_BAR)
                        .absEditable("add.input", "Add input bar").testTag("plus_unified_input_bar")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        // Left Input Logo (⊕) -> Add Images / Add Videos
                        IconButton(
                            onClick = { showLeftMediaMenu = !showLeftMediaMenu },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showLeftMediaMenu) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .registerGuideTarget(GuideTarget.MEDIA_ATTACH)
                                .testTag("plus_left_media_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddCircleOutline,
                                contentDescription = "Add images or videos",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(23.dp)
                            )
                        }

                        // Merged Writing & Google Search trigger -> Expands Full-Screen Writing Studio
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(nexusCutShape(13.dp))
                                .clickable {
                                    showLeftMediaMenu = false
                                    isComposerExpanded = true
                                }
                                .padding(horizontal = 10.dp, vertical = 14.dp)
                                .testTag("plus_center_input_trigger")
                        ) {
                            val summaryText = when {
                                captureText.isNotBlank() -> captureText.lineSequence().firstOrNull().orEmpty()
                                !pendingPhotoUri.isNullOrBlank() -> "Photo attached — tap to write…"
                                !pendingVideoUri.isNullOrBlank() -> "Video attached — tap to write…"
                                !pendingYouTubeUrl.isNullOrBlank() -> "YouTube linked — tap to edit…"
                                else -> "Tap to write or search…"
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = activeFontFamily),
                                color = if (captureText.isNotBlank() || hasAnyMedia) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Voice Dictation Microphone Button (48.dp+ touch target)
                        IconButton(
                            onClick = {
                                triggerHapticPulse(context, 15L)
                                onMicButtonClick()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isListening) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                    else Color.Transparent
                                )
                                .testTag("composer_mic_button")
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                                contentDescription = if (isListening) "Stop voice input" else "Start voice dictation",
                                tint = if (isListening) YtRed else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Live listening / voice feedback indicator
                AnimatedVisibility(visible = isListening || speechHint != null, enter = com.example.ui.components.InkTransitions.expand(), exit = com.example.ui.components.InkTransitions.shrink()) {
                    Surface(
                        shape = nexusCutShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (isListening) YtRed else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    partialSpeech.isNotBlank() -> "Hearing: $partialSpeech"
                                    speechHint != null -> speechHint!!
                                    else -> "Listening for voice input…"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Compact Left Popup Menu: Add Images | Add Videos
                AnimatedVisibility(
                    visible = showLeftMediaMenu,
                    enter = com.example.ui.components.InkTransitions.expand(),
                    exit = com.example.ui.components.InkTransitions.shrink()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                imagePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = nexusCutShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_tab_pick_photo")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                tint = YtBlue,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Add Images", fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = {
                                videoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            shape = nexusCutShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_tab_pick_video")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = null,
                                tint = YtRed,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Add Videos", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 3. BOTTOM: Small Subtle Watermark-Style "Go to Memory tab" Link
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onGoToMemTab
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .alpha(0.38f)
                    .testTag("go_to_mem_tab_btn")
            ) {
                Text(
                    text = "Go to Memory tab",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        letterSpacing = 0.6.sp
                    ),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Go to Memory tab",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        // FULL-SCREEN WRITING STUDIO OVERLAY
        val studioEasing = InkMotion.EaseOut // ink settle, no mechanical overshoot
        AnimatedVisibility(
            visible = isComposerExpanded,
            enter = if (settings.reducedMotion) {
                fadeIn(tween(120))
            } else {
                fadeIn(tween(260, easing = InkMotion.EaseOut)) + scaleIn(tween(560, easing = studioEasing), initialScale = 0.94f)
            },
            exit = if (settings.reducedMotion) {
                fadeOut(tween(100))
            } else {
                fadeOut(tween(180, easing = InkMotion.EaseIn)) + scaleOut(tween(220, easing = InkMotion.EaseIn), targetScale = 0.97f)
            }
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .fillMaxSize()
                    .absEditable("add.composer", "Composer card").testTag("add_middle_composer_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    // Top Bar: Slightly Enlarged Top-Left 'X' Close Button + Font Switch
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            onClick = { isComposerExpanded = false },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .size(50.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("writing_studio_close_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close writing studio",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                onClick = onCycleFont,
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = settings.fontStylePreset.badge,
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = activeFontFamily),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = settings.fontStylePreset.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Attached Photo / Video previews if present
                    if (!pendingPhotoUri.isNullOrBlank()) {
                        val photoRequest = remember(pendingPhotoUri, context) {
                            ImageRequest.Builder(context).data(pendingPhotoUri).build()
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp)
                        ) {
                            AsyncImage(
                                model = photoRequest,
                                contentDescription = "Selected memory picture",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(nexusCutShape(10.dp))
                            )
                            IconButton(
                                onClick = { onPhotoPicked(null) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove picture",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (!pendingVideoUri.isNullOrBlank()) {
                        Surface(
                            shape = nexusCutShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = YtRed,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = "Gallery Video Attached",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                IconButton(onClick = { onVideoPicked(null) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove video")
                                }
                            }
                        }
                    }

                    // Spacious Full-Height Writing Area (Enlarged Writing Bar)
                    OutlinedTextField(
                        value = captureText,
                        onValueChange = onTextChange,
                        placeholder = {
                            Text(
                                text = "Write notes, quotes, thoughts, or paste a link…",
                                fontFamily = activeFontFamily,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = activeFontFamily,
                            fontSize = 18.sp,
                            lineHeight = 27.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f),
                            focusedBorderColor = IchigoCyan.copy(alpha = 0.55f),
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = IchigoCyan
                        ),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        shape = nexusCutShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("add_memory_text_input")
                    )

                    if (showYouTubeField) {
                        OutlinedTextField(
                            value = youtubeInput,
                            onValueChange = {
                                youtubeInput = it
                                onYouTubeUrlChange(it)
                            },
                            label = { Text("YouTube Link (optional)") },
                            placeholder = { Text("https://youtu.be/... or @handle") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = {
                                    youtubeInput = ""
                                    onYouTubeUrlChange(null)
                                    showYouTubeField = false
                                }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove link")
                                }
                            },
                            shape = nexusCutShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Element Mood Selector & Shadow Vault Lock
                    ElementMoodChipRow(
                        selectedMood = pendingElementMood,
                        onSelectMood = onSelectElementMood,
                        includeAllChip = false
                    )

                    // Quick Chips Row: Attach Media + YouTube Link + Remind Tomorrow + Shadow Vault
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = pendingShadowVault,
                            onClick = { onToggleShadowVault(!pendingShadowVault) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (pendingShadowVault) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    tint = if (pendingShadowVault) Color(0xFFA855F7) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (pendingShadowVault) "Shadow Locked" else "Shadow Vault") },
                            modifier = Modifier.testTag("studio_shadow_vault_chip")
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                imagePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = YtBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Photo") }
                        )
                        if (!showYouTubeField) {
                            FilterChip(
                                selected = false,
                                onClick = { showYouTubeField = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircle,
                                        contentDescription = null,
                                        tint = YtRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("YouTube Link") }
                            )
                        }
                        FilterChip(
                            selected = pendingReminderMillis != null,
                            onClick = {
                                onSelectReminderPreset(
                                    if (pendingReminderMillis == null) ReminderPreset.TOMORROW_MORNING else null
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = { Text(if (pendingReminderMillis == null) "Remind Tomorrow" else "Clear Recall") }
                        )
                    }

                    // Bottom Action Row: Glowing 4-pt Shuriken "Save to Memory" & Google "G" Logo
                    val saveSpinTransition = rememberInfiniteTransition(label = "save_shuriken_spin")
                    val saveSpinDegrees by saveSpinTransition.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
                        label = "save_shuriken_deg"
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                triggerHapticPulse(context, 15L)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                isComposerExpanded = false
                                onSaveMemory()
                            },
                            enabled = canSave,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            ),
                            shape = nexusCutShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .absEditable("add.save", "Save button").testTag("add_tab_save_button")
                        ) {
                            if (isCapturing) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                NarutoShurikenIcon(
                                    modifier = Modifier.size(19.dp),
                                    tint = Color.White,
                                    ringGleam = IchigoCyan,
                                    rotationDegrees = if (settings.reducedMotion) 0f else saveSpinDegrees
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Save to Memory", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        Surface(
                            onClick = { showGoogleSearchChoice = true },
                            shape = nexusCutShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .size(width = 58.dp, height = 52.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("writing_studio_google_search_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                GoogleGLogo(size = 24.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGoogleSearchChoice) {
        val searchSeed = captureText.trim().take(80).ifBlank { "inspiration" }
        AlertDialog(
            onDismissRequest = { showGoogleSearchChoice = false },
            icon = { GoogleGLogo(size = 28.dp) },
            title = {
                Text(
                    text = "Search with Google",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Choose what to search in Google:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            showGoogleSearchChoice = false
                            activeGoogleLaunch = searchSeed to GoogleSearchMode.IMAGE_SEARCH
                        },
                        shape = nexusCutShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("google_choice_image_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Image", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showGoogleSearchChoice = false
                            activeGoogleLaunch = searchSeed to GoogleSearchMode.WEB_SEARCH
                        },
                        shape = nexusCutShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("google_choice_text_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Text", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showGoogleSearchChoice = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    activeGoogleLaunch?.let { (query, mode) ->
        GoogleImageSearchSheet(
            initialQuery = query,
            searchEngine = settings.searchEngine,
            searchMode = mode,
            onAttachReferenceToMemory = { searchedQuery, pageUrl ->
                val noteAppend = buildString {
                    if (captureText.isNotBlank()) {
                        append(captureText.trim())
                        append("\n\n")
                    }
                    append("Google reference: $searchedQuery")
                    if (!pageUrl.isNullOrBlank()) {
                        append("\n$pageUrl")
                    }
                }
                onTextChange(noteAppend)
                isComposerExpanded = true
            },
            onSaveImageToMemory = { imageUrl, searchedQuery ->
                onSaveImageMemory(imageUrl, searchedQuery)
            },
            onDismiss = { activeGoogleLaunch = null }
        )
    }
}

@Composable
private fun rememberIntStateOfCompat(sizeKey: Int) = remember(sizeKey) { mutableIntStateOf(0) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateSpaceDialog(
    onCreate: (name: String, description: String, accent: SpaceAccent, category: SpaceCategory, collaboratorUid: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var collaboratorUid by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SpaceCategory.PERSONAL) }
    var selectedAccent by remember { mutableStateOf(SpaceAccent.FOREST) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Album / Space", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Album name") },
                    placeholder = { Text("e.g. Family Recipes, Trip Photos") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_space_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SpaceCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.displayName) }
                        )
                    }
                }
                Text(
                    text = "Accent",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SpaceAccent.entries.forEach { accent ->
                        FilterChip(
                            selected = selectedAccent == accent,
                            onClick = { selectedAccent = accent },
                            label = { Text(accent.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = collaboratorUid,
                    onValueChange = { collaboratorUid = it },
                    label = { Text("Collaborator User ID (optional)") },
                    placeholder = { Text("Paste friend's User ID from Account") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        name.trim(),
                        description.trim(),
                        selectedAccent,
                        selectedCategory,
                        collaboratorUid.trim().ifBlank { null }
                    )
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White),
                modifier = Modifier.testTag("create_space_confirm_btn")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
