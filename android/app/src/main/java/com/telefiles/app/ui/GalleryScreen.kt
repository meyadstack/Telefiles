package com.telefiles.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
    onOpenLightbox: (FileItem, List<FileItem>) -> Unit,
    onDownloadFile: (FileItem) -> Unit,
    onShareFile: (FileItem) -> Unit,
    onNewFolder: () -> Unit,
    onUploadClick: () -> Unit,
    onReviewBackupFolders: () -> Unit,
) {
    val c = LocalTelefilesColors.current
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
        BreadcrumbRow(breadcrumbs = state.breadcrumbs, onNavigate = onNavigateFolder)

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
            // Group chronologically sorted media by Date header ("Today", "Yesterday", "Mar 22, 2026", ...)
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
                    CircularProgressIndicator(color = c.accent)
                }
            } else if (page.subfolders.isEmpty() && page.media.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.size(72.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Collections, contentDescription = null, tint = c.accent, modifier = Modifier.size(34.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "No photos or videos in ${page.folderName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Create folders for albums or upload photos & videos here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textMuted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onNewFolder,
                            border = BorderStroke(1.dp, c.borderStrong),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Folder", color = c.textPrimary)
                        }
                        Button(
                            onClick = onUploadClick,
                            colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload Media")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Unbacked-up device pictures prompt card at Gallery root
                    if (page.folderId == null && unbackedUpTotal > 0) {
                        item(key = "unbacked_banner") {
                            Card(
                                onClick = onReviewBackupFolders,
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = c.surface),
                                border = BorderStroke(1.dp, c.accent.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(11.dp),
                                        color = c.accentSoft,
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${formatCount(unbackedUpTotal, "picture")} not backed up",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.textPrimary,
                                        )
                                        Text(
                                            text = "Across ${formatCount(unbackedUpFolderCount, "device folder")} · Tap to approve",
                                            fontSize = 11.sp,
                                            color = c.textMuted,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(9.dp),
                                        color = c.accentSoft,
                                    ) {
                                        Text(
                                            text = "Review",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.accent,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "gallery_header") {
                        Column {
                            Text("${page.folderName} Gallery", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${formatCount(page.subfolders.size, "folder album")} · ${formatCount(page.media.size, "media item")} · Sorted by date",
                                fontSize = 12.sp,
                                color = c.textMuted,
                            )
                        }
                    }

                    if (page.subfolders.isNotEmpty()) {
                        item(key = "albums_label") {
                            Text(
                                text = "Folder Albums (${page.subfolders.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textMuted,
                            )
                        }
                        val albumRows = page.subfolders.chunked(2)
                        items(albumRows.size, key = { idx -> "album_row_${albumRows[idx].joinToString("_") { it.id }}" }) { rowIdx ->
                            val rowAlbums = albumRows[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowAlbums.forEach { album ->
                                    FolderAlbumCard(
                                        album = album,
                                        tdlib = tdlib,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onNavigateFolder(album.id) },
                                    )
                                }
                                if (rowAlbums.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (page.media.isNotEmpty()) {
                        item(key = "filter_chips") {
                            val chipColors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.chipSelectedBg,
                                selectedLabelColor = c.chipSelectedText,
                                containerColor = c.surface,
                                labelColor = c.textSecondary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = filter == "all",
                                    onClick = { filter = "all" },
                                    label = { Text("All (${page.media.size})", fontSize = 12.sp) },
                                    colors = chipColors,
                                )
                                FilterChip(
                                    selected = filter == "image",
                                    onClick = { filter = "image" },
                                    label = { Text("Photos ($photoCount)", fontSize = 12.sp) },
                                    colors = chipColors,
                                )
                                FilterChip(
                                    selected = filter == "video",
                                    onClick = { filter = "video" },
                                    label = { Text("Videos ($videoCount)", fontSize = 12.sp) },
                                    colors = chipColors,
                                )
                            }
                        }

                        // Chronological date sections ("Today", "Yesterday", "Mar 22, 2026", ...)
                        for ((dateLabel, sectionItems) in dateSections) {
                            item(key = "date_${filter}_$dateLabel") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = dateLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary,
                                    )
                                    Text(
                                        text = formatCount(sectionItems.size, "item"),
                                        fontSize = 11.sp,
                                        color = c.textMuted,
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
                                        MediaTile(
                                            file = media,
                                            tdlib = tdlib,
                                            modifier = Modifier.weight(1f),
                                            onClick = { onOpenLightbox(media, filteredMedia) },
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
private fun FolderAlbumCard(
    album: GalleryFolderSummary,
    tdlib: TdLibManager,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val covers = album.previewFiles
    val interactionSource = remember { MutableInteractionSource() }

    Card(
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.96f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = BorderStroke(1.dp, c.border),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.42f)
                    .background(c.surfaceMuted),
            ) {
                when (covers.size) {
                    0 -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.borderStrong, modifier = Modifier.size(34.dp))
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

                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = Slate900.copy(alpha = 0.8f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = formatCount(album.mediaCount, "item"),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                Text(
                    text = album.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(formatBytes(album.totalBytes), fontSize = 11.sp, color = c.textMuted)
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

@Composable
private fun MediaTile(
    file: FileItem,
    tdlib: TdLibManager,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .pressScale(interactionSource, pressedScale = 0.94f)
            .clip(RoundedCornerShape(12.dp))
            .background(c.surfaceMuted)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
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
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.22f), modifier = Modifier.size(38.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                onClick = onShare,
                shape = CircleShape,
                color = Slate900.copy(alpha = 0.72f),
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share ${file.name}", tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
            Surface(
                onClick = onDownload,
                shape = CircleShape,
                color = Slate900.copy(alpha = 0.72f),
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Download, contentDescription = "Download ${file.name}", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
