package com.example

import android.content.Context
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import com.example.util.PipController
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.CredentialManager
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.RecallAiService
import com.example.auth.AuthScreen
import com.example.auth.NeonInkWelcomeOverlay
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOut
import com.example.core.configureAppCheck
import com.example.data.LocalVaultStore
import com.example.data.RecallRepository
import com.example.data.SettingsRepository
import com.example.model.AppSettings
import com.example.model.AppThemeMode
import com.example.model.MusicTrack
import com.example.ui.RecallViewModel
import com.example.ui.screens.RecallHomeScreen
import com.example.ui.theme.RecallTheme
import com.example.util.MaginMusicEngine
import com.example.util.ProceduralAmbientMixer
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Immutable
data class IncomingSharePayload(
    val id: Long,
    val title: String?,
    val text: String?,
    val imageUri: String?
)

class MainActivity : ComponentActivity() {
    private val incomingShareFlow = MutableStateFlow<IncomingSharePayload?>(null)
    private val incomingChatPeerFlow = MutableStateFlow<String?>(null)

    /** Native consent sheet for the YouTube scope (one tap after the Google sign-in). */
    private val youTubeConsent = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { res -> com.example.auth.YouTubeAuth.onConsentResult(this, res.data) }

    /** Browsers and Android both expect audio to start from a gesture: the first tap unlocks voices. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) runCatching { com.example.voice.NeuralVoice.unlock() }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureAppCheck(this, intent)
        // AbsoluteMagin: the root engine boots every branch (Theme/Text now, the rest after the first frame).
        runCatching { com.example.engine.Experimental.init(this) }
        runCatching { com.example.engine.AbsoluteMagin.boot(this) }
        // Theme palette before the first frame (no colour flash); refresh-rate request + quality tier watcher.
        runCatching { com.example.engine.theme.ThemeEngine.ensure(this) }
        runCatching { com.example.engine.anim.AnimationEngine.attach(this) }
        com.example.core.telemetry.Telemetry.init(this)
        com.example.core.telemetry.Announcements.init(this)
        com.example.core.telemetry.OwnerAccess.init(this)
        // v-2:2 Ops: remote switches (last saved copy first, then refreshed from Supabase).
        runCatching { com.example.engine.ops.RemoteConfig.init(this) }
        // v-2:2 Cinema: fetch the film in the background on Wi-Fi (no longer inside the APK).
        runCatching { com.example.engine.cinema.FilmStore.ensure(this) }
        // v-2:2 Sound: audio focus + unplug pause + ducking.
        runCatching { com.example.engine.sound.SoundFocus.attach(this) }
        runCatching { com.example.engine.settings.MediaPrefs.init(this)
        com.example.core.net.NetGuard.init(this) }
        // Absolution Director (Theme engine admin level): published design + owner's working copy.
        runCatching { com.example.engine.studio.StudioEngine.ensure(this) }
        com.example.ai.AiKeyStore.init(this)
        com.example.voice.GroqTts.attach(this)
        com.example.ai.magin.MaginX.init(this)
        // Progression, skins, vault + live arcade hub (all cheap prefs reads).
        runCatching {
            com.example.social.XpLedger.init(this)
            com.example.social.Skins.init(this)
            com.example.social.VaultStore.init(this)
            com.example.ui.chat.ChatImpact.attach(this)
            com.example.ui.chat.MaginCheer.attach(this)
            com.example.social.ArcadeHub.start(this)
        }
        // Planner: arm the 7:30 morning briefing (inexact daily alarm, on by default).
        runCatching { com.example.engine.planner.MorningBriefing.schedule(this) }
        // Gun.js mesh: account-bound sync of chats, profile, Aura, XP, Vault + MAGIN-X memory.
        runCatching { com.example.mesh.MeshSync.start(this) }
        runCatching { com.example.ai.magin.MaginMemoryCloud.start(this) }
        com.example.util.NotificationHelper.createNotificationChannels(this)
        try {
            CookieManager.getInstance().setAcceptCookie(true)
        } catch (_: Exception) {
        }
        parseIncomingShareIntent(intent)
        setupPictureInPicture()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        applyImmersiveFullscreen()

        runCatching {
            // 🎙️ Neural voices (on by default, unlocked by the first tap).
            com.example.voice.VoiceQueueManager.attach(this)
            com.example.auth.YouTubeAuth.consentLauncher = { sender ->
                youTubeConsent.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build())
            }
            com.example.auth.YouTubeAuth.init(this)
            // Already signed in: refresh the YouTube token silently (no UI) so playlists stay fresh.
            if (runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)) {
                com.example.auth.YouTubeAuth.connectAfterSignIn(this, allowUi = false)
            }
        }
        // Motion Lab: one speed dial for every Compose animation (must be installed before setContent).
        runCatching {
            com.example.engine.anim.AbsMotionScale.app = com.example.engine.studio.StudioEngine.pack.value.motion.durationScale
            com.example.engine.anim.AbsMotionScale.install(this)
        }
        lifecycleScope.launch {
            com.example.engine.studio.StudioEngine.pack.collect {
                com.example.engine.anim.AbsMotionScale.app = it.motion.durationScale
                // Director ▸ Theme colours re-colour the whole Deluxe theme.
                com.example.engine.theme.ThemeEngine.setTweak(it.theme)
            }
        }
        lifecycleScope.launch {
            kotlinx.coroutines.delay(2500)
            runCatching { com.example.engine.studio.StudioEngine.refreshPublished() }
        }
        setContent {
            val pendingShare by incomingShareFlow.collectAsStateWithLifecycle()
            val pendingChatPeer by incomingChatPeerFlow.collectAsStateWithLifecycle()
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                AppContent(
                    incomingShare = pendingShare,
                    onShareConsumed = { incomingShareFlow.value = null },
                    incomingChatPeer = pendingChatPeer,
                    onChatPeerConsumed = { incomingChatPeerFlow.value = null }
                )
                // Owner broadcasts ("📣 New update!") float over everything, shown once per phone.
                com.example.core.telemetry.AnnouncementOverlay()
                // Experimental → Performance HUD (renders nothing unless switched on).
                com.example.engine.ui.PerfHud()
                // ⚔️ Battle Arcade: a started match opens full-screen from anywhere in the app.
                com.example.ui.components.ArcadeHost()
                // Google OAuth WebView fallback (only when no browser can take the deep link).
                com.example.auth.YouTubeAuthFallbackHost()
                // 🎬 ABSOLUTION trailer: auto-plays on first launch, replayable from the Messages header.
                com.example.ui.cinema.TrailerHost()
            }
        }
        // Hidden WebView host for MAGIN-X's offline Transformers.js core.
        (findViewById<android.view.View>(android.R.id.content) as? android.view.ViewGroup)?.let {
            com.example.ai.magin.MaginX.attachHost(it)
        }
    }

    // ---------------------------------------------------------------- Picture-in-Picture

    private val pipEnterRequest: () -> Boolean = { enterVideoPictureInPicture() }

    private fun isPipSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    override fun onResume() {
        super.onResume()
        // Developer options "Animator duration scale" / Remove animations may have changed while away.
        runCatching { com.example.engine.anim.AbsMotionScale.refreshSystem(this) }
    }

    private fun setupPictureInPicture() {
        PipController.isSupported = isPipSupported()
        PipController.enterRequest = pipEnterRequest
        if (!isPipSupported()) return
        // Android 12+: let the system animate straight into PiP when the user leaves the app while a
        // video is playing (and turn that off again when no video is active).
        lifecycleScope.launch {
            snapshotFlow { PipController.hasActiveVideo to PipController.videoAspectRatio }.collect {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching { setPictureInPictureParams(buildPipParams()) }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(): PictureInPictureParams {
        // Portrait videos get a portrait PiP window (Android allows 1:2.39 … 2.39:1).
        val ratio = PipController.videoAspectRatio.coerceIn(0.42f, 2.39f)
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(PipController.hasActiveVideo)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    /** Opens the resizable system PiP window with the active video. */
    private fun enterVideoPictureInPicture(): Boolean {
        if (!isPipSupported() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching { enterPictureInPictureMode(buildPipParams()) }.getOrDefault(false)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 8–11 have no auto-enter, so enter PiP manually when the user presses Home.
        if (PipController.hasActiveVideo && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterVideoPictureInPicture()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipController.isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            setSystemBarsVisible(false)
        } else if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            // The PiP window was swiped away / closed: stop the video instead of playing invisibly.
            PipController.requestPause()
        }
    }

