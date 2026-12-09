package com.telefiles.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telefiles.app.data.BreadcrumbItem
import com.telefiles.app.data.FileCategoryFilter
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.data.formatDateTimeShort
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.telefilesTextFieldColors
import java.io.File

private data class DriveFolderSnapshot(
    val folderId: String?,
    val depth: Int,
    val folderName: String,
    val folders: List<FolderItem>,
    val files: List<FileItem>,
    val syncing: Boolean,
    val searchQuery: String,
    val category: FileCategoryFilter,
)

@Composable
fun DriveScreen(
    state: TelefilesUiState,
    tdlib: TdLibManager,
    onNavigateFolder: (String?) -> Unit,
    onOpenFolderGallery: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (FileCategoryFilter) -> Unit,
    onToggleSelectFolder: (String) -> Unit,
    onToggleSelectFile: (String) -> Unit,
    onPreviewFile: (FileItem, List<FileItem>) -> Unit,
    onDownloadFile: (FileItem) -> Unit,
    onShareFile: (FileItem) -> Unit,
    onRenameFolder: (FolderItem) -> Unit,
    onMoveFolder: (FolderItem) -> Unit,
    onToggleHideFolder: (FolderItem, Boolean) -> Unit,
    onDeleteFolder: (FolderItem) -> Unit,
    onRenameFile: (FileItem) -> Unit,
    onMoveFile: (FileItem) -> Unit,
    onDeleteFile: (FileItem) -> Unit,
    onUploadClick: () -> Unit,
    onUploadFolderClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val haptic = LocalHapticFeedback.current
    val user = state.user
    val maxLimitLabel = TelegramLimits.formatLimitLabel(user?.maxFileSizeBytes ?: TelegramLimits.STANDARD_MAX_BYTES)
    val snapshot = DriveFolderSnapshot(
        folderId = state.currentFolderId,
        depth = state.breadcrumbs.size,
        folderName = state.breadcrumbs.lastOrNull()?.name ?: "My Drive",
        folders = state.folders,
        files = state.files,
        syncing = state.syncing,
        searchQuery = state.searchQuery,
        category = state.fileCategoryFilter,
    )

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        if (state.breadcrumbs.size > 1) {
            BreadcrumbRow(breadcrumbs = state.breadcrumbs, onNavigate = onNavigateFolder)
        }

        // Borderless floating pill search bar
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = c.surface,
                shadowElevation = if (c.isDark) 0.dp else 2.dp,
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search", fontSize = 15.sp, color = c.placeholder) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary),
                    colors = telefilesTextFieldColors(containerColor = c.surface),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Horizontal scrollable File Category Filter Pills
        CategoryFilterRow(
            selected = state.fileCategoryFilter,
            counts = state.categoryCounts,
            onSelect = onSelectCategory,
        )

        AnimatedContent(
            targetState = snapshot,
            contentKey = { it.folderId },
            transitionSpec = {
                folderTransitionSpec(forward = targetState.depth >= initialState.depth)
            },
            label = "drive_folder_nav",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            if (page.syncing && page.folders.isEmpty() && page.files.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.textPrimary, strokeWidth = 2.dp)
                }
            } else if (page.folders.isEmpty() && page.files.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(start = 32.dp, end = 32.dp, bottom = 120.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = c.surface,
                        shadowElevation = if (c.isDark) 0.dp else 2.dp,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(28.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = when {
                            page.searchQuery.isNotBlank() -> "No matching results"
                            page.category != FileCategoryFilter.ALL -> "No ${page.category.label.lowercase()} here"
                            else -> "${page.folderName} is empty"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (page.category != FileCategoryFilter.ALL) {
                            "Try another category or upload ${page.category.label.lowercase()} into this folder"
                        } else {
                            "Upload files or an entire folder up to $maxLimitLabel per file"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textMuted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    if (page.category != FileCategoryFilter.ALL) {
                        Button(
                            onClick = { onSelectCategory(FileCategoryFilter.ALL) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.primaryButtonBg,
                                contentColor = c.primaryButtonText,
                            ),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Text("Show all files", color = c.primaryButtonText, fontWeight = FontWeight.Medium)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = onUploadFolderClick,
                                border = BorderStroke(1.dp, c.borderStrong),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.height(44.dp),
                            ) {
                                Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Folder", color = c.textPrimary, fontWeight = FontWeight.Medium)
                            }
                            Button(
                                onClick = onUploadClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.primaryButtonBg,
                                    contentColor = c.primaryButtonText,
                                ),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.height(44.dp),
                            ) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, tint = c.primaryButtonText, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Upload files", color = c.primaryButtonText, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 156.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (page.folders.isNotEmpty()) {
                        item(key = "header_folders") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Folders",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.textPrimary,
                                )
                                Text(
                                    text = "${page.folders.size} · max $maxLimitLabel",
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        color = c.textMuted,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }

                        val folderRows = page.folders.chunked(2)
                        items(
                            count = folderRows.size,
                            key = { idx -> "folder_bento_${folderRows[idx].joinToString("_") { it.id }}" },
                        ) { rowIdx ->
                            val rowFolders = folderRows[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rowFolders.forEach { folder ->
                                    val isSelected = folder.id in state.selectedFolderIds
                                    FolderBentoCard(
                                        folder = folder,
                                        selectionMode = state.isSelectionMode,
                                        selected = isSelected,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (state.isSelectionMode) {
                                                onToggleSelectFolder(folder.id)
                                            } else {
                                                onNavigateFolder(folder.id)
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onToggleSelectFolder(folder.id)
                                        },
                                        onOpenGallery = { onOpenFolderGallery(folder.id) },
                                        onRename = { onRenameFolder(folder) },
                                        onMove = { onMoveFolder(folder) },
                                        onToggleHide = { onToggleHideFolder(folder, !folder.isHidden) },
                                        onDelete = { onDeleteFolder(folder) },
                                    )
                                }
                                if (rowFolders.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (page.files.isNotEmpty()) {
                        item(key = "header_files") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .padding(top = if (page.folders.isNotEmpty()) 8.dp else 0.dp, start = 4.dp, end = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (page.category == FileCategoryFilter.ALL) "Files" else page.category.label,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.textPrimary,
                                )
                                Text(
                                    text = formatCount(page.files.size, "item"),
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        color = c.textMuted,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }
                        items(page.files, key = { "file_${it.id}" }) { file ->
                            val isSelected = file.id in state.selectedFileIds
                            FileRowCard(
                                file = file,
                                tdlib = tdlib,
                                selectionMode = state.isSelectionMode,
                                selected = isSelected,
                                modifier = Modifier.animateItem(),
                                onClick = {
                                    if (state.isSelectionMode) {
                                        onToggleSelectFile(file.id)
                                    } else {
                                        onPreviewFile(file, page.files)
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleSelectFile(file.id)
                                },
                                onDownload = { onDownloadFile(file) },
                                onShare = { onShareFile(file) },
                                onRename = { onRenameFile(file) },
                                onMove = { onMoveFile(file) },
                                onDelete = { onDeleteFile(file) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryFilterRow(
    selected: FileCategoryFilter,
    counts: Map<FileCategoryFilter, Int>,
    onSelect: (FileCategoryFilter) -> Unit,
) {
    val c = LocalTelefilesColors.current
    val visibleCategories = remember(counts) {
        FileCategoryFilter.entries.filter { cat ->
            cat == FileCategoryFilter.ALL ||
                cat == FileCategoryFilter.IMAGE ||
                cat == FileCategoryFilter.VIDEO ||
                cat == FileCategoryFilter.DOCUMENT ||
                cat == FileCategoryFilter.AUDIO ||
                cat == FileCategoryFilter.ARCHIVE ||
                (counts[cat] ?: 0) > 0
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visibleCategories.forEach { cat ->
            val isSelected = selected == cat
            val count = counts[cat] ?: 0
            val bg by animateColorAsState(
                targetValue = if (isSelected) c.primaryButtonBg else c.surface,
                animationSpec = tween(200, easing = TelefilesMotion.SmoothOut),
                label = "cat_bg_${cat.key}",
            )
            val fg by animateColorAsState(
                targetValue = if (isSelected) c.primaryButtonText else c.textSecondary,
                animationSpec = tween(200, easing = TelefilesMotion.SmoothOut),
                label = "cat_fg_${cat.key}",
            )
            val labelText = if (cat == FileCategoryFilter.ALL || count == 0) cat.label else "${cat.label} · $count"

            Surface(
                onClick = { onSelect(cat) },
                shape = RoundedCornerShape(999.dp),
                color = bg,
                shadowElevation = if (!isSelected && !c.isDark) 1.dp else 0.dp,
                border = if (isSelected) null else BorderStroke(1.dp, c.border),
            ) {
                Text(
                    text = labelText,
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = fg,
                        fontFeatureSettings = "tnum",
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
fun SelectionCheckBadge(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    Surface(
        shape = CircleShape,
        color = if (selected) c.accent else c.surface.copy(alpha = 0.88f),
        border = if (selected) null else BorderStroke(1.5.dp, c.borderStrong),
        modifier = modifier.size(24.dp),
    ) {
        if (selected) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
fun TelegramThumbImage(
    file: FileItem,
    tdlib: TdLibManager,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    val context = LocalContext.current
    var localPath by remember(file.telegramMessageId) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.telegramMessageId) {
        if (file.mediaKind == "image" || file.mediaKind == "video") {
            localPath = tdlib.getThumbnailPath(file)
        }
    }

    AnimatedContent(
        targetState = localPath,
        transitionSpec = {
            fadeIn(tween(TelefilesMotion.FADE_DURATION_MS, easing = TelefilesMotion.SmoothOut)) togetherWith
                fadeOut(tween(160))
        },
        label = "thumb_fade",
        modifier = modifier,
    ) { path ->
        if (path != null) {
            AsyncImage(
                model = remember(path) {
                    ImageRequest.Builder(context)
                        .data(File(path))
                        .crossfade(TelefilesMotion.IMAGE_CROSSFADE_MS)
                        .build()
                },
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(c.surfacePill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = fileKindIcon(file.mediaKind),
                    contentDescription = null,
                    tint = c.textMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun BreadcrumbRow(
    breadcrumbs: List<BreadcrumbItem>,
    onNavigate: (String?) -> Unit,
) {
    val c = LocalTelefilesColors.current
    val scrollState = rememberScrollState()

    LaunchedEffect(breadcrumbs.size) {
        scrollState.animateScrollTo(
            value = scrollState.maxValue,
            animationSpec = tween(280, easing = TelefilesMotion.SmoothOut),
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .animateContentSize(animationSpec = tween(240, easing = TelefilesMotion.SmoothOut))
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        breadcrumbs.forEachIndexed { idx, crumb ->
            val isLast = idx == breadcrumbs.lastIndex
            if (idx > 0) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(16.dp))
            }
            Surface(
                onClick = { onNavigate(crumb.id) },
                shape = RoundedCornerShape(999.dp),
                color = if (isLast) c.surfacePill else Color.Transparent,
            ) {
                Text(
                    text = crumb.name,
                    fontSize = 12.sp,
                    fontWeight = if (isLast) FontWeight.Medium else FontWeight.Normal,
                    color = if (isLast) c.textPrimary else c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderBentoCard(
    folder: FolderItem,
    selectionMode: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenGallery: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onToggleHide: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    var menuOpen by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.98f)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) c.accentSoft else c.surface,
        shadowElevation = if (c.isDark) 0.dp else 2.dp,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) c.accent else c.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) c.surface else c.surfacePill,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = c.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (selectionMode) {
                    SelectionCheckBadge(selected = selected)
                } else {
                    Box {
                        Surface(
                            onClick = { menuOpen = true },
                            shape = CircleShape,
                            color = Color.Transparent,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MoreHoriz, contentDescription = "Folder actions", tint = c.textMuted, modifier = Modifier.size(20.dp))
                            }
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = c.surface,
                        ) {
                            DropdownMenuItem(text = { Text("Open in Gallery", color = c.textPrimary) }, onClick = { menuOpen = false; onOpenGallery() })
                            DropdownMenuItem(text = { Text("Select", color = c.textPrimary) }, onClick = { menuOpen = false; onLongClick() })
                            DropdownMenuItem(text = { Text("Rename", color = c.textPrimary) }, onClick = { menuOpen = false; onRename() })
                            DropdownMenuItem(text = { Text("Move to folder", color = c.textPrimary) }, onClick = { menuOpen = false; onMove() })
                            DropdownMenuItem(
                                text = { Text(if (folder.isHidden) "Unhide folder" else "Hide folder", color = c.accent) },
                                onClick = { menuOpen = false; onToggleHide() },
                            )
                            DropdownMenuItem(text = { Text("Delete", color = c.danger) }, onClick = { menuOpen = false; onDelete() })
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = folder.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(formatCount(folder.fileCount, "file"))
                    if (folder.totalBytes > 0) append(" · ${formatBytes(folder.totalBytes)}")
                },
                style = TextStyle(
                    fontSize = 12.sp,
                    color = c.textMuted,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(14.dp))
            Surface(
                onClick = {
                    if (selectionMode) onClick()
                    else if (folder.mediaCount > 0) onOpenGallery()
                    else onClick()
                },
                shape = RoundedCornerShape(999.dp),
                color = if (selected) c.surface else c.surfacePill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (folder.mediaCount > 0) "Gallery · ${folder.mediaCount}" else "Open folder",
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRowCard(
    file: FileItem,
    tdlib: TdLibManager,
    selectionMode: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    var menuOpen by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource, pressedScale = 0.985f)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) c.accentSoft else c.surface,
        shadowElevation = if (c.isDark) 0.dp else 1.dp,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) c.accent else c.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                SelectionCheckBadge(selected = selected)
                Spacer(Modifier.width(10.dp))
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                TelegramThumbImage(
                    file = file,
                    tdlib = tdlib,
                    modifier = Modifier.fillMaxSize(),
                )
                if (file.mediaKind == "video") {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xB3111114),
                        modifier = Modifier.size(22.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Video",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val dateLabel = formatDateTimeShort(file.effectiveTimestampMs)
                Text(
                    text = buildString {
                        if (!file.folderNameHint.isNullOrBlank()) append("${file.folderNameHint} · ")
                        append(formatBytes(file.size))
                        if (dateLabel.isNotBlank()) append(" · $dateLabel")
                    },
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = c.textMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!selectionMode) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = onDownload,
                    shape = CircleShape,
                    color = c.surfacePill,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Download, contentDescription = "Download ${file.name}", tint = c.textPrimary, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(Modifier.width(6.dp))
                Box {
                    Surface(
                        onClick = { menuOpen = true },
                        shape = CircleShape,
                        color = c.surfacePill,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MoreHoriz, contentDescription = "File actions", tint = c.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = c.surface,
                    ) {
                        DropdownMenuItem(text = { Text("Select", color = c.textPrimary) }, onClick = { menuOpen = false; onLongClick() })
                        DropdownMenuItem(text = { Text("Share", color = c.textPrimary) }, onClick = { menuOpen = false; onShare() })
                        DropdownMenuItem(text = { Text("Download", color = c.textPrimary) }, onClick = { menuOpen = false; onDownload() })
                        DropdownMenuItem(text = { Text("Rename", color = c.textPrimary) }, onClick = { menuOpen = false; onRename() })
                        DropdownMenuItem(text = { Text("Move to folder", color = c.textPrimary) }, onClick = { menuOpen = false; onMove() })
                        DropdownMenuItem(text = { Text("Delete", color = c.danger) }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
        }
    }
}

fun fileKindIcon(kind: String): ImageVector = when (kind) {
    "image" -> Icons.Rounded.Image
    "video" -> Icons.Rounded.VideoFile
    "audio" -> Icons.Rounded.AudioFile
    "document" -> Icons.Rounded.Description
    "archive" -> Icons.Rounded.FolderZip
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}
