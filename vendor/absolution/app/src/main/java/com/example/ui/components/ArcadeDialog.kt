package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.ArcadeGame
import com.example.data.GamePixFeed
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.ObsidianMutedText
import com.example.ui.theme.ObsidianPrimaryText
import com.example.util.WebNavigationDecision
import com.example.util.WebViewSafety
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

private const val ALL_CATEGORIES = "__all__"

/**
 * Arcade backed by the GamePix JSON feed (16,000+ HTML5 games, 96 per page, ordered by quality).
 * The first page is cached so the Arcade opens instantly; "Load More Games" follows `next_url`
 * through every page of the feed. Tapping a card opens the game's embed `url` full screen.
 */
@Composable
fun ArcadeDialog(
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    val cached = remember { GamePixFeed.cachedFirstPage(context) }
    var games by remember { mutableStateOf(cached?.games.orEmpty()) }
    var nextUrl by remember { mutableStateOf(cached?.nextUrl) }
    var lastPage by remember { mutableStateOf(cached?.lastPage) }
    var loadedPage by remember { mutableStateOf(if (cached != null) cached.page ?: 1 else 0) }
    var showingSavedList by remember { mutableStateOf(cached != null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf(ALL_CATEGORIES) }
    var activeGame by remember { mutableStateOf<ArcadeGame?>(null) }
    var localToast by remember { mutableStateOf<String?>(null) }
    // Bumped on every refresh so a slow "load more" from an older list is ignored.
    val generation = remember { AtomicInteger(0) }

    LaunchedEffect(localToast) {
        if (!localToast.isNullOrBlank()) {
            delay(2400)
            localToast = null
        }
    }

    fun refreshFirstPage(userInitiated: Boolean) {
        if (isRefreshing) return
        isRefreshing = true
        loadError = null
        val gen = generation.incrementAndGet()
        scope.launch {
            GamePixFeed.fetchPage(context, GamePixFeed.FIRST_PAGE_URL, WebViewSafety.CHROME_MOBILE_USER_AGENT)
                .onSuccess { page ->
                    if (gen == generation.get()) {
                        games = page.games
                        nextUrl = page.nextUrl
                        lastPage = page.lastPage
                        loadedPage = page.page ?: 1
                        showingSavedList = false
                        if (userInitiated) localToast = "Loaded ${page.games.size} top games"
                    }
                }
                .onFailure {
                    if (gen == generation.get()) {
                        loadError = "Couldn't reach GamePix. Check your connection."
                        if (userInitiated) localToast = "Couldn't reach GamePix"
                    }
                }
            isRefreshing = false
        }
    }

    fun loadMore() {
        val url = nextUrl ?: return
        if (isLoadingMore || isRefreshing) return
        isLoadingMore = true
        loadError = null
        val gen = generation.get()
        scope.launch {
            GamePixFeed.fetchPage(context, url, WebViewSafety.CHROME_MOBILE_USER_AGENT)
                .onSuccess { page ->
                    if (gen == generation.get()) {
                        val known = games.mapTo(HashSet()) { it.id }
                        games = games + page.games.filter { known.add(it.id) }
                        nextUrl = page.nextUrl
                        lastPage = page.lastPage ?: lastPage
                        loadedPage = page.page ?: (loadedPage + 1)
                    }
                }
                .onFailure {
                    if (gen == generation.get()) loadError = "Couldn't load more games. Tap to retry."
                }
            isLoadingMore = false
        }
    }

    LaunchedEffect(Unit) { refreshFirstPage(userInitiated = false) }

    // Warm up the Chromium engine while the user browses, so the first game opens faster.
    LaunchedEffect(Unit) {
        delay(350)
        runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }
    }

    // Categories present in the loaded pages, most common first.
    val categories = remember(games) {
        games.map { it.category }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
    }
    // If a refresh removes the selected category, fall back to "All" without writing state here.
    val activeCategory = if (selectedCategory in categories) selectedCategory else ALL_CATEGORIES
    val visibleGames = remember(games, activeCategory) {
        if (activeCategory == ALL_CATEGORIES) games else games.filter { it.category == activeCategory }
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ImmersiveDialogSystemBarsEffect()
        BackHandler {
            if (activeGame != null) activeGame = null else onDismiss()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0D0816), ObsidianCanvas, Color(0xFF08040E))
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ArcadeHeader(
                    subtitle = when {
                        games.isEmpty() && isRefreshing -> "Loading GamePix games…"
                        games.isEmpty() -> "GamePix"
                        else -> buildString {
                            append("${games.size} games")
                            if (loadedPage > 0) {
                                append(" • page $loadedPage")
                                lastPage?.let { append(" of $it") }
                            }
                            if (showingSavedList) append(" • saved")
                        }
                    },
                    isRefreshing = isRefreshing,
                    onBack = onDismiss,
                    onRefresh = {
                        triggerHapticPulse(context, 12L)
                        refreshFirstPage(userInitiated = true)
                    }
                )

                if (categories.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = ALL_CATEGORIES) {
                            ArcadeCategoryChip(
                                label = "All",
                                selected = activeCategory == ALL_CATEGORIES,
                                onClick = { selectedCategory = ALL_CATEGORIES }
                            )
                        }
                        items(categories, key = { "cat_$it" }) { category ->
                            ArcadeCategoryChip(
                                label = GamePixFeed.prettyCategory(category),
                                selected = activeCategory == category,
                                onClick = {
                                    triggerHapticPulse(context, 10L)
                                    selectedCategory = category
                                }
                            )
                        }
                    }
                }

                if (games.isEmpty()) {
                    ArcadeEmptyState(
                        isLoading = isRefreshing,
                        error = loadError,
                        onRetry = { refreshFirstPage(userInitiated = true) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("arcade_game_grid")
                    ) {
                        items(visibleGames, key = { it.id }) { game ->
                            ArcadeGameCard(
                                game = game,
                                onClick = {
                                    triggerHapticPulse(context, 14L)
                                    com.example.core.telemetry.Telemetry.event("game_open", mapOf("game" to game.title))
                                    activeGame = game
                                }
                            )
                        }
                        if (visibleGames.isEmpty()) {
                            item(key = "empty_category", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = "No ${GamePixFeed.prettyCategory(activeCategory)} games on the loaded pages yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ObsidianMutedText,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp)
                                )
                            }
                        }
                        item(key = "load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
                            LoadMoreFooter(
                                hasMore = nextUrl != null,
                                isLoading = isLoadingMore,
                                error = loadError,
                                loadedPage = loadedPage,
                                lastPage = lastPage,
                                onLoadMore = {
                                    triggerHapticPulse(context, 12L)
                                    loadMore()
                                }
                            )
                        }
                    }
                }
            }

            ChromeToastOverlay(
                message = localToast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
            )
        }
    }

    activeGame?.let { game ->
        GamePlayerModal(
            game = game,
            onShowToast = onShowToast,
            onExit = { activeGame = null }
        )
    }
}

