package com.absolute.magincut.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.absolute.magincut.MainTab
import com.absolute.magincut.StudioDefaults
import com.absolute.magincut.data.ProjectSummaryRow
import com.absolute.magincut.timeline.AspectRatioPreset
import com.absolute.magincut.timeline.StudioTemplate
import com.absolute.magincut.timeline.StudioTemplates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StudioHomeScaffold(
    currentTab: MainTab,
    projects: List<ProjectSummaryRow>,
    defaults: StudioDefaults,
    busy: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onStartNewVideoProject: () -> Unit,
    onStartNewPhotoProject: () -> Unit,
    onCreateEmptyProject: () -> Unit,
    onUseTemplate: (StudioTemplate) -> Unit,
    onOpenProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onUpdateDefaults: (Int, Int, AspectRatioPreset) -> Unit,
    onClearCache: () -> Unit
) {
    var renameTarget by remember { mutableStateOf<ProjectSummaryRow?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ProjectSummaryRow?>(null) }

    Scaffold(
        containerColor = CutColors.HomeBg,
        bottomBar = {
            NavigationBar(
                containerColor = CutColors.HomeCard,
                tonalElevation = 0.dp
            ) {
                val items = listOf(
                    Triple(MainTab.EDIT, "Edit", Icons.Rounded.ContentCut),
                    Triple(MainTab.TEMPLATES, "Templates", Icons.Rounded.VideoLibrary),
                    Triple(MainTab.PROJECTS, "Projects", Icons.Rounded.Folder),
                    Triple(MainTab.ME, "Studio", Icons.Rounded.Person)
                )
                items.forEach { (tab, label, icon) ->
                    val selected = tab == currentTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = {
                            Text(
                                label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CutColors.HomeInk,
                            selectedTextColor = CutColors.HomeInk,
                            indicatorColor = CutColors.CyanSoft,
                            unselectedIconColor = CutColors.HomeMuted,
                            unselectedTextColor = CutColors.HomeMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to CutColors.HomeSkyTop,
                        0.32f to CutColors.HomeSkyMid,
                        0.68f to CutColors.HomeBg
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                when (currentTab) {
                    MainTab.EDIT -> EditHomeTab(
                        projects = projects,
                        busy = busy,
                        onStartNewVideoProject = onStartNewVideoProject,
                        onStartNewPhotoProject = onStartNewPhotoProject,
                        onCreateEmptyProject = onCreateEmptyProject,
                        onOpenTemplates = { onSelectTab(MainTab.TEMPLATES) },
                        onOpenSettings = { onSelectTab(MainTab.ME) },
                        onUseTemplate = onUseTemplate,
                        onOpenProject = onOpenProject,
                        onRequestRename = { renameTarget = it; renameText = it.name },
                        onDuplicateProject = onDuplicateProject,
                        onRequestDelete = { deleteTarget = it }
                    )
                    MainTab.TEMPLATES -> TemplatesTab(
                        onUseTemplate = onUseTemplate
                    )
                    MainTab.PROJECTS -> ProjectsTab(
                        projects = projects,
                        onCreateEmptyProject = onCreateEmptyProject,
                        onOpenProject = onOpenProject,
                        onRequestRename = { renameTarget = it; renameText = it.name },
                        onDuplicateProject = onDuplicateProject,
                        onRequestDelete = { deleteTarget = it }
                    )
                    MainTab.ME -> StudioSettingsTab(
                        projectsCount = projects.size,
                        defaults = defaults,
                        onUpdateDefaults = onUpdateDefaults,
                        onClearCache = onClearCache
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Project name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameProject(target.id, renameText)
                        renameTarget = null
                    },
                    enabled = renameText.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete project?") },
            text = { Text("\"${target.name}\" and its timeline edits will be removed. Your original phone videos stay safe.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProject(target.id)
                    deleteTarget = null
                }) { Text("Delete", color = CutColors.Crimson) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EditHomeTab(
    projects: List<ProjectSummaryRow>,
    busy: Boolean,
    onStartNewVideoProject: () -> Unit,
    onStartNewPhotoProject: () -> Unit,
    onCreateEmptyProject: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenSettings: () -> Unit,
    onUseTemplate: (StudioTemplate) -> Unit,
    onOpenProject: (String) -> Unit,
    onRequestRename: (ProjectSummaryRow) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onRequestDelete: (ProjectSummaryRow) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CutColors.EditorBg,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.ContentCut,
                            contentDescription = "Magin Cut",
                            tint = CutColors.Cyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Magin Cut",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = CutColors.HomeInk
                    )
                    Text(
                        "Offline multi-track editor · 1080p MP4",
                        style = MaterialTheme.typography.labelSmall,
                        color = CutColors.HomeMuted
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Studio settings", tint = CutColors.HomeInk)
                }
            }
        }

        // Hero Dual Launch Cards (matches CapCut Home rhythm: "New project" + "Edit photo")
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1.35f)
                        .height(132.dp)
                        .testTag("new_project_card")
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !busy, onClick = onStartNewVideoProject),
                    color = CutColors.HomeCard,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, CutColors.HomeCardBorder)
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CutColors.HomeInk),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "New project", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("New project", fontWeight = FontWeight.Bold, color = CutColors.HomeInk)
                        Text("Videos & photos", style = MaterialTheme.typography.labelSmall, color = CutColors.HomeMuted)
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(132.dp)
                        .testTag("new_photo_card")
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !busy, onClick = onStartNewPhotoProject),
                    color = CutColors.HomeCard,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, CutColors.HomeCardBorder)
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CutColors.CyanSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Photo reel", tint = CutColors.CyanDark, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Photo reel", fontWeight = FontWeight.Bold, color = CutColors.HomeInk)
                        Text("Slideshow MP4", style = MaterialTheme.typography.labelSmall, color = CutColors.HomeMuted)
                    }
                }
            }
        }

        // Studio Quick Tools Grid (pure editing tools, zero AI)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Studio toolkit",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = CutColors.HomeInk
                )
                Surface(
                    color = CutColors.HomeCard,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, CutColors.HomeCardBorder)
                ) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            QuickToolCell(Icons.Outlined.ContentCut, "Split & Trim", Modifier.weight(1f), onStartNewVideoProject)
                            QuickToolCell(Icons.Outlined.Speed, "Speed 0.25–4x", Modifier.weight(1f), onStartNewVideoProject)
                            QuickToolCell(Icons.Outlined.Filter, "Color Filters", Modifier.weight(1f), onStartNewVideoProject)
                        }
                        Row(Modifier.fillMaxWidth()) {
                            QuickToolCell(Icons.Outlined.GraphicEq, "Audio Mix", Modifier.weight(1f), onStartNewVideoProject)
                            QuickToolCell(Icons.Outlined.Style, "Text & Stickers", Modifier.weight(1f), onStartNewVideoProject)
                            QuickToolCell(Icons.Outlined.AspectRatio, "9:16 · 16:9", Modifier.weight(1f), onCreateEmptyProject)
                        }
                    }
                }
            }
        }

        // Non-AI Preset Templates Strip
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Ready templates",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = CutColors.HomeInk,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenTemplates) {
                    Text("See all", color = CutColors.CyanDark, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(StudioTemplates.all, key = { it.id }) { tpl ->
                    TemplatePreviewCard(
                        template = tpl,
                        modifier = Modifier.width(210.dp),
                        onUse = { onUseTemplate(tpl) }
                    )
                }
            }
        }

        // Projects Section
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Your projects",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = CutColors.HomeInk,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCreateEmptyProject) {
                    Text("+ Blank canvas", color = CutColors.HomeInk)
                }
            }
        }

        if (projects.isEmpty()) {
            item {
                Surface(
                    color = CutColors.HomeCard,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, CutColors.HomeCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Outlined.MovieCreation,
                            contentDescription = null,
                            tint = CutColors.HomeMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("No projects yet", fontWeight = FontWeight.Bold, color = CutColors.HomeInk)
                        Text(
                            "Tap New project to import clips or photos and start cutting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CutColors.HomeMuted
                        )
                    }
                }
            }
        } else {
            items(projects, key = { it.id }) { project ->
                ProjectSummaryCard(
                    project = project,
                    onClick = { onOpenProject(project.id) },
                    onRename = { onRequestRename(project) },
                    onDuplicate = { onDuplicateProject(project.id) },
                    onDelete = { onRequestDelete(project) }
                )
            }
        }
    }
}

