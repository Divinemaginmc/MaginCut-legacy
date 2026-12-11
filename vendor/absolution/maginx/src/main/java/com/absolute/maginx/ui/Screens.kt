package com.absolute.maginx.ui

import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.absolute.maginx.BuildConfig
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.ai.Cat
import com.absolute.maginx.ai.Gateways
import com.absolute.maginx.ai.Template
import com.absolute.maginx.ai.Templates
import com.absolute.maginx.ai.ImageGen
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.ai.LiveTools
import com.absolute.maginx.util.Media
import java.io.File

/** All pages of the app (simple state navigation, no nav library). */
sealed class Page {
    object Home : Page()
    object Owner : Page()
    object Images : Page()
    object Library : Page()
    object Customize : Page()
    object Plugins : Page()
    object Explore : Page()
    object Projects : Page()
    data class ProjectDetail(val id: String) : Page()
    object Settings : Page()
    object Memory : Page()
    object Instructions : Page()
    object Personality : Page()
    object Connect : Page()
    object Voice : Page()
    object Voices : Page()
    object Linux : Page()
    object Termux : Page()
}

// =========================================================================== Images

/** Friendly titles for the key editor dialog. */
private val KEY_LABELS = mapOf(
    "OPENROUTER_API_KEY" to "OpenRouter key"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagesScreen(vm: MxViewModel, onBack: () -> Unit, onImage: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var prompt by rememberSaveable { mutableStateOf("") }
    var aspect by remember { mutableStateOf(ImageGen.aspects[0]) }
    var lastPrompt by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<Template?>(null) }
    val ctx = LocalContext.current
    // Photo templates: the instruction waiting for the user's photo, and the camera output file.
    var pendingEdit by remember { mutableStateOf<String?>(null) }
    var camUri by remember { mutableStateOf<Uri?>(null) }
    val startEdit: (String) -> Unit = { path ->
        pendingEdit?.let { ins -> vm.editPhoto(path, ins, aspect) }
        pendingEdit = null
        detail = null
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) Media.importPhoto(ctx, uri, vm.store.photosDir)?.let { startEdit(it.absolutePath) } else pendingEdit = null
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = camUri
        if (ok && u != null) Media.importPhoto(ctx, u, vm.store.photosDir)?.let { startEdit(it.absolutePath) } else pendingEdit = null
    }
    val cats = Cat.values().toList()
    val shown = Templates.of(cats[tab])
    val mine = vm.library.filter { it.kind == "image" && it.name.startsWith("mx_") }

    DisposableEffect(Unit) {
        vm.fillPreviews()
        onDispose { vm.stopPreviews() }
    }

    Column(Modifier.fillMaxSize().background(Mx.Bg).imePadding()) {
        PageBar("Images", onBack)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (vm.imageBusy || vm.lastImage != null || vm.imageError != null) {
                item(span = { GridItemSpan(2) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Mx.Surface), contentAlignment = Alignment.Center) {
                        when {
                            vm.imageBusy -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                                CircularProgressIndicator(color = Mx.Blue)
                                Spacer(Modifier.height(12.dp))
                                Text(if (vm.lastEdit != null) "Restyling your photo…" else "Creating your image…", color = Mx.Text)
                                Text(if (vm.lastEdit != null) "Usually 20–60 seconds" else "Usually 10–40 seconds", color = Mx.Sub, fontSize = 13.sp)
                            }
                            vm.imageError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(vm.imageError.orEmpty(), color = Mx.Sub, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                                TextButton(onClick = {
                                    val e = vm.lastEdit
                                    if (e != null) vm.editPhoto(e.first, e.second, aspect) else vm.generateImage(lastPrompt, aspect)
                                }) { Text("Retry") }
                            }
                            else -> vm.lastImage?.let { p ->
                                AsyncImage(File(p), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clickable { onImage(p) })
                            }
                        }
                    }
                }
                if (vm.lastImage != null && !vm.imageBusy) {
                    item(span = { GridItemSpan(2) }) {
                        ImageActions(vm, vm.lastImage.orEmpty(), onRegenerate = {
                            val e = vm.lastEdit
                            if (e != null) vm.editPhoto(e.first, e.second, aspect) else vm.generateImage(lastPrompt.ifBlank { prompt }, aspect)
                        })
                    }
                }
            }
            item(span = { GridItemSpan(2) }) { TextTabs(cats.map { it.label }, tab, { tab = it }, Modifier.padding(start = 0.dp)) }
            items(shown, key = { it.id }) { t ->
                TemplateTile(t, vm.previewModel(t)) { detail = t }
            }
            if (mine.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) { Text("My images", color = Mx.Sub, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
                items(mine, key = { it.path }) { it2 ->
                    AsyncImage(
                        File(it2.path), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).clickable { onImage(it2.path) }
                    )
                }
            }
        }
        // composer
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                ImageGen.aspects.forEach { a -> Chip(a.label, a == aspect) { aspect = a } }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(Mx.Surface2).padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (prompt.isEmpty()) Text("Describe an image", color = Mx.Sub, fontSize = 16.sp)
                    BasicTextField(
                        prompt, { prompt = it }, maxLines = 4,
                        textStyle = TextStyle(color = Mx.Text, fontSize = 16.sp), cursorBrush = SolidColor(Mx.Blue),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(8.dp))
                RoundIcon(
                    Icons.Outlined.ArrowUpward, "Create",
                    { if (prompt.isNotBlank() && !vm.imageBusy) { lastPrompt = prompt; vm.generateImage(prompt, aspect) } },
                    size = 46.dp, bg = if (prompt.isBlank()) Mx.Pill else Color.White, tint = if (prompt.isBlank()) Mx.Sub else Color.Black
                )
            }
        }
    }

    detail?.let { t ->
        ModalBottomSheet(onDismissRequest = { detail = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Mx.Surface) {
            TemplateSheet(
                t = t,
                preview = vm.previewModel(t),
                startAspect = aspect,
                busy = vm.imageBusy,
                onAddToPrompt = { text -> prompt = text; detail = null },
                onChoosePhoto = { ins -> pendingEdit = ins; pickPhoto.launch("image/*") },
                onTakePhoto = { ins ->
                    pendingEdit = ins
                    val f = File(vm.store.photosDir, "cam_${System.currentTimeMillis()}.jpg")
                    val u = runCatching { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f) }.getOrNull()
                    if (u != null) { camUri = u; takePhoto.launch(u) } else Toast.makeText(ctx, "Camera not available", Toast.LENGTH_SHORT).show()
                },
                onCreate = { text, a ->
                    aspect = a
                    prompt = text
                    lastPrompt = text
                    vm.generateImage(text, a)
                    detail = null
                }
            )
        }
    }
}

