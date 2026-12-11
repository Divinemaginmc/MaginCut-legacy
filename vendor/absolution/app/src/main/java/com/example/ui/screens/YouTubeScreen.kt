package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subscriptions
import com.example.ui.components.NarutoCinematicSaveOverlay
import com.example.ui.components.NarutoShurikenIcon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.AppSettings
import com.example.model.UserProfile
import com.example.model.YouTubeStarBehavior
import com.example.model.YouTubeUtils
import com.example.ui.components.GlassSurface
import com.example.ui.components.ImmersiveDialogSystemBarsEffect
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.YtAmber
import com.example.ui.theme.YtBlue
import com.example.ui.theme.YtRed
import com.example.util.WebNavigationDecision
import com.example.util.WebViewSafety

private val YT_EXPLORE_PILLS = listOf(
    "Home" to null,
    "Trending" to "trending",
    "Music" to "music",
    "Shorts" to "shorts",
    "Cooking" to "cooking",
    "Tech" to "technology"
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeScreen(
    userProfile: UserProfile?,
    settings: AppSettings,
    initialSubTabSaved: Boolean = false,
    targetUrlToLoad: String? = null,
    onTargetUrlConsumed: () -> Unit = {},
    onPageLoadFinished: () -> Unit = {},
    onFullscreenChange: (Boolean) -> Unit = {},
    onStarYouTube: (
        url: String,
        pageTitle: String?,
        note: String,
        saveToMemories: Boolean,
        saveToFavorites: Boolean
    ) -> Unit,
    onRemoveVideo: (String) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val savedItems = userProfile?.savedVideos ?: emptyList()

    var showSavedLibrary by rememberSaveable(initialSubTabSaved) { mutableStateOf(initialSubTabSaved) }
    var searchInput by remember { mutableStateOf("") }
    var selectedTopic by remember { mutableStateOf("Home") }
    var currentWebUrl by remember {
        mutableStateOf(
            targetUrlToLoad?.let { raw ->
                YouTubeUtils.extractVideoId(raw)?.let { YouTubeUtils.buildMobileWatchUrl(it) }
                    ?: raw.replace("://www.youtube.com", "://m.youtube.com")
            } ?: YouTubeUtils.buildMobileHomeUrl()
        )
    }
    var currentWebTitle by remember { mutableStateOf("YouTube") }
    var webProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewInstanceKey by remember { mutableIntStateOf(0) }
    var rendererCrashCount by remember { mutableIntStateOf(0) }
    var useSoftwareLayer by remember { mutableStateOf(WebViewSafety.defaultUseSoftwareLayer()) }
    var webViewUnavailable by remember { mutableStateOf(false) }
    var webErrorMessage by remember { mutableStateOf<String?>(null) }

    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customFullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var isYouTubeSignedIn by remember { mutableStateOf(hasYouTubeAuthCookie()) }
    var showAnimeSaveEffect by remember { mutableStateOf(false) }
    var isLinkingYouTube by remember { mutableStateOf(false) }
    // v-2:1 "Sync YouTube" page (native, like the app's Google sign-in) and the opt-in to Google's web form.
    var showYtSignIn by remember { mutableStateOf(false) }
    var allowWebSignIn by remember { mutableStateOf(false) }

    // For ASK_NOTE_FIRST behavior
    var pendingStarDialogUrl by remember { mutableStateOf<String?>(null) }
    var pendingStarDialogTitle by remember { mutableStateOf<String?>(null) }
    var starNoteInput by remember { mutableStateOf("") }
    var starSaveMemories by remember { mutableStateOf(true) }
    var starSaveFavorites by remember { mutableStateOf(true) }

    fun exitWebFullscreen() {
        val view = customFullscreenView
        (view?.parent as? ViewGroup)?.removeView(view)
        runCatching { customFullscreenCallback?.onCustomViewHidden() }
        customFullscreenView = null
        customFullscreenCallback = null
    }

    BackHandler(enabled = customFullscreenView != null) {
        exitWebFullscreen()
    }

    BackHandler(enabled = customFullscreenView == null && !showSavedLibrary && canGoBack) {
        webViewRef?.goBack()
    }

    fun loadUrlInBrowser(url: String) {
        showSavedLibrary = false
        webErrorMessage = null
        webViewUnavailable = false
        val normalized = YouTubeUtils.extractVideoId(url)?.let { YouTubeUtils.buildMobileWatchUrl(it) }
            ?: url.replace("://www.youtube.com", "://m.youtube.com")
        currentWebUrl = normalized
        webViewRef?.loadUrl(normalized)
    }

    val linkScope = rememberCoroutineScope()

    /** Signs YouTube in with the app's Google account (silent when Google allows, else pre-filled page). */
    fun linkYouTubeToAppAccount() {
        if (isLinkingYouTube) return
        isLinkingYouTube = true
        linkScope.launch {
            val url = com.example.auth.YouTubeAccountLink.resolveLinkUrl(context)
                ?: com.example.auth.YouTubeAccountLink.signInPageUrl(null)
            isLinkingYouTube = false
            showSavedLibrary = false
            webErrorMessage = null
            webViewUnavailable = false
            currentWebUrl = url
            webViewRef?.loadUrl(url)
        }
    }

    // Auto sign-in: the first time YouTube opens after signing in to the app, link the same
    // Google account (unless a specific video was requested — then it happens on the next open).
    LaunchedEffect(Unit) {
        com.example.auth.YouTubeAccountLink.purgeFakeCookies(context)
        isYouTubeSignedIn = hasYouTubeAuthCookie()
        if (targetUrlToLoad.isNullOrBlank() && com.example.auth.YouTubeAccountLink.consumePendingAutoLink(context)) {
            onMessage("Signing in to YouTube with your Google account…")
            linkYouTubeToAppAccount()
        }
    }

    LaunchedEffect(targetUrlToLoad) {
        if (!targetUrlToLoad.isNullOrBlank()) {
            loadUrlInBrowser(targetUrlToLoad)
            onTargetUrlConsumed()
        }
    }

    LaunchedEffect(customFullscreenView) {
        onFullscreenChange(customFullscreenView != null)
    }


    LaunchedEffect(showSavedLibrary, webViewUnavailable, webErrorMessage) {
        if (showSavedLibrary || webViewUnavailable || webErrorMessage != null) {
            onPageLoadFinished()
        }
    }

    fun submitYouTubeSearch() {
        val q = searchInput.trim()
        if (q.isBlank()) {
            loadUrlInBrowser(YouTubeUtils.buildMobileHomeUrl())
            return
        }
        val directTarget = YouTubeUtils.normalizeStarTarget(q)
        val targetUrl = if (directTarget != null && (q.startsWith("http", ignoreCase = true) || q.startsWith("@") || YouTubeUtils.extractVideoId(q) != null)) {
            directTarget.replace("://www.youtube.com", "://m.youtube.com")
        } else {
            YouTubeUtils.buildMobileSearchUrl(q)
        }
        loadUrlInBrowser(targetUrl)
    }

    val scope = rememberCoroutineScope()
    var starAnimTrigger by remember { mutableIntStateOf(0) }
    val starScale = remember { Animatable(1f) }
    val starRotation = remember { Animatable(0f) }

    fun triggerAnimeStarAnimation() {
        starAnimTrigger++
        showAnimeSaveEffect = true
        scope.launch {
            starScale.animateTo(1.5f, tween(180, easing = FastOutSlowInEasing))
            starScale.animateTo(0.88f, tween(120))
            starScale.animateTo(1f, tween(160))
        }
        scope.launch {
            starRotation.snapTo(0f)
            starRotation.animateTo(720f, tween(600, easing = FastOutSlowInEasing))
        }
    }

    fun handleStarAction() {
        val activeUrl = currentWebUrl
        val isSearchPage = activeUrl.contains("results?", ignoreCase = true) || activeUrl.contains("/results", ignoreCase = true)
        if (isSearchPage) {
            onMessage("Cannot save search results—star a video or @channel instead")
            return
        }

        val isSaveable = YouTubeUtils.extractVideoId(activeUrl) != null ||
            YouTubeUtils.isYouTubeChannelUrl(activeUrl) ||
            activeUrl.contains("youtube.com", ignoreCase = true)
        if (!isSaveable) {
            onMessage("Open any YouTube video or @channel first, then tap Star ★")
            return
        }

        triggerAnimeStarAnimation()

        when (settings.youtubeStarBehavior) {
            YouTubeStarBehavior.SAVE_IMMEDIATELY -> {
                onStarYouTube(
                    activeUrl,
                    currentWebTitle,
                    "",
                    true,
                    false
                )
            }
            YouTubeStarBehavior.SAVE_MEMORY_AND_FAVORITES -> {
                onStarYouTube(
                    activeUrl,
                    currentWebTitle,
                    "",
                    true,
                    true
                )
            }
            YouTubeStarBehavior.ASK_NOTE_FIRST -> {
                pendingStarDialogUrl = activeUrl
                pendingStarDialogTitle = currentWebTitle
                starNoteInput = ""
                starSaveMemories = true
                starSaveFavorites = true
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (showSavedLibrary) {
            SavedYouTubeLibrary(
                savedItems = savedItems,
                onOpenInBrowser = { targetUrl ->
                    loadUrlInBrowser(targetUrl.replace("://www.youtube.com", "://m.youtube.com"))
                },
                onOpenExternal = { url -> YouTubeUtils.openExternalUrl(context, url) },
                onRemove = onRemoveVideo,
                onBackToYouTube = { showSavedLibrary = false },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                if (webViewUnavailable || webErrorMessage != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        GlassSurface(
                            shape = nexusCutShape(13.dp),
                            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = YtRed,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (webViewUnavailable) "Browser Renderer Paused" else "Page Failed to Load",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = webErrorMessage
                                        ?: "The embedded page renderer stopped on this device. You can reload in safe software mode or open YouTube externally.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            rendererCrashCount = 0
                                            useSoftwareLayer = true
                                            webErrorMessage = null
                                            webViewUnavailable = false
                                            webViewInstanceKey++
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Reload Safe")
                                    }
                                    Button(
                                        onClick = { YouTubeUtils.openExternalUrl(context, currentWebUrl) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = YtRed,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Open YouTube")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    key(webViewInstanceKey) {
                        AndroidView(
                            factory = { ctx ->
                                try {
                                    WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        isNestedScrollingEnabled = true
                                        overScrollMode = View.OVER_SCROLL_ALWAYS
                                        isVerticalScrollBarEnabled = true
                                         WebViewSafety.configureLayerAndRenderer(this, useSoftwareLayer)
                                         WebViewSafety.applyStandardSettings(this, enableCookies = true)
                                         setOnTouchListener { v, _ ->
                                             v.parent?.requestDisallowInterceptTouchEvent(true)
                                             false
                                         }
                                         webChromeClient = object : WebChromeClient() {
                                             override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                 webProgress = newProgress
                                                 if (newProgress >= 95) {
                                                     onPageLoadFinished()
                                                 }
                                             }

                                             override fun onReceivedTitle(view: WebView?, title: String?) {
                                                 if (!title.isNullOrBlank()) {
                                                     currentWebTitle = title
                                                 }
                                             }

                                             override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                                 if (view == null) {
                                                     callback?.onCustomViewHidden()
                                                     return
                                                 }
                                                 if (customFullscreenView != null) {
                                                     callback?.onCustomViewHidden()
                                                     return
                                                 }
                                                 customFullscreenView = view
                                                 customFullscreenCallback = callback
                                             }

                                             override fun onHideCustomView() {
                                                 exitWebFullscreen()
                                             }
                                         }
                                         webViewClient = object : WebViewClient() {
                                             override fun shouldOverrideUrlLoading(
                                                 view: WebView?,
                                                 request: WebResourceRequest?
                                             ): Boolean {
                                                 val reqUrl = request?.url?.toString().orEmpty()
                                                 // YouTube's own "Sign in" goes through the app's Google account
                                                 // (pre-filled) instead of an empty Google form.
                                                 if (reqUrl.contains("accounts.google.com/ServiceLogin", ignoreCase = true) &&
                                                     !reqUrl.contains("Email=", ignoreCase = true) && !allowWebSignIn
                                                 ) {
                                                     // Already synced: just sign the player in. Otherwise the native Sync page.
                                                     if (com.example.auth.YouTubeAccountLink.appAccountEmail(context) != null &&
                                                         com.example.auth.YouTubeAuth.isConnected(context)
                                                     ) linkYouTubeToAppAccount() else showYtSignIn = true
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

                                             override fun doUpdateVisitedHistory(
                                                 view: WebView?,
                                                 url: String?,
                                                 isReload: Boolean
                                             ) {
                                                 if (!url.isNullOrBlank()) {
                                                     currentWebUrl = url
                                                 }
                                                 canGoBack = view?.canGoBack() == true
                                             }

                                             override fun onPageFinished(view: WebView?, url: String?) {
                                                 if (!url.isNullOrBlank()) {
                                                     currentWebUrl = url
                                                 }
                                                 if (!view?.title.isNullOrBlank()) {
                                                     currentWebTitle = view.title ?: currentWebTitle
                                                 }
                                                 canGoBack = view?.canGoBack() == true
                                                 runCatching { CookieManager.getInstance().flush() }
                                                 val nowSignedIn = hasYouTubeAuthCookie()
                                                 if (nowSignedIn && !isYouTubeSignedIn) {
                                                     onMessage("Signed in to YouTube ✓")
                                                 }
                                                 isYouTubeSignedIn = nowSignedIn
                                                 onPageLoadFinished()
                                             }

                                             override fun onReceivedError(
                                                 view: WebView?,
                                                 request: WebResourceRequest?,
                                                 error: WebResourceError?
                                             ) {
                                                 val code = error?.errorCode ?: 0
                                                 if (WebViewSafety.shouldSurfaceMainFrameError(code, request?.isForMainFrame == true)) {
                                                     webErrorMessage = WebViewSafety.formatWebErrorMessage(error)
                                                     onPageLoadFinished()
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
                                                     onPageLoadFinished()
                                                 }
                                             }

                                             override fun onReceivedSslError(
                                                 view: WebView?,
                                                 handler: SslErrorHandler?,
                                                 error: SslError?
                                             ) {
                                                 handler?.cancel()
                                                 webErrorMessage = "Secure connection to YouTube failed. Please check your network or system clock."
                                                 onPageLoadFinished()
                                             }

                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: RenderProcessGoneDetail?
                                            ): Boolean {
                                                val crashed = WebViewSafety.didRenderProcessCrash(detail)
                                                Log.e(
                                                    "YouTubeScreen",
                                                    "WebView renderer process gone (didCrash=$crashed, crashCount=$rendererCrashCount)"
                                                )
                                                WebViewSafety.destroyWebViewSafely(view)
                                                if (webViewRef === view) {
                                                    webViewRef = null
                                                }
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
                                        loadUrl(currentWebUrl)
                                        webViewRef = this
                                    }
                                } catch (t: Throwable) {
                                    Log.e("YouTubeScreen", "Failed to initialize WebView", t)
                                    webViewUnavailable = true
                                    FrameLayout(ctx)
                                }
                            },
                            onRelease = { view ->
                                (view as? WebView)?.let { wv ->
                                    WebViewSafety.destroyWebViewSafely(wv)
                                    if (webViewRef === wv) {
                                        webViewRef = null
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("youtube_live_webview")
                        )
                    }
                }

                if (webProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { webProgress / 100f },
                        color = YtRed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.TopCenter)
                    )
                }

                // "Sign in with Google" chip while YouTube isn't signed in (uses the app's account).
                val onGoogleSignInPage = currentWebUrl.contains("accounts.google.com", ignoreCase = true)
                if (!isYouTubeSignedIn && !onGoogleSignInPage && !webViewUnavailable && webErrorMessage == null) {
                    Surface(
                        onClick = { showYtSignIn = true },
                        shape = nexusCutShape(13.dp),
                        color = Color(0xCC140D23),
                        border = BorderStroke(1.2.dp, YtRed.copy(alpha = 0.75f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 28.dp)
                            .absEditable("yt.signin", "Google sign-in chip").testTag("youtube_google_signin_chip")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            if (isLinkingYouTube) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "Sync with Google",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
                if (showYtSignIn) {
                    com.example.auth.YouTubeSignInPage(
                        playerSignedIn = isYouTubeSignedIn,
                        onSignInPlayer = { linkYouTubeToAppAccount() },
                        onUseWebPage = {
                            allowWebSignIn = true
                            loadUrlInBrowser(com.example.auth.YouTubeAccountLink.signInPageUrl(com.example.auth.YouTubeAccountLink.appAccountEmail(context)))
                        },
                        onOpenPlaylist = { url -> loadUrlInBrowser(url) },
                        onDismiss = { showYtSignIn = false },
                    )
                }

                // Floating Naruto Shuriken Save Button
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 28.dp)
                ) {
                    AnimeStarParticleBurst(
                        trigger = starAnimTrigger,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    Surface(
                        onClick = { handleStarAction() },
                        shape = nexusCutShape(13.dp),
                        color = Color(0xCC140D23),
                        border = BorderStroke(1.2.dp, Color(0xFF22D3EE).copy(alpha = 0.65f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .scale(starScale.value)
                            .rotate(starRotation.value)
                            .absEditable("yt.fab", "Star button").testTag("youtube_star_fab")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            NarutoShurikenIcon(
                                modifier = Modifier.size(21.dp),
                                tint = YtAmber,
                                ringGleam = IchigoCyan,
                                rotationDegrees = starRotation.value
                            )
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        val fsView = customFullscreenView
        if (fsView != null) {
            // Edge-to-edge fullscreen window that follows rotation; locked to landscape, ✕ closes.
            // Follow the real video orientation: portrait videos stay portrait, landscape rotates.
            val fsRatio = com.example.util.rememberYouTubeAspectRatio(currentWebUrl)
            com.example.ui.components.FullscreenVideoDialog(
                landscape = fsRatio > 1.05f,
                videoAspectRatio = fsRatio,
                onClose = { exitWebFullscreen() },
                testTag = "youtube_fullscreen_dialog"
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

        NarutoCinematicSaveOverlay(
            visible = showAnimeSaveEffect,
            onDismiss = { showAnimeSaveEffect = false },
            titleText = "SAVED TO MEMORY",
            subText = currentWebTitle.ifBlank { "Recorded in your permanent vault" }
        )
    }

    // Optional ASK_NOTE_FIRST Dialog when Star is tapped
    pendingStarDialogUrl?.let { targetUrl ->
        val isChannel = YouTubeUtils.isYouTubeChannelUrl(targetUrl)
        AlertDialog(
            onDismissRequest = { pendingStarDialogUrl = null },
            title = {
                Text(
                    text = if (isChannel) "Star YouTube Channel ★" else "Star YouTube Video ★",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = pendingStarDialogTitle ?: targetUrl,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    OutlinedTextField(
                        value = starNoteInput,
                        onValueChange = { starNoteInput = it },
                        label = { Text("Memory note (optional)") },
                        placeholder = { Text("Why do you want to remember this?") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { starSaveMemories = !starSaveMemories }
                    ) {
                        Checkbox(checked = starSaveMemories, onCheckedChange = { starSaveMemories = it })
                        Text("Save into Memories", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { starSaveFavorites = !starSaveFavorites }
                    ) {
                        Checkbox(checked = starSaveFavorites, onCheckedChange = { starSaveFavorites = it })
                        Text("Save to Starred Favorites", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onStarYouTube(
                            targetUrl,
                            pendingStarDialogTitle,
                            starNoteInput,
                            starSaveMemories,
                            starSaveFavorites
                        )
                        pendingStarDialogUrl = null
                    },
                    enabled = starSaveMemories || starSaveFavorites,
                    colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White)
                ) {
                    Text("Save ★")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStarDialogUrl = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SavedYouTubeLibrary(
    savedItems: List<String>,
    onOpenInBrowser: (String) -> Unit,
    onOpenExternal: (String) -> Unit,
    onRemove: (String) -> Unit,
    onBackToYouTube: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "Starred YouTube (${savedItems.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Videos and channels saved with the Star ★ button",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = onBackToYouTube) {
                    Text("Browse YouTube")
                }
            }
        }

        if (savedItems.isEmpty()) {
            item {
                GlassSurface(
                    shape = nexusCutShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = YtAmber,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "No Starred Videos or Channels Yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Search and watch inside the YouTube tab, then tap Star ★ to save any video or creator channel here and into Memories.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(savedItems, key = { it }) { targetUrl ->
                val isChannel = remember(targetUrl) { YouTubeUtils.isYouTubeChannelUrl(targetUrl) }
                val channelLabel = remember(targetUrl) { YouTubeUtils.extractChannelDisplayLabel(targetUrl) }
                val videoId = remember(targetUrl) { YouTubeUtils.extractVideoId(targetUrl) }
                val thumbUrl = remember(targetUrl) { YouTubeUtils.getThumbnailUrl(targetUrl) }

                GlassSurface(
                    shape = nexusCutShape(10.dp),
                    onClick = { onOpenInBrowser(targetUrl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        if (!thumbUrl.isNullOrBlank()) {
                            // Real orientation: portrait videos get a tall (height-capped) 9:16 frame, landscape 16:9.
                            val savedRatio = com.example.util.rememberYouTubeAspectRatio(targetUrl)
                            Box(
                                modifier = Modifier.fillMaxWidth().background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(max = 420.dp)
                                        .aspectRatio(savedRatio)
                                        .background(Color.Black)
                                ) {
                                    AsyncImage(
                                        model = remember(thumbUrl, context) {
                                            ImageRequest.Builder(context).data(thumbUrl).build()
                                        },
                                        contentDescription = "Video thumbnail",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.24f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = YtRed,
                                            shape = CircleShape,
                                            modifier = Modifier.size(46.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Watch", tint = Color.White, modifier = Modifier.size(26.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(YtRed.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isChannel) Icons.Rounded.Subscriptions else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = YtRed,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isChannel -> channelLabel ?: "YouTube Channel"
                                        videoId != null -> "YouTube Video · $videoId"
                                        else -> targetUrl
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = targetUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(onClick = { onOpenExternal(targetUrl) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open in YouTube App", tint = YtBlue)
                            }
                            IconButton(onClick = { onRemove(targetUrl) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun AnimeStarParticleBurst(
    trigger: Int,
    modifier: Modifier = Modifier
) {
    if (trigger == 0) return
    val animProgress = remember(trigger) { Animatable(0f) }

    LaunchedEffect(trigger) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
    }

    val progress = animProgress.value
    if (progress >= 1f) return

    val numParticles = 12
    Canvas(modifier = modifier.size(160.dp)) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val maxDist = size.width * 0.44f
        val alpha = (1f - progress).coerceIn(0f, 1f)

        for (i in 0 until numParticles) {
            val angleDeg = (i * (360f / numParticles)) + (progress * 45f)
            val rad = Math.toRadians(angleDeg.toDouble())
            val dist = progress * maxDist * (0.8f + (i % 3) * 0.15f)
            val px = centerX + (dist * kotlin.math.cos(rad)).toFloat()
            val py = centerY + (dist * kotlin.math.sin(rad)).toFloat()
            val sparkSize = ((1f - progress * 0.7f) * 9.dp.toPx()).coerceAtLeast(2f)
            val color = if (i % 2 == 0) YtAmber.copy(alpha = alpha) else Color(0xFF44D7EC).copy(alpha = alpha)

            val path = Path().apply {
                moveTo(px, py - sparkSize)
                lineTo(px + sparkSize * 0.35f, py)
                lineTo(px, py + sparkSize)
                lineTo(px - sparkSize * 0.35f, py)
                close()
            }
            drawPath(path, color)
        }
    }
}

/** Real YouTube login only (Google-issued session cookies), never placeholder cookies. */
private fun hasYouTubeAuthCookie(): Boolean = com.example.auth.YouTubeAccountLink.hasYouTubeSession()
