package com.telefiles.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.GalleryFolderSummary
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.data.formatDateHeader
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.Slate900

private data class GalleryFolderSnapshot(
    val folderId: String?,
    val depth: Int,
    val folderName: String,
    val subfolders: List<GalleryFolderSummary>,
    val media: List<FileItem>,
    val syncing: Boolean,
)

@Composable
fun GalleryScreen(
    state: TelefilesUiState,
    tdlib: TdLibManager,
    onNavigateFolder: (String?) -> Unit,
    onToggleSelectFolder: (String) -> Unit,
    onToggleSelectFile: (String) -> Unit,
    onOpenLightbox: (FileItem, List<FileItem>) -> Unit,
    onDownloadFile: (FileItem) -> Unit,
    onShareFile: (FileItem) -> Unit,
    onNewFolder: () -> Unit,
    onUploadClick: () -> Unit,
    onReviewBackupFolders: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val haptic = LocalHapticFeedback.current
    val snapshot = GalleryFolderSnapshot(
        folderId = state.currentFolderId,
        depth = state.breadcrumbs.size,
        folderName = state.breadcrumbs.lastOrNull()?.name ?: "My Drive",
        subfolders = state.gallerySubfolders,
        media = state.galleryMedia,
        syncing = state.syncing,
    )

    val unbackedUpTotal = remember(state.deviceFolders) {
        state.deviceFolders.sumOf { it.unbackedUpPhotos }
    }
    val unbackedUpFolderCount = remember(state.deviceFolders) {
        state.deviceFolders.count { it.unbackedUpPhotos > 0 }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        if (state.breadcrumbs.size > 1) {
            BreadcrumbRow(breadcrumbs = state.breadcrumbs, onNavigate = onNavigateFolder)
        }

        AnimatedContent(
            targetState = snapshot,
            contentKey = { it.folderId },
            transitionSpec = {
                folderTransitionSpec(forward = targetState.depth >= initialState.depth)
            },
            label = "gallery_folder_nav",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            var filter by remember(page.folderId) { mutableStateOf("all") }
            val photoCount = page.media.count { it.mediaKind == "image" }
            val videoCount = page.media.count { it.mediaKind == "video" }
            val filteredMedia = remember(page.media, filter) {
                when (filter) {
                    "image" -> page.media.filter { it.mediaKind == "image" }
                    "video" -> page.media.filter { it.mediaKind == "video" }
                    else -> page.media
                }
            }
            val dateSections = remember(filteredMedia) {
                val grouped = LinkedHashMap<String, MutableList<FileItem>>()
                for (item in filteredMedia) {
                    val label = formatDateHeader(item.effectiveTimestampMs)
                    grouped.getOrPut(label) { mutableListOf() }.add(item)
                }
                grouped.entries.map { it.key to it.value.toList() }
            }

            if (page.syncing && page.subfolders.isEmpty() && page.media.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.textPrimary, strokeWidth = 2.dp)
                }
            } else if (page.subfolders.isEmpty() && page.media.isEmpty()) {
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
                            Icon(Icons.Rounded.Collections, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(28.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "No media in ${page.folderName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Create a folder album or upload photos and videos here",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textMuted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = onNewFolder,
                            border = BorderStroke(1.dp, c.borderStrong),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("New folder", color = c.textPrimary, fontWeight = FontWeight.Medium)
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
                            Text("Upload media", color = c.primaryButtonText, fontWeight = FontWeight.Medium)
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
                    if (page.folderId == null && unbackedUpTotal > 0 && !state.isSelectionMode) {
                        item(key = "unbacked_banner") {
                            Surface(
                                onClick = onReviewBackupFolders,
                                shape = RoundedCornerShape(22.dp),
                                color = c.surface,
                                shadowElevation = if (c.isDark) 0.dp else 2.dp,
                                border = BorderStroke(1.dp, c.border),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(c.accent),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${formatCount(unbackedUpTotal, "picture")} not backed up",
                                            style = TextStyle(
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.textPrimary,
                                                fontFeatureSettings = "tnum",
                                            ),
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${formatCount(unbackedUpFolderCount, "device folder")} ready to approve",
                                            style = TextStyle(
                                                fontSize = 12.sp,
                                                color = c.textMuted,
                                                fontFeatureSettings = "tnum",
                                            ),
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = c.surfacePill,
                                    ) {
                                        Text(
                                            text = "Review",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textPrimary,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (page.subfolders.isNotEmpty()) {
                        item(key = "albums_label") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Albums",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.textPrimary,
                                )
                                Text(
                                    text = if (state.isSelectionMode) "Tap to select" else "${formatCount(page.subfolders.size, "folder")} · Hold to select",
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        color = c.textMuted,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }
                        val albumRows = page.subfolders.chunked(2)
                        items(albumRows.size, key = { idx -> "album_row_${albumRows[idx].joinToString("_") { it.id }}" }) { rowIdx ->
                            val rowAlbums = albumRows[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rowAlbums.forEach { album ->
                                    val isSelected = album.id in state.selectedFolderIds
                                    FolderAlbumCard(
                                        album = album,
                                        tdlib = tdlib,
                                        selectionMode = state.isSelectionMode,
                                        selected = isSelected,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (state.isSelectionMode) {
                                                onToggleSelectFolder(album.id)
                                            } else {
                                                onNavigateFolder(album.id)
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onToggleSelectFolder(album.id)
                                        },
                                    )
                                }
                                if (rowAlbums.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (page.media.isNotEmpty()) {
                        item(key = "filter_chips") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (page.subfolders.isNotEmpty()) 4.dp else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PillFilterButton(
                                    label = "All · ${page.media.size}",
                                    selected = filter == "all",
                                    onClick = { filter = "all" },
                                )
                                PillFilterButton(
                                    label = "Photos · $photoCount",
                                    selected = filter == "image",
                                    onClick = { filter = "image" },
                                )
                                PillFilterButton(
                                    label = "Videos · $videoCount",
                                    selected = filter == "video",
                                    onClick = { filter = "video" },
                                )
                            }
                        }

                        for ((dateLabel, sectionItems) in dateSections) {
                            item(key = "date_${filter}_$dateLabel") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                        .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = dateLabel,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary,
                                    )
                                    Text(
                                        text = formatCount(sectionItems.size, "item"),
                                        style = TextStyle(
                                            fontSize = 12.sp,
                                            color = c.textMuted,
                                            fontFeatureSettings = "tnum",
                                        ),
                                    )
                                }
                            }

                            val sectionRows = sectionItems.chunked(3)
                            items(
                                count = sectionRows.size,
                                key = { rowIdx -> "media_${filter}_${dateLabel}_${sectionRows[rowIdx].joinToString("_") { it.id }}" },
                            ) { rowIdx ->
                                val rowItems = sectionRows[rowIdx]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowItems.forEach { media ->
                                        val isSelected = media.id in state.selectedFileIds
                                        MediaTile(
                                            file = media,
                                            tdlib = tdlib,
                                            selectionMode = state.isSelectionMode,
                                            selected = isSelected,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                if (state.isSelectionMode) {
                                                    onToggleSelectFile(media.id)
                                                } else {
                                                    onOpenLightbox(media, filteredMedia)
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onToggleSelectFile(media.id)
                                            },
                                            onDownload = { onDownloadFile(media) },
                                            onShare = { onShareFile(media) },
                                        )
                                    }
                                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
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
private fun PillFilterButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) c.primaryButtonBg else c.surface,
        animationSpec = tween(200, easing = TelefilesMotion.SmoothOut),
        label = "chip_bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) c.primaryButtonText else c.textSecondary,
        animationSpec = tween(200, easing = TelefilesMotion.SmoothOut),
        label = "chip_fg",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        shadowElevation = if (!selected && !c.isDark) 1.dp else 0.dp,
        border = if (selected) null else BorderStroke(1.dp, c.border),
    ) {
        Text(
            text = label,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderAlbumCard(
    album: GalleryFolderSummary,
    tdlib: TdLibManager,
    selectionMode: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val covers = album.previewFiles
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
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.32f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.surfacePill),
            ) {
                when (covers.size) {
                    0 -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(30.dp))
                    }
                    1 -> CoverSlot(covers[0], tdlib, Modifier.fillMaxSize())
                    2 -> Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        CoverSlot(covers[0], tdlib, Modifier.weight(1f).fillMaxHeight())
                        CoverSlot(covers[1], tdlib, Modifier.weight(1f).fillMaxHeight())
                    }
                    3 -> Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        CoverSlot(covers[0], tdlib, Modifier.weight(1f).fillMaxHeight())
                        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            CoverSlot(covers[1], tdlib, Modifier.weight(1f).fillMaxWidth())
                            CoverSlot(covers[2], tdlib, Modifier.weight(1f).fillMaxWidth())
                        }
                    }
                    else -> Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            CoverSlot(covers[0], tdlib, Modifier.weight(1f).fillMaxHeight())
                            CoverSlot(covers[1], tdlib, Modifier.weight(1f).fillMaxHeight())
                        }
                        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            CoverSlot(covers[2], tdlib, Modifier.weight(1f).fillMaxHeight())
                            CoverSlot(covers[3], tdlib, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }

                if (selectionMode) {
                    SelectionCheckBadge(
                        selected = selected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    )
                } else if (album.isHidden) {
                    Surface(
                        shape = CircleShape,
                        color = Slate900.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Hidden album", tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Slate900.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "${album.mediaCount}",
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            fontFeatureSettings = "tnum",
                        ),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                Text(
                    text = album.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        if (album.isHidden) append("Hidden · ")
                        append(formatBytes(album.totalBytes))
                    },
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = c.textMuted,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
    }
}

@Composable
private fun CoverSlot(file: FileItem, tdlib: TdLibManager, modifier: Modifier) {
    if (file.mediaKind == "image") {
        TelegramThumbImage(file = file, tdlib = tdlib, modifier = modifier)
    } else {
        Box(modifier = modifier.background(Slate900), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaTile(
    file: FileItem,
    tdlib: TdLibManager,
    selectionMode: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .pressScale(interactionSource, pressedScale = 0.96f)
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (selected) Modifier.border(2.5.dp, c.accent, RoundedCornerShape(14.dp))
                else Modifier,
            )
            .background(c.surfacePill)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        if (file.mediaKind == "image") {
            TelegramThumbImage(file = file, tdlib = tdlib, modifier = Modifier.fillMaxSize())
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Slate900),
                contentAlignment = Alignment.Center,
            ) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.22f), modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                    }
                }
            }
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(c.accent.copy(alpha = 0.18f)),
            )
        }

        if (selectionMode) {
            SelectionCheckBadge(
                selected = selected,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    onClick = onShare,
                    shape = CircleShape,
                    color = Slate900.copy(alpha = 0.68f),
                    modifier = Modifier.size(26.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share ${file.name}", tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
                Surface(
                    onClick = onDownload,
                    shape = CircleShape,
                    color = Slate900.copy(alpha = 0.68f),
                    modifier = Modifier.size(26.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Download, contentDescription = "Download ${file.name}", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}