/** Template tile: gradient + emoji fallback underneath, preview on top when it exists. Never blank. */
@Composable
private fun TemplateTile(
    t: Template,
    preview: Any?,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(0.8f),
    onClick: () -> Unit
) {
    val (c1, c2) = t.colors
    Box(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(c1), Color(c2))))
            .clickable(onClick = onClick)
    ) {
        Text(t.emoji, fontSize = 44.sp, modifier = Modifier.align(Alignment.Center))
        if (preview != null) {
            AsyncImage(preview, t.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0xCC000000)))))
        if (t.edit != null) {
            Text(
                "📷 Your photo", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Text(t.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

/** Template detail: big preview, editable prompt, aspect ratio, Create / Edit in composer. */
@Composable
private fun TemplateSheet(
    t: Template,
    preview: Any?,
    startAspect: ImageGen.Aspect,
    busy: Boolean,
    onAddToPrompt: (String) -> Unit,
    onChoosePhoto: (String) -> Unit,
    onTakePhoto: (String) -> Unit,
    onCreate: (String, ImageGen.Aspect) -> Unit
) {
    val photoMode = t.edit != null
    var text by remember(t.id) { mutableStateOf(t.edit ?: t.prompt) }
    var a by remember(t.id) { mutableStateOf(startAspect) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
        TemplateTile(t, preview, Modifier.fillMaxWidth().aspectRatio(1.25f)) {}
        Spacer(Modifier.height(14.dp))
        Text(t.name, color = Mx.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (photoMode) "Uses your own photo. MAGIN X keeps your face and changes the style. You can tweak the style below."
            else "Edit the description. Swap in your own subject, colours or mood.",
            color = Mx.Sub, fontSize = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        MxField(text, { text = it }, "Prompt", minLines = 3)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ImageGen.aspects.forEach { x -> Chip(x.label, x == a) { a = x } }
        }
        Spacer(Modifier.height(16.dp))
        if (photoMode) {
            Text(
                if (busy) "Working…" else "🖼️  Choose photo",
                color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (busy) Mx.Pill else Color.White)
                    .clickable(enabled = !busy && text.isNotBlank()) { onChoosePhoto(text.trim()) }.padding(vertical = 14.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "📷  Take photo", color = Mx.Text, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Mx.Surface2)
                    .clickable(enabled = !busy && text.isNotBlank()) { onTakePhoto(text.trim()) }.padding(vertical = 13.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Your photo is sent only to the image engine to make this picture.",
                color = Mx.Faint, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
        } else {
            Text(
                if (busy) "Creating…" else "✨ Create this image",
                color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (busy) Mx.Pill else Color.White)
                    .clickable(enabled = !busy && text.isNotBlank()) { onCreate(text.trim(), a) }.padding(vertical = 14.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Edit in prompt box", color = Mx.Text, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Mx.Surface2)
                    .clickable { onAddToPrompt(text.trim()) }.padding(vertical = 13.dp)
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ImageActions(vm: MxViewModel, path: String, onRegenerate: () -> Unit) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("⬇ Download") {
            val ok = Media.saveToGallery(ctx, File(path))
            Toast.makeText(ctx, if (ok) "Saved to Pictures/MAGIN X" else "Saved in Library", Toast.LENGTH_SHORT).show()
        }
        Chip("↻ Regenerate", onClick = onRegenerate)
        Chip("Share") { Media.share(ctx, File(path), "image/jpeg") }
    }
}

// =========================================================================== Library

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(vm: MxViewModel, onBack: () -> Unit, onImage: (String) -> Unit, onAsk: () -> Unit) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { vm.refreshLibrary() }
    val favs = vm.store.favorites()
    val shown = when (tab) {
        0 -> vm.library.take(12)
        1 -> vm.library.filter { it.path in favs }
        else -> vm.library.toList()
    }
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Library", onBack)
        TextTabs(listOf("Suggested", "Favorites", "All"), tab, { tab = it })
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.Image, null, tint = Mx.Faint, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (tab == 1) "Long-press anything to add it to Favorites." else "Images you create and files you upload will appear here.",
                    color = Mx.Sub, textAlign = TextAlign.Center
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.navigationBarsPadding()
            ) {
                items(shown, key = { it.path }) { item ->
                    var menu by remember { mutableStateOf(false) }
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Mx.Surface)
                            .combinedClickable(
                                onClick = { if (item.kind == "image") onImage(item.path) else { vm.askAbout(item); onAsk() } },
                                onLongClick = { menu = true }
                            )
                    ) {
                        if (item.kind == "image") {
                            AsyncImage(File(item.path), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = Mx.Sub, modifier = Modifier.size(30.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(item.name, color = Mx.Text, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            }
                        }
                        if (item.path in favs) {
                            Icon(Icons.Outlined.Favorite, null, tint = Color(0xFFFF5C7A), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (item.path in favs) "Remove favorite" else "Add to favorites") },
                                leadingIcon = { Icon(if (item.path in favs) Icons.Outlined.FavoriteBorder else Icons.Outlined.Favorite, null) },
                                onClick = { menu = false; vm.toggleFavorite(item.path) }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Ask MAGIN X about it") },
                                leadingIcon = { Icon(Icons.Outlined.ChatBubbleOutline, null) },
                                onClick = { menu = false; vm.askAbout(item); onAsk() }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Outlined.Share, null) },
                                onClick = { menu = false; Media.share(ctx, File(item.path), if (item.kind == "image") "image/jpeg" else "*/*") }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Delete", color = Mx.Danger) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = Mx.Danger) },
                                onClick = { menu = false; vm.deleteLibraryItem(item.path) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================== Customize & friends

@Composable
fun CustomizeScreen(vm: MxViewModel, onBack: () -> Unit, go: (Page) -> Unit) {
    val persona = Personas.byId(vm.store.str("persona", "default"))
    Column(Modifier.fillMaxSize().background(Mx.Bg).verticalScroll(rememberScrollState())) {
        PageBar("Customize", onBack)
        Spacer(Modifier.height(8.dp))
        Group {
            ListRow(Icons.Outlined.Extension, "Plugins", "Web search, images, voice and more") { go(Page.Plugins) }
            RowDivider()
            if (com.absolute.maginx.linux.LinuxRules.config.anyTier()) {
                ListRow(
                    Icons.Outlined.Code, "Linux",
                    if (vm.linux.connected) "Connected · terminal, npm, npx for the AI"
                    else if (vm.linux.tier.isBlank()) "Give the AI a terminal: npm, npx, Python" else "Set up · not connected"
                ) { go(Page.Linux) }
                RowDivider()
            }
            ListRow(Icons.Outlined.Memory, "Memory", if (vm.memoryOn) "On · ${vm.memories.size} saved" + (if (!vm.mind.isEmpty) " · knows you" else "") else "Off") { go(Page.Memory) }
            RowDivider()
            ListRow(Icons.Outlined.Psychology, "Personality", "${persona.emoji} ${persona.name}") { go(Page.Personality) }
            RowDivider()
            ListRow(Icons.Outlined.Person, "Custom instructions", vm.aboutName.ifBlank { "Tell MAGIN X about you" }) { go(Page.Instructions) }
            RowDivider()
            ListRow(Icons.Outlined.Hub, "Connect", "AI engine & your own router") { go(Page.Connect) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun PersonalityScreen(vm: MxViewModel, onBack: () -> Unit) {
    var selected by remember { mutableStateOf(vm.store.str("persona", "default")) }
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Personality", onBack)
        Text(
            "Default personality for new chats. You can also switch any time from the pill at the top or the chip above the composer.",
            color = Mx.Sub, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Box(Modifier.weight(1f)) {
            PersonaSheet(selected, heat = vm.heat, onHeat = { vm.setHeatPref(it) }) { id ->
                selected = id
                vm.setDefaultPersona(id)
            }
        }
    }
}

@Composable
fun ExploreScreen(vm: MxViewModel, onBack: () -> Unit, onStart: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Explore", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.navigationBarsPadding()) {
            item { Text("Personalities", color = Mx.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            item { Text("Each one thinks differently. Tap to start a chat.", color = Mx.Sub, fontSize = 14.sp) }
            items(Personas.all, key = { it.id }) { p ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Mx.Surface)
                        .clickable { vm.newChat(); vm.setPersona(p.id); onStart() }.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(Mx.Pill), contentAlignment = Alignment.Center) { Text(p.emoji, fontSize = 24.sp) }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = Mx.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(p.tagline, color = Mx.Sub, fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        p.suggestions.take(3).forEach { (e, s) ->
                            Text("$e $s", color = Mx.Text, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2).padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

private data class Plugin(val icon: ImageVector, val name: String, val by: String, val desc: String, val key: String)

private val plugins = listOf(
    Plugin(Icons.Outlined.Language, "Web Search", "MAGIN X", "Looks things up live and cites sources.", "web"),
    Plugin(Icons.Outlined.Image, "Image Creator", "MAGIN X", "Draw anything (type /image or \"draw a …\"), or attach a photo and say \"turn this into anime\".", "image"),
    Plugin(Icons.AutoMirrored.Outlined.VolumeUp, "Voice Replies", "Neural voices", "Reads every answer out loud in your chosen voice.", "voice"),
    Plugin(Icons.Outlined.Memory, "Memory", "MAGIN X", "Learns your name, city and favourites automatically, plus anything you say \"Remember…\".", "memory"),
    Plugin(Icons.Outlined.Lightbulb, "Think Longer", "MAGIN X", "Slower, deeper answers for hard problems.", "deep"),
    Plugin(Icons.Outlined.Mic, "Dictation", "Android", "Talk instead of typing with the mic.", "always"),
    Plugin(Icons.AutoMirrored.Outlined.InsertDriveFile, "File Reader", "MAGIN X", "Attach text, code or CSV files and ask about them.", "always"),
    Plugin(Icons.Outlined.AutoAwesome, "Vision", "MAGIN X", "Send photos and ask what's in them.", "always")
)

/** One row in the plugin store: either a live-data plugin (LiveTools) or a built-in feature. */
private data class StoreItem(
    val id: String, val name: String, val by: String, val desc: String, val section: String,
    val emoji: String? = null, val icon: ImageVector? = null, val example: String? = null, val builtInKey: String? = null
)

/**
 * Codex: the keyword tools (weather, crypto, dictionary...) and built-in features. They run by themselves when a message
 * matches, before the AI answers. Real plugins (tools the AI calls) live in the other tabs of the plugin store.
 */
@Composable
internal fun CodexTab(vm: MxViewModel, onTry: (String) -> Unit, modifier: Modifier = Modifier) {
    var webAuto by remember { mutableStateOf(vm.store.bool("web_auto", false)) }
    var query by rememberSaveable { mutableStateOf("") }
    val tick = vm.plugTick
    val items = remember {
        LiveTools.plugs.map { StoreItem(it.id, it.name, it.by, it.desc, it.category, emoji = it.emoji, example = it.example) } +
            plugins.map { StoreItem("b_" + it.key + it.name, it.name, it.by, it.desc, "Built in", icon = it.icon, builtInKey = it.key) }
    }
    val q = query.trim().lowercase()
    val shown = items.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.desc.lowercase().contains(q) || it.by.lowercase().contains(q) }
    fun isOn(it: StoreItem): Boolean = if (it.builtInKey == null) (tick >= 0 && vm.plugOn(it.id)) else when (it.builtInKey) {
        "web" -> webAuto
        "voice" -> vm.autoSpeak
        "memory" -> vm.memoryOn
        "deep" -> vm.deep
        "image" -> vm.imageMode
        else -> true
    }
    val installed = items.count { it.builtInKey == null && isOn(it) }

    Column(modifier) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f).navigationBarsPadding()) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF1B2A4A), Color(0xFF3A1F4F)))).padding(20.dp)) {
                    Text("Codex", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Instant skills: live data and built-in features. All free, no sign-up.", color = Color(0xFFCFD8FF), fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("$installed codex skills on · they switch on by themselves when your message needs them", color = Color(0xFFB8C4F0), fontSize = 12.sp)
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Mx.Surface2).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Search, null, tint = Mx.Sub, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search the codex", color = Mx.Sub, fontSize = 16.sp)
                        BasicTextField(
                            query, { query = it }, singleLine = true,
                            textStyle = TextStyle(color = Mx.Text, fontSize = 16.sp), cursorBrush = SolidColor(Mx.Blue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (shown.isEmpty()) {
                item { Text("Nothing in the codex matches \"$query\".", color = Mx.Sub, modifier = Modifier.padding(8.dp)) }
            }
            shown.groupBy { it.section }.forEach { (section, list) ->
                item(key = "h_$section") { Text(section, color = Mx.Sub, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
                items(list, key = { it.id }) { p ->
                    val on = isOn(p)
                    val locked = p.builtInKey == "always"
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Mx.Surface2), contentAlignment = Alignment.Center) {
                                if (p.icon != null) Icon(p.icon, null, tint = Mx.Text, modifier = Modifier.size(24.dp))
                                else Text(p.emoji.orEmpty(), fontSize = 22.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text(p.by, color = Mx.Faint, fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (locked) "Built in" else if (on) "On" else "Add",
                                color = if (on && !locked) Color.Black else Mx.Text,
                                fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on && !locked) Color.White else Mx.Pill)
                                    .clickable(enabled = !locked) {
                                        when (p.builtInKey) {
                                            null -> vm.setPlug(p.id, !on)
                                            "web" -> { webAuto = !webAuto; vm.store.putBool("web_auto", webAuto); vm.webToggle = webAuto }
                                            "voice" -> vm.setAutoSpeakPref(!vm.autoSpeak)
                                            "memory" -> vm.setMemoryPref(!vm.memoryOn)
                                            "deep" -> vm.setDeepPref(!vm.deep)
                                            "image" -> { vm.imageMode = !vm.imageMode }
                                        }
                                    }.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(p.desc, color = Mx.Sub, fontSize = 13.sp)
                        if (p.example != null && on) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Try: \u201C${p.example}\u201D", color = Mx.Text, fontSize = 13.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2).clickable { onTry(p.example) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "Live data comes from Open-Meteo, ExchangeRate-API, CoinGecko, Free Dictionary, Jikan (MyAnimeList) and Open Library. " +
                        "Only the words needed for the lookup (a city, a currency, a title) are sent to them.",
                    color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(4.dp)
                )
            }
        }
    }
}

@Composable
fun MemoryScreen(vm: MxViewModel, onBack: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<com.absolute.maginx.data.Memory?>(null) }
    val p = vm.mind
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Memory", onBack) {
            RoundIcon(Icons.Outlined.Add, "Add memory", { adding = true }, bg = Color.Transparent)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Group {
                    ToggleRow(Icons.Outlined.Memory, "Reference saved memories", "Say \"Remember that…\" in any chat", vm.memoryOn) { vm.setMemoryPref(it) }
                    ToggleRow(Icons.Outlined.Psychology, "Learn about me from chats", "MAGIN X keeps a profile of you and how you like answers", vm.mindOn) { vm.setMindPref(it) }
                }
            }
            item { SectionLabel("What MAGIN X knows about you") }
            item {
                Column(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mx.Surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (p.isEmpty) {
                        Text(
                            if (vm.mindOn) "Nothing yet. Chat normally: after a few messages MAGIN X writes down who you are, what you're working on and how you like replies, the way ChatGPT's memory does."
                            else "Learning is off. Turn on \"Learn about me from chats\" to let MAGIN X build a profile of you.",
                            color = Mx.Sub, fontSize = 14.sp, lineHeight = 20.sp
                        )
                    } else {
                        if (p.summary.isNotBlank()) Text(p.summary, color = Mx.Text, fontSize = 15.sp, lineHeight = 22.sp)
                        MindLine("Personality", p.traits.joinToString(" · "))
                        MindLine("How you like answers", p.style)
                        MindLine("Interests", p.interests.joinToString(" · "))
                        MindLine("Goals", p.goals.joinToString(" · "))
                        MindLine("Avoid", p.avoid.joinToString(" · "))
                        val ago = ((System.currentTimeMillis() - p.updated) / 60_000L).coerceAtLeast(0)
                        Text(
                            "Based on ${p.basedOn} of your messages · updated " + when {
                                ago < 1 -> "just now"; ago < 60 -> "$ago min ago"; ago < 1440 -> "${ago / 60} h ago"; else -> "${ago / 1440} days ago"
                            },
                            color = Mx.Faint, fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Chip(if (vm.mindBusy) "Analysing…" else "Update now") { if (!vm.mindBusy) vm.learnNow() }
                        Chip("Edit") { editingProfile = true }
                        if (!p.isEmpty) Chip("Forget") { confirmForget = true }
                    }
                }
            }
            item { SectionLabel("Saved memories (${vm.memories.size})") }
            if (vm.memories.isEmpty()) {
                item { Text("Nothing saved yet. Try: \"Remember that I'm learning Kotlin.\"", color = Mx.Faint, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
            }
            items(vm.memories, key = { it.id }) { m ->
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Mx.Surface)
                        .clickable { editing = m }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(m.text, color = Mx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.Delete, "Delete", tint = Mx.Sub, modifier = Modifier.size(20.dp).clickable { vm.deleteMemory(m.id) })
                }
            }
            if (vm.memories.isNotEmpty()) {
                item {
                    Text("Clear all memories", color = Mx.Danger, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp).clickable { confirmClear = true })
                }
            }
            item {
                Text(
                    "Memory syncs to your MAGIN X account with your chats (compressed), so it comes back on a new phone or after a reset once you sign in.",
                    color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }
    }
    if (adding) {
        var t by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false }, containerColor = Mx.Surface2,
            title = { Text("Add memory", color = Mx.Text) },
            text = { MxField(t, { t = it }, "Something MAGIN X should remember", minLines = 2) },
            confirmButton = { TextButton(onClick = { vm.addMemory(t); adding = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } }
        )
    }
    editing?.let { m ->
        var t by remember(m.id) { mutableStateOf(m.text) }
        AlertDialog(
            onDismissRequest = { editing = null }, containerColor = Mx.Surface2,
            title = { Text("Edit memory", color = Mx.Text) },
            text = { MxField(t, { t = it }, "Memory", minLines = 2) },
            confirmButton = { TextButton(onClick = { vm.editMemory(m.id, t); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
    if (editingProfile) {
        var summary by remember { mutableStateOf(p.summary) }
        var traits by remember { mutableStateOf(p.traits.joinToString(", ")) }
        var styleText by remember { mutableStateOf(p.style) }
        var interests by remember { mutableStateOf(p.interests.joinToString(", ")) }
        var goals by remember { mutableStateOf(p.goals.joinToString(", ")) }
        var avoid by remember { mutableStateOf(p.avoid.joinToString(", ")) }
        fun split(v: String) = v.split(',', '·').map { it.trim() }.filter { it.isNotBlank() }
        AlertDialog(
            onDismissRequest = { editingProfile = false }, containerColor = Mx.Surface2,
            title = { Text("Your profile", color = Mx.Text) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { MxField(summary, { summary = it }, "Who you are", minLines = 3) }
                    item { MxField(traits, { traits = it }, "Personality (comma separated)") }
                    item { MxField(styleText, { styleText = it }, "How you like answers", minLines = 2) }
                    item { MxField(interests, { interests = it }, "Interests") }
                    item { MxField(goals, { goals = it }, "Goals") }
                    item { MxField(avoid, { avoid = it }, "Things to avoid") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveMind(p.copy(summary = summary.trim(), traits = split(traits), style = styleText.trim(), interests = split(interests), goals = split(goals), avoid = split(avoid)))
                    editingProfile = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingProfile = false }) { Text("Cancel") } }
        )
    }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false }, containerColor = Mx.Surface2,
            title = { Text("Forget your profile?", color = Mx.Text) },
            text = { Text("MAGIN X will forget its analysis of you. Saved memories below stay unless you delete them.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.forgetMind(); confirmForget = false }) { Text("Forget", color = Mx.Danger) } },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } }
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false }, containerColor = Mx.Surface2,
            title = { Text("Clear all memories?", color = Mx.Text) },
            text = { Text("MAGIN X will forget everything it saved about you.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.clearMemories(); confirmClear = false }) { Text("Clear", color = Mx.Danger) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MindLine(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(label, color = Mx.Faint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = Mx.Text, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
fun InstructionsScreen(vm: MxViewModel, onBack: () -> Unit) {
    var name by remember { mutableStateOf(vm.aboutName) }
    var work by remember { mutableStateOf(vm.aboutWork) }
    var more by remember { mutableStateOf(vm.aboutMore) }
    var style by remember { mutableStateOf(vm.style) }
    Column(Modifier.fillMaxSize().background(Mx.Bg).imePadding()) {
        PageBar("Custom instructions", onBack) {
            TextButton(onClick = { vm.saveInstructions(name, work, more, style); onBack() }) { Text("Save", color = Mx.Blue) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            MxField(name, { name = it }, "What should MAGIN X call you?")
            MxField(work, { work = it }, "What do you do?")
            MxField(more, { more = it }, "Anything else MAGIN X should know about you?", minLines = 3)
            MxField(style, { style = it }, "How should MAGIN X respond? (e.g. short, funny, Japanese)", minLines = 3)
        }
    }
}

@Composable
fun ConnectScreen(vm: MxViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var routerSetup by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Mx.Bg).verticalScroll(rememberScrollState())) {
        PageBar("Connect", onBack)
        Text(
            "MAGIN X picks the fastest engine for every message by itself. Leave it on Auto, or connect your own AI router.",
            color = Mx.Sub, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        // One overall result: which engines exist and which one answered stay internal.
        val oks = vm.engineStatus.values.filter { it.startsWith("✅") }
        val fastest = oks.mapNotNull { it.removePrefix("✅").trim().substringBefore(' ').toDoubleOrNull() }.minOrNull()
        val summary = when {
            vm.testingEngines -> "Checking the connection…"
            vm.engineStatus.isEmpty() -> "⚡ Check connection"
            fastest != null -> "✅ MAGIN X is answering · ${"%.1f".format(fastest)} s · check again"
            else -> "❌ No answer · check your internet, then tap to retry"
        }
        Text(
            summary,
            color = if (vm.testingEngines) Mx.Sub else Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(50))
                .background(if (vm.testingEngines) Mx.Pill else Color.White).clickable(enabled = !vm.testingEngines) { vm.testEngines() }
                .padding(vertical = 12.dp)
        )
        SectionLabel("Engine")
        Group {
            EngineRow("Auto (recommended)", "The fastest available engine answers, with automatic fallback", vm.gateway == "auto", true) { vm.setGatewayPref("auto") }
            if (Gateways.cloud != null) {
                RowDivider()
                EngineRow("MAGIN X cloud", "Always use the MAGIN X cloud engine", vm.gateway == Gateways.CLOUD, true) { vm.setGatewayPref(Gateways.CLOUD) }
            }
            RowDivider()
            val ownReady = tick >= 0 && vm.gatewayReady(Gateways.OWN_ROUTER)
            EngineRow(
                "Your router",
                if (ownReady) "Your 9Router · answers first in Auto" else "Not set up · tap to connect your 9Router",
                vm.gateway == Gateways.OWN_ROUTER, ownReady
            ) { if (ownReady) vm.setGatewayPref(Gateways.OWN_ROUTER) else routerSetup = true }
        }
        SectionLabel("Your own AI router")
        Group {
            val set = tick >= 0 && vm.gatewayReady(Gateways.OWN_ROUTER)
            ListRow(
                Icons.Outlined.Key, "9Router",
                if (set) "Connected at ${Gateways.routerBase(vm.keyFor("NINEROUTER_URL"))}"
                else "Use the 9Router on this phone (Termux) or your PC (Tailscale)"
            ) { routerSetup = true }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (routerSetup) {
        RouterDialog(vm, onClose = { routerSetup = false; tick++ })
    }
    editing?.let { k ->
        var v by remember(k) { mutableStateOf(vm.userKey(k)) }
        AlertDialog(
            onDismissRequest = { editing = null }, containerColor = Mx.Surface2,
            title = { Text(KEY_LABELS[k] ?: (k.removeSuffix("_API_KEY").lowercase().replaceFirstChar { it.uppercase() } + " key"), color = Mx.Text) },
            text = { MxField(v, { v = it }, "Paste key (leave empty to use built-in)") },
            confirmButton = {
                TextButton(onClick = {
                    vm.setKey(k, v); editing = null; tick++
                    Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

/** 9Router setup: address, API key, model (picked from the router's own list). Stored only on this phone. */
@Composable
private fun RouterDialog(vm: MxViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(vm.keyFor("NINEROUTER_URL")) }
    var key by remember { mutableStateOf(vm.userKey("NINEROUTER_API_KEY")) }
    var model by remember { mutableStateOf(vm.userKey("NINEROUTER_MODEL")) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Mx.Surface2,
        title = { Text("Connect 9Router", color = Mx.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "In the 9Router dashboard: API Keys → Create Key (name it MAGIN X), copy it here, then tap Find models. " +
                        "On this phone the address is http://127.0.0.1:20128/v1. On a PC, use its Tailscale address.",
                    color = Mx.Sub, fontSize = 13.sp
                )
                MxField(url, { url = it }, "Router address")
                MxField(key, { key = it }, "API key (sk-…)")
                MxField(model, { model = it }, "Model, e.g. kr/claude-sonnet-4.5")
                Text(
                    if (busy) "Asking the router…" else "Find models",
                    color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (busy) Mx.Pill else Color.White)
                        .clickable(enabled = !busy) {
                            busy = true; note = null
                            vm.loadRouterModels(url, key) { ids, err ->
                                busy = false; models = ids; note = err ?: "${ids.size} models. Tap one to use it."
                                if (model.isBlank() && ids.isNotEmpty()) model = ids.first()
                            }
                        }
                        .padding(vertical = 10.dp)
                )
                note?.let { Text(it, color = if (models.isEmpty()) Color(0xFFFF8A80) else Mx.Sub, fontSize = 13.sp) }
                models.take(40).forEach { id ->
                    Text(
                        (if (id == model) "✓ " else "") + id, color = if (id == model) Mx.Blue else Mx.Text, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { model = id }.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.setKey("NINEROUTER_URL", Gateways.routerBase(url))
                vm.setKey("NINEROUTER_API_KEY", key)
                vm.setKey("NINEROUTER_MODEL", model)
                Toast.makeText(ctx, if (key.isNotBlank() && model.isNotBlank()) "9Router connected" else "Saved (add a key and a model to use it)", Toast.LENGTH_SHORT).show()
                onClose()
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = {
                vm.setKey("NINEROUTER_API_KEY", ""); vm.setKey("NINEROUTER_MODEL", "")
                if (vm.gateway == Gateways.OWN_ROUTER) vm.setGatewayPref("auto")
                onClose()
            }) { Text("Disconnect") }
        }
    )
}

@Composable
private fun EngineRow(title: String, sub: String, selected: Boolean, ready: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (ready) Color(0xFF3DDC84) else Mx.Faint))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Mx.Text, fontSize = 16.sp)
            Text(sub, color = Mx.Sub, fontSize = 13.sp)
        }
        if (selected) Text("✓", color = Mx.Blue, fontSize = 18.sp)
    }
}

// =========================================================================== Projects

@Composable
fun ProjectsScreen(vm: MxViewModel, onBack: () -> Unit, open: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Projects", onBack) { RoundIcon(Icons.Outlined.Add, "New project", { creating = true }, bg = Color.Transparent) }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "Projects keep chats, and instructions that apply to all of them, in one place.",
                    color = Mx.Sub, fontSize = 14.sp
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface).clickable { creating = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Add, null, tint = Mx.Text)
                    Spacer(Modifier.width(12.dp))
                    Text("New project", color = Mx.Text, fontSize = 16.sp)
                }
            }
            items(vm.projects, key = { it.id }) { p ->
                val count = vm.threads.count { it.projectId == p.id }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface).clickable { open(p.id) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(p.emoji, fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text("$count chat${if (count == 1) "" else "s"}", color = Mx.Sub, fontSize = 13.sp)
                    }
                }
            }
        }
    }
    if (creating) {
        ProjectDialog(null, onDismiss = { creating = false }) { n, e, i ->
            val p = vm.createProject(n, e, i)
            creating = false
            open(p.id)
        }
    }
}

@Composable
private fun ProjectDialog(initial: com.absolute.maginx.data.Project?, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var emoji by remember { mutableStateOf(initial?.emoji ?: "📁") }
    var instr by remember { mutableStateOf(initial?.instructions.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Mx.Surface2,
        title = { Text(if (initial == null) "New project" else "Edit project", color = Mx.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("📁", "💼", "📚", "🎮", "🎬", "💡", "🧪", "✈️", "💪", "🎵").forEach { e ->
                        Text(e, fontSize = 22.sp, modifier = Modifier.clip(CircleShape).background(if (e == emoji) Mx.BlueSoft else Color.Transparent).clickable { emoji = e }.padding(6.dp))
                    }
                }
                MxField(name, { name = it }, "Project name")
                MxField(instr, { instr = it }, "Instructions for every chat in this project", minLines = 3)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, emoji, instr) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ProjectDetailScreen(vm: MxViewModel, id: String, onBack: () -> Unit, onOpenChat: () -> Unit) {
    val p = vm.projects.firstOrNull { it.id == id }
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val chats = vm.threads.filter { it.projectId == id }
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("${p.emoji}  ${p.name}", onBack) {
            RoundIcon(Icons.Outlined.Edit, "Edit", { editing = true }, bg = Color.Transparent)
            RoundIcon(Icons.Outlined.Delete, "Delete", { confirmDelete = true }, bg = Color.Transparent)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Mx.Blue).clickable { vm.newChat(id); onOpenChat() }.padding(14.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Add, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("New chat in ${p.name}", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
            if (p.instructions.isNotBlank()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mx.Surface).padding(14.dp)) {
                        Text("Instructions", color = Mx.Sub, fontSize = 13.sp)
                        Text(p.instructions, color = Mx.Text, fontSize = 15.sp)
                    }
                }
            }
            items(chats, key = { it.id }) { t ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mx.Surface).clickable { vm.open(t.id); onOpenChat() }.padding(14.dp)
                ) {
                    Text(t.title, color = Mx.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.messages.lastOrNull()?.text.orEmpty().take(90), color = Mx.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (editing) {
        ProjectDialog(p, onDismiss = { editing = false }) { n, e, i ->
            vm.updateProject(p.copy(name = n.ifBlank { p.name }, emoji = e, instructions = i))
            editing = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false }, containerColor = Mx.Surface2,
            title = { Text("Delete project?", color = Mx.Text) },
            text = { Text("Chats stay, they just leave the project.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteProject(id); onBack() }) { Text("Delete", color = Mx.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================== Settings

@Composable
fun SettingsScreen(vm: MxViewModel, onBack: () -> Unit, go: (Page) -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    var aboutTaps by remember { mutableIntStateOf(0) }
    var ownerAsk by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restoreBackup(uri)
    }
    LaunchedEffect(vm.backupMessage) {
        val msg = vm.backupMessage
        if (msg != null) {
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            vm.backupMessage = null
        }
    }
    Column(Modifier.fillMaxSize().background(Mx.Bg).verticalScroll(rememberScrollState())) {
        PageBar("Settings", onBack)
        AccountHeader(vm)
        UpdateRow(vm)
        AccountGroup(vm)
        SectionLabel("Personalization")
        Group {
            ListRow(Icons.Outlined.Tune, "Customize", null) { go(Page.Customize) }
            RowDivider()
            ListRow(Icons.Outlined.Person, "Custom instructions", null) { go(Page.Instructions) }
            RowDivider()
            ListRow(Icons.Outlined.Memory, "Memory", null) { go(Page.Memory) }
        }
        SectionLabel("Chat")
        Group {
            ListRow(Icons.Outlined.Hub, "AI engine", Gateways.publicLabel(vm.gateway)) { go(Page.Connect) }
            RowDivider()
            ListRow(
                Icons.Outlined.Code, "GitHub",
                if (vm.githubLogin.isNotBlank()) "Signed in as @${vm.githubLogin} · 5,000 requests an hour" else "Sign in so repo tools stop hitting GitHub's free limit"
            ) { vm.githubDialog = true }
            RowDivider()
            ToggleRow(Icons.Outlined.Lightbulb, "Think longer by default", "Deeper reasoning, slower", vm.deep) { vm.setDeepPref(it) }
            RowDivider()
            ToggleRow(Icons.Outlined.VerifiedUser, "Ask before risky actions", "Plugins must get your OK before they send, post, delete, pay or push", vm.confirmActions) { vm.setConfirmActionsPref(it) }
            RowDivider()
            ListRow(Icons.Outlined.RecordVoiceOver, "Voice", "Human-like neural voices · tap to preview", value = if (vm.voiceChoice == "auto") "Auto" else vm.activeVoice.name) { go(Page.Voices) }
            RowDivider()
            ToggleRow(Icons.AutoMirrored.Outlined.VolumeUp, "Read answers aloud", "Speaks every answer in your chosen voice", vm.autoSpeak) { vm.setAutoSpeakPref(it) }
        }
        vm.crashReport?.let { report ->
            SectionLabel("Last crash")
            Group {
                ListRow(Icons.Outlined.BugReport, "MAGIN X closed unexpectedly", "Tap to copy the report and send it to the developer", chevron = false) {
                    clipboard.setText(AnnotatedString(report))
                    Toast.makeText(ctx, "Crash report copied", Toast.LENGTH_SHORT).show()
                }
                RowDivider()
                ListRow(Icons.Outlined.Close, "Dismiss", null, chevron = false) { vm.dismissCrash() }
            }
        }
        SectionLabel("Backup")
        Group {
            ListRow(Icons.Outlined.Backup, "Back up chats now", "Save to Google Drive, Dropbox or your phone · last: ${vm.lastBackupLabel()}", chevron = false) {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).format(java.util.Date())
                runCatching { exportLauncher.launch("maginx-backup-$day.zip") }
            }
            RowDivider()
            ListRow(Icons.Outlined.Restore, "Restore from backup", "Pick a MAGIN X backup .zip", chevron = false) {
                runCatching { restoreLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
            }
            RowDivider()
            ListRow(Icons.Outlined.CloudDone, "Automatic Google backup", "On · chats and settings back up to your Google account with Android backup", chevron = false) {}
        }
        SectionLabel("Data controls")
        Group {
            ToggleRow(Icons.Outlined.Insights, "Share usage stats", "Anonymous counts (app version, phone model, messages sent). Never your chats.", vm.usageStats) { vm.setUsageStatsPref(it) }
            RowDivider()
            ListRow(
                Icons.Outlined.Delete, "Delete all chats",
                "${vm.threads.size} chats on this phone" + if (vm.account != null) " · also removed from your account" else "",
                titleColor = Mx.Danger, chevron = false
            ) { confirmClear = true }
        }
        SectionLabel("About")
        Group {
            ListRow(Icons.Outlined.Info, BuildConfig.MX_LABEL, "Part of the Absolution family", chevron = false) {
                // Hidden owner console: tap the version 7 times.
                if (vm.ownerToken != null) go(Page.Owner)
                else {
                    aboutTaps += 1
                    if (aboutTaps >= 7) { aboutTaps = 0; ownerAsk = true }
                }
            }
            if (vm.ownerToken != null) {
                RowDivider()
                ListRow(Icons.Outlined.Insights, "Owner console", "Users, devices, reports, announcements", chevron = true) { go(Page.Owner) }
            }
        }
        Text(
            "MAGIN X can make mistakes. Check important info. Not affiliated with OpenAI.",
            color = Mx.Faint, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp)
        )
    }
    if (ownerAsk) OwnerUnlockDialog(vm, onDismiss = { ownerAsk = false }, onOk = { ownerAsk = false; go(Page.Owner) })
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false }, containerColor = Mx.Surface2,
            title = { Text("Delete all chats?", color = Mx.Text) },
            text = { Text("This can't be undone.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.clearAllChats(); confirmClear = false }) { Text("Delete", color = Mx.Danger) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================== Image viewer

@Composable
fun ImageViewer(vm: MxViewModel, path: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var fav by remember(path) { mutableStateOf(vm.isFavorite(path)) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(File(path), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Outlined.Close, "Close", onClose, bg = Color(0x88000000))
                Spacer(Modifier.weight(1f))
                RoundIcon(if (fav) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Favorite", { vm.toggleFavorite(path); fav = !fav }, bg = Color(0x88000000))
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.Download, "Download", {
                    val ok = Media.saveToGallery(ctx, File(path))
                    Toast.makeText(ctx, if (ok) "Saved to Pictures/MAGIN X" else "Kept in Library", Toast.LENGTH_SHORT).show()
                }, bg = Color(0x88000000))
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.Share, "Share", { Media.share(ctx, File(path), "image/jpeg") }, bg = Color(0x88000000))
            }
        }
    }
}

// =========================================================================== Personality picker (sheet entry used by Customize)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonaPickerSheet(selected: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Mx.Surface) {
        PersonaSheet(selected, onPick = onPick)
    }
}

@Composable
fun RefreshHint(onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Mx.Pill).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Icon(Icons.Outlined.Refresh, null, tint = Mx.Text, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Refresh", color = Mx.Text)
    }
}
