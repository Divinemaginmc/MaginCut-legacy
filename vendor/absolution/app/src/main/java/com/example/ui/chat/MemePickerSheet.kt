package com.example.ui.chat

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.example.data.MemeCategory
import com.example.data.MemeFeed
import com.example.data.MemeItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * ⚑ LANDMARK Meme Picker drawer (v-2:2): one provider per tab (KLIPY main, GIPHY backup, Imgflip
 * classics), infinite paging that only ends when the provider has no more pages, debounced live
 * search in the tab's provider (+ backups) and a "Web" shortcut. Tapping sends exactly what you saw.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemePickerSheet(
    onSend: (MemeItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val imageLoader = remember(context) { ChatImages.loader(context) }

    var category by rememberSaveable { mutableStateOf(MemeCategory.TRENDING) }
    var query by rememberSaveable { mutableStateOf("") }
    val items = remember { mutableStateListOf<MemeItem>() }
    val seen = remember { HashSet<String>() }
    var loading by remember { mutableStateOf(false) }
    var endReached by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var after by remember { mutableStateOf<String?>(null) }
    var attribution by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var usedFallback by remember { mutableStateOf(false) }
    val gridState = rememberLazyStaggeredGridState()

    val searching = query.isNotBlank()

    fun loadMore() {
        if (loading || endReached) return
        val gen = generation
        loading = true
        error = null
        scope.launch {
            var added = 0
            if (query.isNotBlank()) {
                val page = MemeFeed.search(query.trim(), after, category)
                if (gen != generation) return@launch
                page.items.forEach { if (seen.add(it.url)) { items += it; added++ } }
                ChatImages.warm(context, page.items.take(24))
                // A failed next page keeps its token (after stays) so Retry continues where it stopped.
                if (page.items.isNotEmpty() || page.after == null) after = page.after
                usedFallback = page.fromFallback
                page.attribution?.let { attribution = it }
                if (page.after == null && page.items.isNotEmpty()) endReached = true
                if (page.items.isEmpty() && items.isNotEmpty() && page.after != null) error = "Couldn't load more. Check your connection."
            } else {
                val batch = MemeFeed.category(category)
                if (gen != generation) return@launch
                batch.forEach { if (seen.add(it.url)) { items += it; added++ } }
                ChatImages.warm(context, batch.take(24))
                attribution = MemeFeed.attributionFor(category)
                // "The end" only when the provider says so — never after a few empty/failed calls.
                if (MemeFeed.exhausted(category)) endReached = true
                else if (batch.isEmpty() && items.isNotEmpty()) error = "Couldn't load more. Check your connection."
            }
            if (added == 0 && items.isEmpty()) {
                error = if (query.isNotBlank()) "No memes found for “${query.trim()}”" else "Couldn't load memes. Check your connection."
            }
            loading = false
        }
    }

    fun reset() {
        generation++
        items.clear()
        seen.clear()
        after = null
        endReached = false
        attribution = null
        error = null
        loading = false
        usedFallback = false
        scope.launch { gridState.scrollToItem(0) }
    }

    // Category change → cached batch on screen instantly, fresh memes stream in behind it.
    LaunchedEffect(category) {
        MemeFeed.attach(context)
        if (query.isBlank()) {
            reset()
            MemeFeed.resetPaging(category)
            val instant = MemeFeed.cached(category)
            instant.forEach { if (seen.add(it.url)) items += it }
            loadMore()
        }
    }
    // Debounced (400 ms) live search; clearing the query returns to the category feed.
    LaunchedEffect(query) {
        if (query.isBlank()) {
            if (items.isEmpty() || usedFallback || after != null) { reset(); loadMore() }
            return@LaunchedEffect
        }
        delay(400)
        reset()
        loadMore()
    }

    // Infinite scroll trigger near the bottom of the grid.
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.maxOfOrNull { it.index } ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 7
        }
    }
    LaunchedEffect(nearEnd, items.size) {
        if (nearEnd && items.isNotEmpty()) loadMore()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ChatNeon.PlumDeep,
        contentColor = ChatNeon.White,
        scrimColor = Color.Black.copy(alpha = 0.6f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 44.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Cyan)))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .testTag("meme_picker_sheet")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp)
            ) {
                Text("MEMES", color = ChatNeon.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, letterSpacing = 2.sp)
                Spacer(Modifier.width(8.dp))
                Text("tap to send", color = ChatNeon.TextLow, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ChatNeon.TextMid) }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(if (category == MemeCategory.GIPHY) "Search GIPHY" else if (category == MemeCategory.CLASSICS) "Search classic templates" else "Search KLIPY", color = ChatNeon.TextLow) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ChatNeon.Cyan) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = ChatNeon.TextMid) }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) { reset(); loadMore() } }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ChatNeon.White,
                        unfocusedTextColor = ChatNeon.White,
                        focusedBorderColor = ChatNeon.Pink,
                        unfocusedBorderColor = ChatNeon.GlassBorder,
                        focusedContainerColor = ChatNeon.Glass,
                        unfocusedContainerColor = ChatNeon.Glass,
                        cursorColor = ChatNeon.Pink
                    ),
                    modifier = Modifier.weight(1f).testTag("meme_search_input")
                )
                Surface(
                    onClick = {
                        val q = query.trim().ifBlank { category.label }
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(MemeFeed.googleSearchUrl(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    shape = RoundedCornerShape(50),
                    color = ChatNeon.Cyan.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ChatNeon.Cyan.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag("meme_search_web_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, tint = ChatNeon.Cyan, modifier = Modifier.size(16.dp))
                        Text("Web", color = ChatNeon.Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(MemeCategory.entries) { cat ->
                    val selected = !searching && cat == category
                    Surface(
                        onClick = {
                            if (searching) query = ""
                            if (cat != category) category = cat else if (searching) { reset(); loadMore() }
                        },
                        shape = RoundedCornerShape(50),
                        color = if (selected) ChatNeon.Pink.copy(alpha = 0.22f) else ChatNeon.Glass,
                        border = BorderStroke(1.dp, if (selected) ChatNeon.Pink else ChatNeon.GlassBorder),
                        modifier = Modifier.testTag("meme_category_${cat.name.lowercase()}")
                    ) {
                        Text(
                            cat.label,
                            color = if (selected) ChatNeon.White else ChatNeon.TextMid,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Provider attribution (KLIPY / GIPHY requirement) + backup notice.
            Text(
                buildString {
                    append(attribution ?: MemeFeed.attributionFor(category) ?: "")
                    if (usedFallback && items.isNotEmpty()) append(" · main source busy, showing backup")
                },
                color = ChatNeon.TextLow,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp).testTag("meme_attribution")
            )

            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                state = gridState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalItemSpacing = 10.dp,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().testTag("meme_grid")
            ) {
                if (items.isEmpty() && loading) {
                    items(8, key = { "skeleton_$it" }) { i ->
                        ShimmerBlock(Modifier.fillMaxWidth().height(if (i % 3 == 0) 210.dp else 150.dp))
                    }
                }
                items(items, key = { it.url }) { meme ->
                    MemeCard(
                        meme = meme,
                        imageLoader = imageLoader,
                        onClick = { onSend(meme) },
                        onBroken = { items.remove(meme) } // dead links vanish instead of leaving blank tiles
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        when {
                            loading && items.isNotEmpty() -> CircularProgressIndicator(color = ChatNeon.Pink, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(error.orEmpty(), color = ChatNeon.TextMid, textAlign = TextAlign.Center, fontSize = 13.sp)
                                Surface(
                                    onClick = { endReached = false; loadMore() },
                                    shape = RoundedCornerShape(50),
                                    color = ChatNeon.Glass,
                                    border = BorderStroke(1.dp, ChatNeon.Pink)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = ChatNeon.Pink, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry", color = ChatNeon.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                            }
                            endReached && items.isNotEmpty() -> Text("You've reached the end ✦", color = ChatNeon.TextLow, fontSize = 12.sp)
                            else -> Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemeCard(meme: MemeItem, imageLoader: coil.ImageLoader, onClick: () -> Unit, onBroken: () -> Unit = {}) {
    val context = LocalContext.current
    var state by remember(meme.url) { mutableStateOf<AsyncImagePainter.State?>(null) }
    // 0 = preview thumb, 1 = original file, 2 = give up (card removes itself).
    var attempt by remember(meme.url) { mutableIntStateOf(0) }
    val loaded = state is AsyncImagePainter.State.Success
    val failed = attempt >= 2
    LaunchedEffect(state, attempt) {
        when {
            loaded -> Unit
            state is AsyncImagePainter.State.Error -> { attempt++; state = null }
            // Watchdog: a tile stuck loading for 6 s gets a fresh try instead of shimmering forever.
            else -> { delay(if (attempt == 0) 6_000L else 9_000L); if (state !is AsyncImagePainter.State.Success) { attempt++; state = null } }
        }
    }
    LaunchedEffect(failed) { if (failed) onBroken() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PixelCornerShape(5.dp))
            .background(ChatNeon.Glass)
            .clickable(onClick = onClick)
            .testTag("meme_card")
    ) {
        if (!failed) {
            val ratio = meme.aspect?.coerceIn(0.45f, 2.2f)
            AsyncImage(
                model = remember(meme.url, attempt) { ChatImages.thumbRequest(context, meme, attempt) },
                imageLoader = imageLoader,
                contentDescription = meme.title,
                contentScale = if (ratio != null) ContentScale.Crop else ContentScale.FillWidth,
                onState = { state = it },
                modifier = if (ratio != null) Modifier.fillMaxWidth().aspectRatio(ratio)
                    else Modifier.fillMaxWidth().heightIn(min = if (loaded) 0.dp else 150.dp)
            )
        }
        if (!loaded && !failed) ShimmerBlock(Modifier.matchParentSize())
        if (failed) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(90.dp)) {
                Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = ChatNeon.TextLow)
            }
        }
        if (meme.isGif) {
            Text(
                "GIF",
                color = Color.Black,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ChatNeon.XpGreen)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

/** Loading skeleton with a sweeping neon shimmer. */
@Composable
fun ShimmerBlock(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "shimmer_x"
    )
    Box(
        modifier = modifier
            .background(ChatNeon.Plum)
            .drawWithContent {
                drawContent()
                val w = size.width
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, ChatNeon.Pink.copy(alpha = 0.10f), ChatNeon.Cyan.copy(alpha = 0.16f), Color.Transparent),
                        start = Offset(w * x - w * 0.6f, 0f),
                        end = Offset(w * x, size.height)
                    )
                )
            }
    )
}
