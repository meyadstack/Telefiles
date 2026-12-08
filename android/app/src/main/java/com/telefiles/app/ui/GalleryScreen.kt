package com.telefiles.app.ui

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
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.GalleryFolderSummary
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.theme.Slate200
import com.telefiles.app.ui.theme.Slate50
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.TelefilesBlue

@Composable
fun GalleryScreen(
    state: TelefilesUiState,
    imageLoader: ImageLoader,
    thumbnailUrlProvider: (String) -> String,
    onNavigateFolder: (String?) -> Unit,
    onOpenLightbox: (FileItem, List<FileItem>) -> Unit,
    onDownloadFile: (FileItem) -> Unit,
    onShareFile: (FileItem) -> Unit,
    onNewFolder: () -> Unit,
    onUploadClick: () -> Unit,
) {
    var filter by remember(state.currentFolderId) { mutableStateOf("all") }
    val currentName = state.breadcrumbs.lastOrNull()?.name ?: "My Drive"
    val photoCount = state.galleryMedia.count { it.mediaKind == "image" }
    val videoCount = state.galleryMedia.count { it.mediaKind == "video" }
    val filteredMedia = when (filter) {
        "image" -> state.galleryMedia.filter { it.mediaKind == "image" }
        "video" -> state.galleryMedia.filter { it.mediaKind == "video" }
        else -> state.galleryMedia
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        BreadcrumbRow(breadcrumbs = state.breadcrumbs, onNavigate = onNavigateFolder)

        if (state.loadingContent && state.gallerySubfolders.isEmpty() && state.galleryMedia.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TelefilesBlue)
            }
        } else if (state.gallerySubfolders.isEmpty() && state.galleryMedia.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Collections,
                    contentDescription = null,
                    tint = Slate200,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "No photos or videos in $currentName",
                    style = MaterialTheme.typography.titleMedium,
                    color = Slate900,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Create folders for albums or upload photos & videos here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Slate500,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onNewFolder, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Folder")
                    }
                    Button(onClick = onUploadClick, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload Media")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Column {
                        Text(
                            text = "$currentName Gallery",
                            style = MaterialTheme.typography.titleMedium,
                            color = Slate900,
                        )
                        Text(
                            text = "${formatCount(state.gallerySubfolders.size, "folder album")} · ${formatCount(state.galleryMedia.size, "media item")}",
                            fontSize = 12.sp,
                            color = Slate500,
                        )
                    }
                }

                // Folder Albums (2-column grid rows)
                if (state.gallerySubfolders.isNotEmpty()) {
                    item {
                        Text(
                            text = "Folder Albums (${state.gallerySubfolders.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Slate500,
                        )
                    }
                    val albumRows = state.gallerySubfolders.chunked(2)
                    items(albumRows.size) { rowIdx ->
                        val rowAlbums = albumRows[rowIdx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowAlbums.forEach { album ->
                                FolderAlbumCard(
                                    album = album,
                                    imageLoader = imageLoader,
                                    thumbnailUrlProvider = thumbnailUrlProvider,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onNavigateFolder(album.id) },
                                )
                            }
                            if (rowAlbums.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Filter chips + Current folder media
                if (state.galleryMedia.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = filter == "all",
                                onClick = { filter = "all" },
                                label = { Text("All (${state.galleryMedia.size})", fontSize = 12.sp) },
                            )
                            FilterChip(
                                selected = filter == "image",
                                onClick = { filter = "image" },
                                label = { Text("Photos ($photoCount)", fontSize = 12.sp) },
                            )
                            FilterChip(
                                selected = filter == "video",
                                onClick = { filter = "video" },
                                label = { Text("Videos ($videoCount)", fontSize = 12.sp) },
                            )
                        }
                    }

                    val mediaRows = filteredMedia.chunked(3)
                    items(mediaRows.size) { rowIdx ->
                        val rowItems = mediaRows[rowIdx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowItems.forEach { media ->
                                MediaTile(
                                    file = media,
                                    imageLoader = imageLoader,
                                    thumbnailUrl = thumbnailUrlProvider(media.id),
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenLightbox(media, filteredMedia) },
                                    onDownload = { onDownloadFile(media) },
                                    onShare = { onShareFile(media) },
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(Modifier.weight(1f))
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
    imageLoader: ImageLoader,
    thumbnailUrlProvider: (String) -> String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val covers = album.previewFiles

    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Slate200),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.45f)
                    .background(Slate50),
            ) {
                when (covers.size) {
                    0 -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = Slate200, modifier = Modifier.size(34.dp))
                        }
                    }
                    1 -> {
                        CoverSlot(covers[0], imageLoader, thumbnailUrlProvider, Modifier.fillMaxSize())
                    }
                    2 -> {
                        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            CoverSlot(covers[0], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                            CoverSlot(covers[1], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                    3 -> {
                        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            CoverSlot(covers[0], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                            Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CoverSlot(covers[1], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxWidth())
                                CoverSlot(covers[2], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxWidth())
                            }
                        }
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                CoverSlot(covers[0], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                                CoverSlot(covers[1], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                            }
                            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                CoverSlot(covers[2], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                                CoverSlot(covers[3], imageLoader, thumbnailUrlProvider, Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Slate900.copy(alpha = 0.78f),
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

            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = album.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatBytes(album.totalBytes),
                    fontSize = 11.sp,
                    color = Slate500,
                )
            }
        }
    }
}

@Composable
private fun CoverSlot(
    file: FileItem,
    imageLoader: ImageLoader,
    thumbnailUrlProvider: (String) -> String,
    modifier: Modifier,
) {
    if (file.mediaKind == "image") {
        AsyncImage(
            model = thumbnailUrlProvider(file.id),
            imageLoader = imageLoader,
            contentDescription = file.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier.background(Slate900), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun MediaTile(
    file: FileItem,
    imageLoader: ImageLoader,
    thumbnailUrl: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(Slate50)
            .clickable(onClick = onClick),
    ) {
        if (file.mediaKind == "image") {
            AsyncImage(
                model = thumbnailUrl,
                imageLoader = imageLoader,
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Slate900),
                contentAlignment = Alignment.Center,
            ) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.2f), modifier = Modifier.size(38.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                    }
                }
            }
        }

        // Quick share + download buttons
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
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = "Share ${file.name}",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Surface(
                onClick = onDownload,
                shape = CircleShape,
                color = Slate900.copy(alpha = 0.72f),
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = "Download ${file.name}",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