@Composable
private fun QuickToolCell(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = CutColors.HomeInk, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(5.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = CutColors.HomeInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TemplatesTab(onUseTemplate: (StudioTemplate) -> Unit) {
    val categories = remember { listOf("All") + StudioTemplates.all.map { it.category }.distinct() }
    var selectedCat by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }

    val filtered = remember(selectedCat, query) {
        StudioTemplates.all.filter { t ->
            (selectedCat == "All" || t.category == selectedCat) &&
                (query.isBlank() || t.title.contains(query, ignoreCase = true) || t.subtitle.contains(query, ignoreCase = true))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                "Preset Templates",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = CutColors.HomeInk
            )
            Text(
                "Pre-configured aspect ratios, color grades, transitions & title cards — pick your clips and export.",
                style = MaterialTheme.typography.bodySmall,
                color = CutColors.HomeMuted
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search templates") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCat == cat,
                        onClick = { selectedCat = cat },
                        label = { Text(cat) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CutColors.HomeInk,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        items(filtered, key = { it.id }) { tpl ->
            TemplatePreviewCard(
                template = tpl,
                modifier = Modifier.fillMaxWidth(),
                onUse = { onUseTemplate(tpl) }
            )
        }
    }
}

@Composable
private fun TemplatePreviewCard(
    template: StudioTemplate,
    modifier: Modifier = Modifier,
    onUse: () -> Unit
) {
    Surface(
        modifier = modifier,
        color = CutColors.HomeCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, CutColors.HomeCardBorder)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(template.accentHex))
                )
                Text(
                    template.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = CutColors.HomeMuted,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = CutColors.HomeBg
                ) {
                    Text(
                        template.aspectRatio.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CutColors.HomeInk,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            Text(template.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = CutColors.HomeInk)
            Text(template.subtitle, style = MaterialTheme.typography.bodySmall, color = CutColors.HomeMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${template.filter.label} · ${template.transition.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CutColors.CyanDark,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onUse,
                    colors = ButtonDefaults.buttonColors(containerColor = CutColors.HomeInk, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Use template", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ProjectsTab(
    projects: List<ProjectSummaryRow>,
    onCreateEmptyProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    onRequestRename: (ProjectSummaryRow) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onRequestDelete: (ProjectSummaryRow) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var sortByDuration by remember { mutableStateOf(false) }

    val list = remember(projects, query, sortByDuration) {
        val base = projects.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
        if (sortByDuration) base.sortedByDescending { it.totalDurationUs } else base
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Projects (${projects.size})",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = CutColors.HomeInk,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onCreateEmptyProject) {
                    Text("+ New")
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter local projects") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !sortByDuration,
                    onClick = { sortByDuration = false },
                    label = { Text("Recent") }
                )
                FilterChip(
                    selected = sortByDuration,
                    onClick = { sortByDuration = true },
                    label = { Text("Longest") }
                )
            }
        }

        items(list, key = { it.id }) { p ->
            ProjectSummaryCard(
                project = p,
                onClick = { onOpenProject(p.id) },
                onRename = { onRequestRename(p) },
                onDuplicate = { onDuplicateProject(p.id) },
                onDelete = { onRequestDelete(p) }
            )
        }
    }
}

@Composable
private fun ProjectSummaryCard(
    project: ProjectSummaryRow,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = CutColors.HomeCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CutColors.HomeCardBorder)
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProjectThumbnail(
                uriString = project.firstClipUri,
                mediaType = project.firstClipMediaType,
                inUs = project.firstClipInUs ?: 0L,
                modifier = Modifier.size(width = 96.dp, height = 64.dp).clip(RoundedCornerShape(10.dp))
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CutColors.HomeInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val durLabel = formatTimeShort(project.totalDurationUs / 1000L)
                val ratio = AspectRatioPreset.fromId(project.aspectRatio).label
                Text(
                    "$durLabel · ${project.clipCount} clip${if (project.clipCount == 1) "" else "s"} · $ratio",
                    style = MaterialTheme.typography.labelSmall,
                    color = CutColors.HomeMuted
                )
                Text(
                    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(project.updatedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = CutColors.HomeMuted
                )
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Project actions", tint = CutColors.HomeInk)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        leadingIcon = { Icon(Icons.Outlined.FolderCopy, contentDescription = null) },
                        onClick = { menuOpen = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = CutColors.Crimson) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = CutColors.Crimson) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioSettingsTab(
    projectsCount: Int,
    defaults: StudioDefaults,
    onUpdateDefaults: (Int, Int, AspectRatioPreset) -> Unit,
    onClearCache: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                color = CutColors.HomeCard,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, CutColors.HomeCardBorder)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        Modifier.size(54.dp).clip(CircleShape).background(CutColors.EditorBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Person, contentDescription = null, tint = CutColors.Cyan, modifier = Modifier.size(28.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Magin Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = CutColors.HomeInk)
                        Text(
                            "$projectsCount local project${if (projectsCount == 1) "" else "s"} · Offline H.264 / AAC engine",
                            style = MaterialTheme.typography.bodySmall,
                            color = CutColors.HomeMuted
                        )
                    }
                }
            }
        }

        item {
            Surface(
                color = CutColors.HomeCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CutColors.HomeCardBorder)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.HighQuality, contentDescription = null, tint = CutColors.CyanDark)
                        Text("Default export settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Text("Resolution", style = MaterialTheme.typography.labelMedium, color = CutColors.HomeMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(720, 1080).forEach { h ->
                            FilterChip(
                                selected = defaults.exportHeight == h,
                                onClick = { onUpdateDefaults(h, defaults.exportFps, defaults.aspectRatio) },
                                label = { Text("${h}p") }
                            )
                        }
                    }
                    Text("Frame rate", style = MaterialTheme.typography.labelMedium, color = CutColors.HomeMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(24, 30, 60).forEach { fps ->
                            FilterChip(
                                selected = defaults.exportFps == fps,
                                onClick = { onUpdateDefaults(defaults.exportHeight, fps, defaults.aspectRatio) },
                                label = { Text("${fps} fps") }
                            )
                        }
                    }
                    Text("Default aspect ratio", style = MaterialTheme.typography.labelMedium, color = CutColors.HomeMuted)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AspectRatioPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = defaults.aspectRatio == preset,
                                onClick = { onUpdateDefaults(defaults.exportHeight, defaults.exportFps, preset) },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = CutColors.HomeCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CutColors.HomeCardBorder)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Storage & features", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "• Multi-clip & photo timelines with Playhead Split, Trim & Freeze Frame\n" +
                            "• Real-time CompositionPlayer preview & Media3 Transformer MP4 export\n" +
                            "• 9 Color Filters, Brightness/Contrast/Saturation/Warmth grading\n" +
                            "• 0.25x–4.0x Speed, Rotate/Flip/Zoom, 5 Transition styles, Music Mix\n" +
                            "• Animated Text Titles & Vector Stickers burned directly into MP4 exports",
                        style = MaterialTheme.typography.bodySmall,
                        color = CutColors.HomeMuted
                    )
                    HorizontalDivider()
                    OutlinedButton(onClick = onClearCache, modifier = Modifier.fillMaxWidth()) {
                        Text("Clear temporary export cache")
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectThumbnail(
    uriString: String?,
    mediaType: String?,
    inUs: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uriString, mediaType, inUs) {
        if (uriString.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                if (mediaType == "IMAGE") {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        BitmapFactory.decodeStream(inp, null, opts)?.asImageBitmap()
                    }
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        val frame = if (Build.VERSION.SDK_INT >= 27) {
                            retriever.getScaledFrameAtTime(inUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 224, 126)
                        } else {
                            retriever.getFrameAtTime(inUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        }
                        frame?.let {
                            val scaled = if (it.width > 384 || it.height > 216) Bitmap.createScaledBitmap(it, 224, 126, true) else it
                            if (scaled !== it) it.recycle()
                            scaled.asImageBitmap()
                        }
                    } finally {
                        retriever.release()
                    }
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier.background(CutColors.EditorPanelElevated),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                if (mediaType == "IMAGE") Icons.Outlined.Collections else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = CutColors.EditorMuted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

fun formatTimeShort(ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.ROOT, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

fun formatTimePrecise(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val totalSec = safeMs / 1000L
    val tenths = (safeMs % 1000L) / 100L
    return String.format(Locale.ROOT, "%02d:%02d.%d", totalSec / 60L, totalSec % 60L, tenths)
}
