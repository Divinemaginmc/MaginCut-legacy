package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.IchigoViolet
import com.example.ui.theme.PlayfairDisplayFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private val POPULAR_ANIME_CHARACTERS = listOf(
    "Ichigo Kurosaki",
    "Gojo Satoru",
    "Naruto Uzumaki",
    "Frieren",
    "Levi Ackerman",
    "Nezuko Kamado",
    "Goku",
    "Makima"
)

private data class AnimeImageResult(
    val imageUrl: String,
    val label: String
)

/**
 * Pure image-only Anime Character discovery modal opened from the Memory tab.
 * Queries Google Images + Jikan character portraits behind the scenes and presents
 * ONLY crisp anime artwork in a native 2-column grid with zero Google browser chrome.
 */
@Composable
fun AnimeCharacterSearchSheet(
    initialQuery: String = "Ichigo Kurosaki",
    onSaveImage: (imageUrl: String, characterQuery: String) -> Unit,
    onDismiss: () -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    var query by remember { mutableStateOf(initialQuery.ifBlank { "Ichigo Kurosaki" }) }
    var activeSearchedQuery by remember { mutableStateOf(query) }
    var results by remember { mutableStateOf<List<AnimeImageResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var refreshSeed by remember { mutableIntStateOf(0) }
    var hasMorePages by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeSearchJob by remember { mutableStateOf<Job?>(null) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    val savedUrls = remember { mutableStateMapOf<String, Boolean>() }
    val gridState = rememberLazyStaggeredGridState()

    fun runSearch(target: String, incrementSeed: Boolean = false) {
        val cleaned = target.trim().ifBlank { "Ichigo Kurosaki" }
        activeSearchedQuery = cleaned
        val nextSeed = if (incrementSeed) refreshSeed + 1 else refreshSeed
        if (incrementSeed) refreshSeed = nextSeed
        currentPage = 1
        hasMorePages = true
        keyboardController?.hide()
        activeSearchJob?.cancel()
        loadMoreJob?.cancel()
        isLoadingMore = false
        activeSearchJob = scope.launch {
            isLoading = true
            errorMessage = null
            try {
                val fetched = fetchPureAnimeCharacterImages(
                    query = cleaned,
                    page = 1,
                    refreshSeed = nextSeed
                )
                results = if (incrementSeed && fetched.size > 1) fetched.shuffled() else fetched
                if (fetched.isEmpty()) {
                    errorMessage = "No artwork returned for \"$cleaned\". Check your connection or try another character name."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                results = emptyList()
                errorMessage = "Could not load artwork for \"$cleaned\". Tap Retry to try again."
            } finally {
                isLoading = false
            }
        }
    }

    fun loadMoreArtwork() {
        if (isLoading || isLoadingMore || !hasMorePages || results.isEmpty()) return
        val targetQuery = activeSearchedQuery
        val nextPage = currentPage + 1
        val seedSnapshot = refreshSeed
        loadMoreJob = scope.launch {
            isLoadingMore = true
            try {
                val existingUrls = results.mapTo(HashSet()) { it.imageUrl }
                val more = fetchPureAnimeCharacterImages(
                    query = targetQuery,
                    page = nextPage,
                    refreshSeed = seedSnapshot
                ).filter { it.imageUrl !in existingUrls }
                if (more.isNotEmpty()) {
                    results = results + more
                    currentPage = nextPage
                } else if (nextPage >= 5) {
                    hasMorePages = false
                } else {
                    currentPage = nextPage
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep existing items on transient pagination failure
            } finally {
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(Unit) {
        runSearch(query)
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            layoutInfo.totalItemsCount > 0 && lastVisible >= (layoutInfo.totalItemsCount - 6)
        }
    }

    LaunchedEffect(shouldLoadMore, results.size) {
        if (shouldLoadMore && !isLoading && !isLoadingMore && hasMorePages && results.isNotEmpty()) {
            loadMoreArtwork()
        }
    }

    BackHandler(onBack = onDismiss)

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
                .testTag("anime_character_search_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Clean native header (no browser bar, no Google branding)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_anime_character_search_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Anime Art Search",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = IchigoCyan,
                        modifier = Modifier.size(22.dp)
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Anime Character Art",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = PlayfairDisplayFontFamily
                            ),
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (results.isNotEmpty()) {
                                "${results.size} artworks · scroll for more or tap to save"
                            } else {
                                "Tap any artwork to save straight into Memory"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = { runSearch(activeSearchedQuery, incrementSeed = true) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("anime_character_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh artwork",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Search Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search anime character (e.g. Gojo, Frieren)…") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                        shape = nexusCutShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("anime_character_search_input")
                    )

                    Button(
                        onClick = { runSearch(query) },
                        shape = nexusCutShape(13.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier.testTag("anime_character_search_submit_btn")
                    ) {
                        Text("Find", fontWeight = FontWeight.Bold)
                    }
                }

                // Quick Character Chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    POPULAR_ANIME_CHARACTERS.forEach { character ->
                        FilterChip(
                            selected = activeSearchedQuery.equals(character, ignoreCase = true),
                            onClick = {
                                query = character
                                runSearch(character)
                            },
                            label = { Text(character) }
                        )
                    }
                }

                // Pure Images Grid Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                CircularProgressIndicator(color = IchigoCyan)
                                Text(
                                    text = "Fetching \"$activeSearchedQuery\" artwork…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        results.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(28.dp)
                            ) {
                                Text(
                                    text = errorMessage ?: "Search any anime character to explore artwork.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(onClick = { runSearch(activeSearchedQuery) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry")
                                }
                            }
                        }

                        else -> {
                            LazyVerticalStaggeredGrid(
                                state = gridState,
                                columns = StaggeredGridCells.Fixed(2),
                                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalItemSpacing = 10.dp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("anime_character_results_grid")
                            ) {
                                itemsIndexed(
                                    items = results,
                                    key = { index, item -> "${index}_${item.imageUrl}" }
                                ) { index, item ->
                                    val isSaved = savedUrls[item.imageUrl] == true
                                    AnimeArtworkTile(
                                        item = item,
                                        index = index,
                                        isSaved = isSaved,
                                        onTapSave = {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                            savedUrls[item.imageUrl] = true
                                            onSaveImage(item.imageUrl, item.label.ifBlank { activeSearchedQuery })
                                        }
                                    )
                                }

                                item(span = StaggeredGridItemSpan.FullLine) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 14.dp)
                                    ) {
                                        if (isLoadingMore) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    color = IchigoCyan,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Loading more \"$activeSearchedQuery\" artwork…",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        } else if (hasMorePages) {
                                            OutlinedButton(
                                                onClick = { loadMoreArtwork() },
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier.testTag("anime_character_load_more_btn")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Load more artwork")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeArtworkTile(
    item: AnimeImageResult,
    index: Int,
    isSaved: Boolean,
    onTapSave: () -> Unit
) {
    val context = LocalContext.current
    val popScale = remember(item.imageUrl) { Animatable(1f) }
    val aspectRatio = remember(index) {
        when (index % 4) {
            0 -> 0.72f
            1 -> 0.88f
            2 -> 0.68f
            else -> 0.80f
        }
    }

    LaunchedEffect(isSaved) {
        if (isSaved) {
            popScale.snapTo(0.92f)
            popScale.animateTo(
                targetValue = 1.04f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            popScale.animateTo(1f, spring(stiffness = Spring.StiffnessLow))
        }
    }

    Surface(
        shape = nexusCutShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isSaved) 2.dp else 0.75.dp,
            color = if (isSaved) IchigoCyan else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .clip(nexusCutShape(11.dp))
            .clickable(onClick = onTapSave)
            .testTag("anime_art_tile_$index")
    ) {
        var imgFailed by remember(item.imageUrl) { mutableStateOf(false) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .background(Color(0xFF160E26))
        ) {
            if (!imgFailed) {
                AsyncImage(
                    model = remember(item.imageUrl, context) {
                        ImageRequest.Builder(context)
                            .data(item.imageUrl)
                            .crossfade(false)
                            .build()
                    },
                    contentDescription = item.label,
                    contentScale = ContentScale.Crop,
                    onError = { imgFailed = true },
                    onSuccess = { imgFailed = false },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = "Unavailable artwork",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = if (isSaved) IchigoCyan else IchigoViolet.copy(alpha = 0.88f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.CheckCircle else Icons.Rounded.BookmarkAdd,
                            contentDescription = if (isSaved) "Saved to Memory" else "Save artwork",
                            tint = if (isSaved) Color(0xFF110B1E) else Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isSaved,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = IchigoCyan
                ) {
                    Text(
                        text = "Saved",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF110B1E),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

private fun isCharacterNameMatch(
    query: String,
    candidateName: String,
    aliases: List<String> = emptyList()
): Boolean {
    val tokens = query.lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 2 }
    if (tokens.isEmpty()) return true

    val allCandidateStrings = (listOf(candidateName) + aliases)
        .map { it.lowercase().trim() }
        .filter { it.isNotBlank() }

    return allCandidateStrings.any { candidate ->
        val words = candidate.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        tokens.all { token ->
            words.any { word ->
                word == token || (token.length >= 3 && word.startsWith(token))
            } || (token.length >= 4 && candidate.contains(token))
        }
    }
}

private suspend fun fetchPureAnimeCharacterImages(
    query: String,
    page: Int = 1,
    refreshSeed: Int = 0
): List<AnimeImageResult> = supervisorScope {
    val encoded = withContext(Dispatchers.IO) {
        runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
    }

    val googleDeferred = async(Dispatchers.IO) { fetchFromGoogleImagesHtml(query, page, refreshSeed) }
    val bingDeferred = async(Dispatchers.IO) { fetchFromBingImagesHtml(query, page, refreshSeed) }
    val jikanDeferred = async(Dispatchers.IO) { fetchFromJikanCharacters(encoded, query, page) }
    val anilistDeferred = async(Dispatchers.IO) { fetchFromAniListCharacters(query, page) }

    val googleImages = runCatching { googleDeferred.await() }.getOrDefault(emptyList())
    val bingImages = runCatching { bingDeferred.await() }.getOrDefault(emptyList())
    val jikanImages = runCatching { jikanDeferred.await() }.getOrDefault(emptyList())
    val anilistImages = runCatching { anilistDeferred.await() }.getOrDefault(emptyList())

    val combined = LinkedHashMap<String, AnimeImageResult>()
    // Interleave AniList, Jikan portraits/pictures, Bing, and Google image hits, deduplicated by URL
    val maxCount = maxOf(googleImages.size, bingImages.size, jikanImages.size, anilistImages.size)
    for (i in 0 until maxCount) {
        jikanImages.getOrNull(i)?.let { combined.putIfAbsent(it.imageUrl, it) }
        anilistImages.getOrNull(i)?.let { combined.putIfAbsent(it.imageUrl, it) }
        bingImages.getOrNull(i)?.let { combined.putIfAbsent(it.imageUrl, it) }
        googleImages.getOrNull(i)?.let { combined.putIfAbsent(it.imageUrl, it) }
    }
    combined.values.toList()
}

private suspend fun fetchFromJikanCharacters(
    encodedQuery: String,
    fallbackLabel: String,
    page: Int = 1
): List<AnimeImageResult> = supervisorScope {
    var conn: HttpURLConnection? = null
    try {
        val url = URL("https://api.jikan.moe/v4/characters?q=$encodedQuery&page=$page&limit=15&order_by=favorites&sort=desc")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4500
            readTimeout = 4500
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "AbsolutionAndroid/1.0")
        }
        if (conn.responseCode !in 200..299) return@supervisorScope emptyList()
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val root = JSONObject(body)
        val data = root.optJSONArray("data") ?: return@supervisorScope emptyList()
        val out = mutableListOf<AnimeImageResult>()
        val matchedIds = mutableListOf<Pair<Int, String>>()

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val name = item.optString("name", "").trim()
            val kanji = item.optString("name_kanji", "").trim()
            val nicknamesArr = item.optJSONArray("nicknames")
            val aliases = buildList {
                if (kanji.isNotBlank()) add(kanji)
                if (nicknamesArr != null) {
                    for (j in 0 until nicknamesArr.length()) {
                        nicknamesArr.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }
            if (!isCharacterNameMatch(fallbackLabel, name, aliases)) continue

            val malId = item.optInt("mal_id", -1)
            val resolvedName = name.ifBlank { fallbackLabel }
            if (malId > 0 && matchedIds.size < 3) {
                matchedIds += malId to resolvedName
            }

            val images = item.optJSONObject("images") ?: continue
            val imgUrl = images.optJSONObject("jpg")?.optString("image_url")
                ?.takeIf { it.startsWith("http") && !it.contains("questionmark", ignoreCase = true) }
                ?: images.optJSONObject("webp")?.optString("image_url")
                    ?.takeIf { it.startsWith("http") && !it.contains("questionmark", ignoreCase = true) }
                ?: continue
            out += AnimeImageResult(imageUrl = imgUrl, label = resolvedName)
        }

        if (page == 1 && matchedIds.isNotEmpty()) {
            val pictureJobs = matchedIds.map { (malId, charName) ->
                async(Dispatchers.IO) { fetchJikanCharacterPictures(malId, charName) }
            }
            pictureJobs.forEach { job ->
                runCatching { job.await() }.getOrDefault(emptyList()).forEach { pic ->
                    out += pic
                }
            }
        }
        out
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        emptyList()
    } finally {
        runCatching { conn?.disconnect() }
    }
}

private fun fetchJikanCharacterPictures(malId: Int, charName: String): List<AnimeImageResult> {
    var conn: HttpURLConnection? = null
    return try {
        val url = URL("https://api.jikan.moe/v4/characters/$malId/pictures")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4500
            readTimeout = 4500
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "AbsolutionAndroid/1.0")
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<AnimeImageResult>()
        for (i in 0 until data.length()) {
            val picObj = data.optJSONObject(i) ?: continue
            val jpg = picObj.optJSONObject("jpg")
            val imgUrl = jpg?.optString("image_url")
                ?.takeIf { it.startsWith("http") && !it.contains("questionmark", ignoreCase = true) }
                ?: continue
            out += AnimeImageResult(imageUrl = imgUrl, label = charName)
        }
        out
    } catch (_: Throwable) {
        emptyList()
    } finally {
        runCatching { conn?.disconnect() }
    }
}

private fun fetchFromAniListCharacters(query: String, page: Int = 1): List<AnimeImageResult> {
    var conn: HttpURLConnection? = null
    return try {
        val url = URL("https://graphql.anilist.co")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "AbsolutionAndroid/1.0")
        }
        val graphql = """
            query (${'$'}search: String, ${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 20) {
                characters(search: ${'$'}search, sort: FAVOURITES_DESC) {
                  name { full alternative }
                  image { large medium }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", graphql)
            put("variables", JSONObject().apply {
                put("search", query)
                put("page", page)
            })
        }.toString()

        conn.outputStream.use { os ->
            os.write(payload.toByteArray(Charsets.UTF_8))
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val chars = JSONObject(body)
            .optJSONObject("data")
            ?.optJSONObject("Page")
            ?.optJSONArray("characters")
            ?: return emptyList()

        val out = mutableListOf<AnimeImageResult>()
        for (i in 0 until chars.length()) {
            val item = chars.optJSONObject(i) ?: continue
            val nameObj = item.optJSONObject("name")
            val name = nameObj?.optString("full")?.trim().orEmpty()
            val altArr = nameObj?.optJSONArray("alternative")
            val aliases = buildList {
                if (altArr != null) {
                    for (j in 0 until altArr.length()) {
                        altArr.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }
            if (!isCharacterNameMatch(query, name, aliases)) continue

            val imgObj = item.optJSONObject("image") ?: continue
            val imgUrl = imgObj.optString("large")
                .takeIf { it.startsWith("http") && !it.contains("default.jpg", ignoreCase = true) }
                ?: imgObj.optString("medium")
                    .takeIf { it.startsWith("http") && !it.contains("default.jpg", ignoreCase = true) }
                ?: continue
            out += AnimeImageResult(imageUrl = imgUrl, label = name.ifBlank { query })
        }
        out
    } catch (_: Throwable) {
        emptyList()
    } finally {
        runCatching { conn?.disconnect() }
    }
}

private fun buildAnimeSearchModifier(page: Int, refreshSeed: Int): String {
    val modifiers = listOf(
        "anime character",
        "anime wallpaper aesthetic",
        "anime official art",
        "anime fanart portrait",
        "anime action scene"
    )
    return modifiers[(page - 1 + refreshSeed).mod(modifiers.size)]
}

private fun fetchFromGoogleImagesHtml(
    label: String,
    page: Int = 1,
    refreshSeed: Int = 0
): List<AnimeImageResult> {
    var conn: HttpURLConnection? = null
    return try {
        val modifier = buildAnimeSearchModifier(page, refreshSeed)
        val searchQuery = URLEncoder.encode("\"$label\" $modifier", "UTF-8")
        val ijn = (page - 1).coerceAtLeast(0)
        val url = URL("https://www.google.com/search?tbm=isch&q=$searchQuery&safe=active&ijn=$ijn")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        val regex = Regex("""https://[^"'\s<>\\]+\.(?:jpg|jpeg|png|webp)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
        val seen = LinkedHashSet<String>()
        regex.findAll(html).forEach { match ->
            val raw = match.value
                .replace("\\u003d", "=")
                .replace("\\u0026", "&")
                .replace("\\/", "/")
            val lower = raw.lowercase()
            val isUiAsset = lower.contains("google.com") ||
                lower.contains("gstatic.com") ||
                lower.contains("googleapis.com") ||
                lower.contains("googleusercontent.com") ||
                lower.contains("schema.org") ||
                lower.contains("favicon") ||
                lower.contains("logo") ||
                lower.contains("sprite")
            if (!isUiAsset && seen.size < 24) {
                seen += raw
            }
        }
        seen.map { AnimeImageResult(imageUrl = it, label = label) }
    } catch (_: Throwable) {
        emptyList()
    } finally {
        runCatching { conn?.disconnect() }
    }
}

private fun fetchFromBingImagesHtml(
    label: String,
    page: Int = 1,
    refreshSeed: Int = 0
): List<AnimeImageResult> {
    var conn: HttpURLConnection? = null
    return try {
        val modifier = buildAnimeSearchModifier(page + 1, refreshSeed)
        val searchQuery = URLEncoder.encode("$label $modifier", "UTF-8")
        val first = ((page - 1) * 24 + (refreshSeed * 7)) + 1
        val url = URL("https://www.bing.com/images/async?q=$searchQuery&first=$first&count=24&adlt=moderate")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        val seen = LinkedHashSet<String>()
        val murlRegex = Regex("""murl(?:&quot;|")?\s*:\s*(?:&quot;|")?(https?://[^"&]+)(?:&quot;|")""", RegexOption.IGNORE_CASE)
        murlRegex.findAll(html).forEach { match ->
            val raw = match.groupValues.getOrNull(1)
                ?.replace("\\/", "/")
                ?.replace("&amp;", "&")
                ?.trim()
                .orEmpty()
            val lower = raw.lowercase()
            val isBadAsset = lower.isBlank() ||
                lower.contains("bing.com") ||
                lower.contains("microsoft.com") ||
                lower.contains("favicon") ||
                lower.contains("logo") ||
                lower.endsWith(".svg")
            if (!isBadAsset && seen.size < 24) {
                seen += raw
            }
        }
        seen.map { AnimeImageResult(imageUrl = it, label = label) }
    } catch (_: Throwable) {
        emptyList()
    } finally {
        runCatching { conn?.disconnect() }
    }
}