    override fun onStart() {
        super.onStart()
        com.example.core.telemetry.Telemetry.onForeground()
    }

    override fun onStop() {
        super.onStop()
        com.example.core.telemetry.Telemetry.onBackground()
        val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
        if (!inPip) {
            if (PipController.isInPipMode) PipController.isInPipMode = false
            // App went to the background without a PiP window: pause the mini player.
            if (PipController.hasActiveVideo) PipController.requestPause()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.example.engine.AbsoluteMagin.trim(level)
    }

    override fun onDestroy() {
        if (PipController.enterRequest === pipEnterRequest) PipController.enterRequest = null
        super.onDestroy()
        runCatching { com.example.engine.anim.AnimationEngine.detach(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIncomingShareIntent(intent)
    }

    private fun parseIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                @Suppress("DEPRECATION")
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val imgStr = streamUri?.toString()
                if (!subject.isNullOrBlank() || !sharedText.isNullOrBlank() || !imgStr.isNullOrBlank()) {
                    incomingShareFlow.value = IncomingSharePayload(
                        id = System.nanoTime(),
                        title = subject,
                        text = sharedText,
                        imageUri = imgStr
                    )
                }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (com.example.auth.YouTubeAuth.isCallback(data)) {
                    // com.absolution.app://login-callback#access_token=…&provider_token=…
                    com.example.auth.YouTubeAuth.handleCallback(this, data)
                } else if (data.scheme == "absolution" && data.host == "share") {
                    val title = data.getQueryParameter("title")
                    val text = listOfNotNull(
                        data.getQueryParameter("text"),
                        data.getQueryParameter("url")
                    ).filter { it.isNotBlank() }.joinToString("\n")
                    if (!title.isNullOrBlank() || text.isNotBlank()) {
                        incomingShareFlow.value = IncomingSharePayload(
                            id = System.nanoTime(),
                            title = title,
                            text = text,
                            imageUri = null
                        )
                    }
                } else if (data.scheme == "absolution" && data.host == "chat") {
                    // absolution://chat?user=<chat id> opens a direct chat with that user.
                    val peer = data.getQueryParameter("user")?.trim()
                    if (!peer.isNullOrBlank()) {
                        incomingChatPeerFlow.value = peer
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    private fun applyImmersiveFullscreen() {
        setSystemBarsVisible(false)
    }

    fun setSystemBarsVisible(visible: Boolean) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
fun AppContent(
    incomingShare: IncomingSharePayload? = null,
    onShareConsumed: () -> Unit = {},
    incomingChatPeer: String? = null,
    onChatPeerConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember(context) { SettingsRepository(context.applicationContext) }
    // Startup-glitch fix: previously the first frames were composed with *default* AppSettings while
    // DataStore was still loading. Guests saw the sign-in screen flash, the theme jumped, and the
    // welcome overlay appeared/disappeared (and the ViewModel was rebuilt) once the real values landed.
    // Now we hold a plain splash-coloured frame (same colour as the window background, so it is
    // invisible) for the few milliseconds it takes to read the persisted settings.
    val loadedSettings by remember(settingsRepo) {
        settingsRepo.settingsFlow.map<AppSettings, AppSettings?> { it }
    }.collectAsStateWithLifecycle(initialValue = null)
    val appSettings = loadedSettings ?: AppSettings()
    if (loadedSettings == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color(0xFF14040D))
        )
        return
    }

    val isSystemDark = isSystemInDarkTheme()
    val isDarkTheme = when (appSettings.themeMode) {
        AppThemeMode.CLEAN_LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemDark
        AppThemeMode.DELUXE,
        AppThemeMode.ICHIGO_NEON,
        AppThemeMode.YOUTUBE_DARK,
        AppThemeMode.AMOLED_BLACK -> true
    }

    RecallTheme(
        themeMode = appSettings.themeMode,
        accentPalette = appSettings.accentPalette,
        fontScalePreset = appSettings.fontScalePreset,
        darkTheme = isDarkTheme
    ) {
        val isFirebaseInitialized = remember(context) {
            try {
                FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
            } catch (_: Exception) {
                false
            }
        }

        var currentUser by remember {
            mutableStateOf<FirebaseUser?>(
                if (isFirebaseInitialized) {
                    try {
                        Firebase.auth.currentUser
                    } catch (_: Exception) {
                        null
                    }
                } else null
            )
        }

        if (isFirebaseInitialized) {
            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }
        }

        val user = currentUser
        val inGuestMode = user == null && appSettings.guestModeEnabled

        if (user == null && !inGuestMode) {
            AuthScreen(
                settings = appSettings,
                onAuthSuccess = { preferredName, preferredAvatarUri ->
                    try {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().flush()
                    } catch (_: Exception) {
                    }
                    scope.launch {
                        settingsRepo.updateGuestProfile(
                            displayName = preferredName.ifBlank { null },
                            avatarUri = preferredAvatarUri
                        )
                        settingsRepo.setGuestModeEnabled(false)
                    }
                    if (isFirebaseInitialized) {
                        currentUser = Firebase.auth.currentUser
                    }
                },
                onContinueAsGuest = { chosenName, chosenAvatarUri ->
                    scope.launch {
                        settingsRepo.enterGuestMode(chosenName, chosenAvatarUri)
                    }
                }
            )
            return@RecallTheme
        }

        val resolvedUid = user?.uid ?: "local_guest"
        val resolvedName = if (user != null) {
            user.displayName?.takeIf { it.isNotBlank() }
                ?: appSettings.guestDisplayName.takeIf { it != "Creator" }
                ?: user.email?.substringBefore("@")
                ?: "Creator"
        } else {
            appSettings.guestDisplayName.ifBlank { "Creator" }
        }
        val resolvedAvatarUri = appSettings.guestAvatarUri ?: user?.photoUrl?.toString()

        val credentialManager = remember(context) { CredentialManager.create(context) }
        var showLaunchWelcome by rememberSaveable(resolvedUid) {
            mutableStateOf(appSettings.showWelcomeOnLaunch)
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, appSettings.ambientRainVolume, appSettings.ambientVinylVolume, appSettings.ambientCyberVolume) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    MaginMusicEngine.pauseOnBackground()
                    ProceduralAmbientMixer.pauseOnBackground()
                } else if (event == Lifecycle.Event.ON_RESUME) {
                    ProceduralAmbientMixer.resumeIfConfigured(
                        appSettings.ambientRainVolume,
                        appSettings.ambientVinylVolume,
                        appSettings.ambientCyberVolume
                    )
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        LaunchedEffect(resolvedUid) {
            val persisted = settingsRepo.settingsFlow.first()
            MaginMusicEngine.playAppStartJingle(persisted.appStartJingle, scope, persisted.musicVolume)
            if (persisted.autoPlayMusicOnStart && persisted.selectedMusicTrack != MusicTrack.OFF) {
                MaginMusicEngine.playTrack(persisted.selectedMusicTrack, scope, persisted.musicVolume)
            }
            ProceduralAmbientMixer.resumeIfConfigured(
                persisted.ambientRainVolume,
                persisted.ambientVinylVolume,
                persisted.ambientCyberVolume
            )
        }

        key(resolvedUid, inGuestMode) {
            val viewModel: RecallViewModel = viewModel(
                key = "${resolvedUid}_$inGuestMode",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val repo = if (!inGuestMode && isFirebaseInitialized) {
                            val databaseId = app.getString(R.string.firestore_database_id)
                            RecallRepository(FirebaseFirestore.getInstance(databaseId))
                        } else {
                            null
                        }
                        RecallViewModel(
                            repository = repo,
                            localVault = LocalVaultStore(app),
                            aiService = RecallAiService(),
                            settingsRepository = SettingsRepository(app),
                            currentUserId = resolvedUid,
                            currentDisplayName = resolvedName,
                            isGuestMode = inGuestMode,
                            appContext = app.applicationContext
                        )
                    }
                }
            )

            val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
            val activeName = userProfile?.displayName?.ifBlank { resolvedName } ?: resolvedName
            val activeAvatar = userProfile?.avatarUri ?: resolvedAvatarUri

            Box(modifier = Modifier.fillMaxSize()) {
                RecallHomeScreen(
                    viewModel = viewModel,
                    onConnectGoogle = {
                        if (!isFirebaseInitialized) {
                            viewModel.showMessage("Cloud sync requires google-services.json configuration.")
                        } else {
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    try {
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        CookieManager.getInstance().flush()
                                    } catch (_: Exception) {
                                    }
                                    scope.launch { settingsRepo.setGuestModeEnabled(false) }
                                    currentUser = Firebase.auth.currentUser
                                },
                                onAuthError = { msg -> viewModel.showMessage(msg) },
                                scope = scope
                            )
                        }
                    },
                    onSignOut = {
                        if (inGuestMode) {
                            scope.launch { settingsRepo.setGuestModeEnabled(false) }
                        } else {
                            signOut(credentialManager = credentialManager, scope = scope, context = context) {
                                scope.launch { settingsRepo.setGuestModeEnabled(false) }
                            }
                        }
                    },
                    incomingShare = incomingShare,
                    onShareConsumed = onShareConsumed,
                    incomingChatPeer = incomingChatPeer,
                    onChatPeerConsumed = onChatPeerConsumed,
                    isLaunchWelcomeVisible = showLaunchWelcome && appSettings.showWelcomeOnLaunch
                )

                if (showLaunchWelcome && appSettings.showWelcomeOnLaunch) {
                    NeonInkWelcomeOverlay(
                        displayName = activeName,
                        avatarUri = activeAvatar,
                        settings = appSettings,
                        onComplete = { showLaunchWelcome = false }
                    )
                }

                // Director: replay the welcome intro on demand (owner preview), then the live editor on top of everything.
                val welcomePreview by com.example.engine.studio.StudioEngine.welcomePreview.collectAsState()
                if (welcomePreview && !showLaunchWelcome) {
                    NeonInkWelcomeOverlay(
                        displayName = activeName,
                        avatarUri = activeAvatar,
                        settings = appSettings,
                        onComplete = { com.example.engine.studio.StudioEngine.previewWelcome(false) }
                    )
                }
                com.example.engine.studio.StudioOverlay()
                // v-2:4: everyone picks their own unique @handle (Shadow_01 users on their next launch).
                val pickingHandle = if (showLaunchWelcome) false else com.example.engine.identity.HandlePickerGate(
                    currentHandle = loadedSettings?.shinobiHandle,
                    nameHint = activeName,
                    chatId = { viewModel.chatId },
                    submit = { handle, done -> viewModel.updateShinobiHandle(handle, done) }
                )
                if (!showLaunchWelcome && !pickingHandle) com.example.engine.ops.WhatsNewDialog()
            }
        }
    }
}