@Composable
private fun ArcadeHeader(
    subtitle: String,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        color = Color(0xFF101420).copy(alpha = 0.94f),
        border = BorderStroke(1.dp, ChromeBorderBrush),
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("arcade_close_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = ObsidianPrimaryText)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ARCADE",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    color = ObsidianPrimaryText
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianMutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("arcade_refresh_btn")
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(color = IchigoCyan, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh games", tint = IchigoCyan)
                }
            }
        }
    }
}

@Composable
private fun ArcadeCategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = IchigoCyan.copy(alpha = 0.22f),
            selectedLabelColor = IchigoCyan,
            containerColor = Color(0xFF141925),
            labelColor = ObsidianMutedText
        )
    )
}

@Composable
private fun ArcadeEmptyState(
    isLoading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.padding(24.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isLoading || error == null) {
                CircularProgressIndicator(color = IchigoCyan, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                Text("Loading games from GamePix…", color = ObsidianMutedText, style = MaterialTheme.typography.bodyMedium)
            } else {
                Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = ObsidianMutedText, modifier = Modifier.size(40.dp))
                Text(error, color = ObsidianMutedText, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Surface(
                    onClick = onRetry,
                    shape = RoundedCornerShape(50),
                    color = IchigoCyan.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag("arcade_retry_btn")
                ) {
                    Text(
                        text = "Try again",
                        color = IchigoCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadMoreFooter(
    hasMore: Boolean,
    isLoading: Boolean,
    error: String?,
    loadedPage: Int,
    lastPage: Int?,
    onLoadMore: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 8.dp)
    ) {
        if (!hasMore) {
            if (loadedPage > 0) {
                Text("You've reached the end of the GamePix catalog", color = ObsidianMutedText, style = MaterialTheme.typography.labelMedium)
            }
            return@Column
        }
        Surface(
            onClick = onLoadMore,
            enabled = !isLoading,
            shape = RoundedCornerShape(50),
            color = IchigoCyan.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.55f)),
            modifier = Modifier
                .widthIn(min = 220.dp)
                .heightIn(min = 48.dp)
                .testTag("arcade_load_more_btn")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 13.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = IchigoCyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Loading games…", color = IchigoCyan, fontWeight = FontWeight.Bold)
                } else {
                    Text(if (error != null) "Retry Loading Games" else "Load More Games", color = IchigoCyan, fontWeight = FontWeight.Bold)
                }
            }
        }
        val pageInfo = if (lastPage != null) "Page $loadedPage of $lastPage" else "Page $loadedPage"
        Text(
            text = error ?: pageInfo,
            color = if (error != null) ObsidianMemoryAmber else ObsidianMutedText,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ArcadeGameCard(game: ArcadeGame, onClick: () -> Unit) {
    // banner_image first, then the square `image` icon if the banner is missing or fails.
    var imageUrl by remember(game.id) { mutableStateOf(game.thumbnail.ifBlank { null }) }
    var imageFailed by remember(game.id) { mutableStateOf(false) }
    var imageLoading by remember(game.id) { mutableStateOf(imageUrl != null) }
    val showingIcon = imageUrl != null && imageUrl == game.image && imageUrl != game.bannerImage

    Surface(
        shape = nexusCutShape(10.dp),
        color = Color(0xFF111622).copy(alpha = 0.96f),
        border = BorderStroke(1.dp, ChromeBorderBrush),
        modifier = Modifier
            .fillMaxWidth()
            .clip(nexusCutShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("arcade_game_card_${game.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(placeholderBrush(game.title))
            ) {
                val model = imageUrl
                if (model == null || imageFailed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SportsEsports,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = game.title,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                } else {
                    AsyncImage(
                        model = model,
                        contentDescription = game.title,
                        contentScale = if (showingIcon) ContentScale.Fit else ContentScale.Crop,
                        onLoading = { imageLoading = true },
                        onSuccess = { imageLoading = false },
                        onError = {
                            if (model == game.bannerImage && game.image.isNotBlank() && game.image != game.bannerImage) {
                                imageUrl = game.image
                            } else {
                                imageLoading = false
                                imageFailed = true
                            }
                        },
                        modifier = if (showingIcon) {
                            Modifier
                                .align(Alignment.Center)
                                .fillMaxSize()
                                .padding(14.dp)
                                .clip(nexusCutShape(8.dp))
                        } else {
                            Modifier.fillMaxSize()
                        }
                    )
                    if (imageLoading) {
                        CircularProgressIndicator(
                            color = Color.White.copy(alpha = 0.85f),
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(22.dp)
                        )
                    }
                }
                CardBadge(
                    text = game.categoryLabel,
                    color = ObsidianMemoryAmber,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                )
                orientationLabel(game.orientation)?.let { label ->
                    CardBadge(
                        text = label,
                        color = IchigoCyan,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = ObsidianPrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (game.description.isNotBlank()) {
                    Text(
                        text = game.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianMutedText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CardBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = nexusCutShape(5.dp),
        color = Color.Black.copy(alpha = 0.62f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 110.dp)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

private fun orientationLabel(orientation: String): String? = when (orientation.lowercase(Locale.US)) {
    "portrait" -> "Portrait"
    "landscape" -> "Landscape"
    else -> null
}

private fun placeholderBrush(seed: String): Brush {
    val palettes = listOf(
        Color(0xFF0EA5E9) to Color(0xFF6366F1),
        Color(0xFFF97316) to Color(0xFFDB2777),
        Color(0xFF10B981) to Color(0xFF0EA5E9),
        Color(0xFFA855F7) to Color(0xFFEC4899),
        Color(0xFFF59E0B) to Color(0xFFEF4444)
    )
    val (a, b) = palettes[(seed.hashCode() and Int.MAX_VALUE) % palettes.size]
    return Brush.linearGradient(listOf(a, b))
}

// ------------------------------------------------------------------------------ Game player

/** Show the "still loading?" hint after this long without the game appearing. */
private const val SLOW_LOAD_HINT_MS = 8_000L

/** Never cover the game for longer than this, even if the page never reports completion. */
private const val MAX_OVERLAY_MS = 20_000L

/** The game URL is only loaded once the WebView's size has stopped changing for this long. */
private const val LAYOUT_SETTLE_MS = 120L

/** Safety net: load anyway if the WebView never reports a usable size. */
private const val MAX_LAYOUT_WAIT_MS = 1_500L

/** Landscape games wait up to this long for the device rotation before loading anyway. */
private const val MAX_ROTATION_WAIT_MS = 2_600L

/** Re-announce a new viewport to games that only measure on resize / orientationchange events. */
private const val RESIZE_EVENT_JS =
    "try{window.dispatchEvent(new Event('resize'));}catch(e){}"
private const val ORIENTATION_EVENT_JS =
    "try{window.dispatchEvent(new Event('orientationchange'));window.dispatchEvent(new Event('resize'));}catch(e){}"

/**
 * Full-screen, responsive game player.
 *
 * The GamePix embed `url` is itself the embeddable game frame, so it is loaded as the WebView's
 * page and fills 100% of the screen (exactly what Chrome does in a new tab). Nesting it inside a
 * second, locally generated iframe is what made games load forever before, so that is avoided.
 * The page is only loaded once the WebView has its final full-screen size, so games never lay
 * themselves out for a tiny viewport.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GamePlayerModal(
    game: ArcadeGame,
    onShowToast: (String) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Landscape games (GamePix `orientation`) rotate the player to landscape automatically; portrait
    // games lock to portrait. "all" follows the phone. The rotate pill lets the player override it.
    var orientationOverride by remember(game.id) { mutableStateOf<String?>(null) }
    val effectiveOrientation = orientationOverride ?: game.orientation
    val wantLandscape = effectiveOrientation == "landscape"
    val wantPortrait = effectiveOrientation == "portrait"
    val requestedOrientation = when {
        wantLandscape -> DialogOrientation.LANDSCAPE
        wantPortrait -> DialogOrientation.PORTRAIT
        else -> null
    }
    val wantLandscapeState = rememberUpdatedState(wantLandscape)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var reloadNonce by remember(game.id) { mutableStateOf(0) }
    val gameBaseDomain = remember(game.url) { baseDomain(game.host) }
    val gameUserAgent = remember(context) { GamePixFeed.chromeLikeUserAgent(defaultWebViewUserAgent(context)) }

    // Loading state, reset whenever the WebView is (re)created.
    var progress by remember(game.id, reloadNonce) { mutableStateOf(0) }
    var gameVisible by remember(game.id, reloadNonce) { mutableStateOf(false) }
    var showSlowHint by remember(game.id, reloadNonce) { mutableStateOf(false) }
    var loadFailed by remember(game.id, reloadNonce) { mutableStateOf(false) }

    LaunchedEffect(game.id, reloadNonce) {
        delay(SLOW_LOAD_HINT_MS)
        if (!gameVisible) showSlowHint = true
        delay(MAX_OVERLAY_MS - SLOW_LOAD_HINT_MS)
        if (!loadFailed) gameVisible = true
    }

    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> webView?.onPause()
                Lifecycle.Event.ON_RESUME -> webView?.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    EdgeToEdgeDialog(
        onDismissRequest = onExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        ),
        requestedOrientation = requestedOrientation
    ) {
        BackHandler(onBack = onExit)

        // w-screen h-screen container: the game fills 100% of the screen.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            key(reloadNonce) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            // Games need GPU compositing (WebGL / canvas): never force a software layer.
                            WebViewSafety.configureLayerAndRenderer(this, useSoftwareLayer = false)
                            WebViewSafety.applyStandardSettings(this, enableCookies = true)
                            settings.apply {
                                // Identify as the real, up-to-date Chrome build behind this WebView.
                                userAgentString = gameUserAgent
                                setSupportZoom(false)
                                builtInZoomControls = false
                                displayZoomControls = false
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                loadsImagesAutomatically = true
                                offscreenPreRaster = true
                                cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
                            }
                            isVerticalScrollBarEnabled = false
                            isHorizontalScrollBarEnabled = false

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                    if (newProgress >= 100 && !loadFailed) gameVisible = true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageCommitVisible(view: WebView?, url: String?) {
                                    // The game's own first frame (e.g. its splash/preloader) is on screen.
                                    if (!loadFailed) gameVisible = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!loadFailed) gameVisible = true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        loadFailed = true
                                        gameVisible = false
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    // The game's own frames always stay inside the player.
                                    if (request?.isForMainFrame == false) return false
                                    val target = request?.url?.toString().orEmpty()
                                    when (val decision = WebViewSafety.resolveNavigationUrl(target)) {
                                        WebNavigationDecision.Block -> return true
                                        is WebNavigationDecision.LoadRedirect -> {
                                            openInBrowser(ctx, decision.safeUrl)
                                            return true
                                        }
                                        WebNavigationDecision.AllowInWebView -> Unit
                                    }
                                    if (target.startsWith("about:")) return false
                                    val targetHost = request?.url?.host?.lowercase(Locale.US).orEmpty()
                                    val sameSite = gameBaseDomain.isNotEmpty() && baseDomain(targetHost) == gameBaseDomain
                                    return if (sameSite || request?.isRedirect == true) {
                                        false
                                    } else {
                                        // Ads and external links open in the browser instead of replacing the game.
                                        openInBrowser(ctx, target)
                                        true
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    WebViewSafety.destroyWebViewSafely(view)
                                    if (webView === view) webView = null
                                    reloadNonce++
                                    return true
                                }
                            }

                            // Many games read window.innerWidth/innerHeight exactly once at startup. If the URL
                            // is loaded before the WebView has its final full-screen size, they lay out for a
                            // tiny viewport (squashed at the top) or think a portrait phone is in landscape.
                            // So wait until the size has settled, then load.
                            var started = false
                            val startLoad = Runnable {
                                if (started || !isAttachedToWindow) return@Runnable
                                started = true
                                loadUrl(game.url)
                            }
                            addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                                val w = right - left
                                val h = bottom - top
                                if (w <= 0 || h <= 0) return@addOnLayoutChangeListener
                                if (!started) {
                                    // A landscape game waits for the rotation to land so it measures a
                                    // 16:9-ish viewport instead of a portrait one.
                                    if (wantLandscapeState.value && w < h) return@addOnLayoutChangeListener
                                    v.removeCallbacks(startLoad)
                                    v.postDelayed(startLoad, LAYOUT_SETTLE_MS)
                                    return@addOnLayoutChangeListener
                                }
                                val oldW = oldRight - oldLeft
                                val oldH = oldBottom - oldTop
                                if (w == oldW && h == oldH) return@addOnLayoutChangeListener
                                val rotated = oldW > 0 && oldH > 0 && (w > h) != (oldW > oldH)
                                val js = if (rotated) ORIENTATION_EVENT_JS else RESIZE_EVENT_JS
                                v.postDelayed({ (v as? WebView)?.takeIf { it.isAttachedToWindow }?.evaluateJavascript(js, null) }, 150L)
                            }
                            postDelayed(startLoad, if (wantLandscapeState.value) MAX_ROTATION_WAIT_MS else MAX_LAYOUT_WAIT_MS)
                            webView = this
                        }
                    },
                    onRelease = {
                        if (webView === it) webView = null
                        WebViewSafety.destroyWebViewSafely(it)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("arcade_game_webview")
                )
            }

            // Cover card with thumbnail + percentage until the game paints its first frame.
            AnimatedVisibility(
                visible = !gameVisible,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(260)),
                modifier = Modifier.fillMaxSize()
            ) {
                GameLoadingCover(
                    game = game,
                    progress = progress,
                    showSlowHint = showSlowHint,
                    loadFailed = loadFailed,
                    orientationHint = when {
                        wantLandscape -> "Landscape game — rotated to fit your screen"
                        wantPortrait -> "Portrait game — locked upright"
                        else -> null
                    },
                    onRetry = {
                        triggerHapticPulse(context, 12L)
                        reloadNonce++
                    }
                )
            }

            // Thin top progress bar while the page is still loading (stays after the cover hides).
            if (progress in 1..99 && !loadFailed) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = IchigoCyan,
                    trackColor = Color.Transparent,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .testTag("arcade_game_progress_bar")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .safeDrawingPadding()
                    .padding(10.dp)
            ) {
                PlayerPillButton(
                    text = "Exit Game",
                    compact = gameVisible,
                    icon = { Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                    testTag = "arcade_exit_game_btn",
                    onClick = {
                        triggerHapticPulse(context, 12L)
                        onExit()
                    }
                )
                PlayerPillButton(
                    text = if (wantLandscape || (!wantPortrait && isLandscape)) "Portrait" else "Landscape",
                    compact = true,
                    icon = { Icon(Icons.Rounded.ScreenRotation, contentDescription = "Rotate game", tint = Color.White, modifier = Modifier.size(15.dp)) },
                    testTag = "arcade_rotate_btn",
                    onClick = {
                        triggerHapticPulse(context, 12L)
                        val landscapeNow = wantLandscape || (!wantPortrait && isLandscape)
                        orientationOverride = if (landscapeNow) "portrait" else "landscape"
                    }
                )
            }
        }
    }
}

@Composable
private fun GameLoadingCover(
    game: ArcadeGame,
    progress: Int,
    showSlowHint: Boolean,
    loadFailed: Boolean,
    orientationHint: String?,
    onRetry: () -> Unit
) {
    val imageModel: String? = remember(game.id) { game.thumbnail.ifBlank { null } }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0D0816), Color(0xFF0B1220), Color.Black))
            )
            .testTag("arcade_game_loading_cover")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(horizontal = 32.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(nexusCutShape(11.dp))
                    .background(placeholderBrush(game.title))
            ) {
                if (imageModel != null) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Text(
                text = game.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = ObsidianPrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (loadFailed) {
                Text(
                    text = "Couldn't load this game. Check your connection.",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianMemoryAmber,
                    textAlign = TextAlign.Center
                )
                Surface(
                    onClick = onRetry,
                    shape = RoundedCornerShape(50),
                    color = IchigoCyan.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag("arcade_game_retry_btn")
                ) {
                    Text(
                        text = "Try again",
                        color = IchigoCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
                    )
                }
                return@Column
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = IchigoCyan,
                    trackColor = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            } else {
                LinearProgressIndicator(
                    color = IchigoCyan,
                    trackColor = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
            Text(
                text = if (progress in 1..99) "Loading game… $progress%" else "Starting game…",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianMutedText
            )
            if (orientationHint != null) {
                Text(
                    text = orientationHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = IchigoCyan,
                    textAlign = TextAlign.Center
                )
            }
            if (showSlowHint) {
                Text(
                    text = "Taking a while? Check your connection, or tap \"Play Fullscreen in New Tab\".",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianMemoryAmber,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** The WebView's real default UA (e.g. "...; wv) ... Version/4.0 Chrome/138.0.x Mobile Safari/537.36"). */
private fun defaultWebViewUserAgent(context: Context): String =
    runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }.getOrNull()
        ?: WebViewSafety.CHROME_MOBILE_USER_AGENT

@Composable
private fun PlayerPillButton(
    text: String,
    icon: @Composable () -> Unit,
    testTag: String,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    // While loading the full label is shown; once the game is on screen the button shrinks to a small,
    // translucent icon so it doesn't cover the game's own buttons.
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = if (compact) 0.38f else 0.62f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (compact) 0.22f else 0.35f)),
        modifier = Modifier
            .heightIn(min = if (compact) 34.dp else 40.dp)
            .semantics { contentDescription = text }
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 9.dp else 12.dp,
                vertical = if (compact) 9.dp else 8.dp
            )
        ) {
            icon()
            if (!compact) {
                Text(
                    text = text,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

/** "play.gamepix.com" -> "gamepix.com" (keeps a game's own redirects inside the player). */
private fun baseDomain(host: String): String {
    val parts = host.lowercase(Locale.US).split('.').filter { it.isNotBlank() }
    return if (parts.size <= 2) parts.joinToString(".") else parts.takeLast(2).joinToString(".")
}

private fun openInBrowser(context: Context, url: String): Boolean = runCatching {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
}.getOrDefault(false)
