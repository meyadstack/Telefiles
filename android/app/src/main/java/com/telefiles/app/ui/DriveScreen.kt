package com.telefiles.app.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.telefiles.app.data.BreadcrumbItem
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.theme.DangerRed
import com.telefiles.app.ui.theme.Slate200
import com.telefiles.app.ui.theme.Slate50
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesBlueSoft

@Composable
fun DriveScreen(
    state: TelefilesUiState,
    imageLoader: ImageLoader,
    thumbnailUrlProvider: (String) -> String,
    onNavigateFolder: (String?) -> Unit,
    onOpenFolderGallery: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onPreviewFile: (FileItem, List<FileItem>) -> Unit,
    onDownloadFile: (FileItem) -> Unit,
    onShareFolder: (FolderItem) -> Unit,
    onShareFile: (FileItem) -> Unit,
    onRenameFolder: (FolderItem) -> Unit,
    onMoveFolder: (FolderItem) -> Unit,
    onDeleteFolder: (FolderItem) -> Unit,
    onRenameFile: (FileItem) -> Unit,
    onMoveFile: (FileItem) -> Unit,
    onDeleteFile: (FileItem) -> Unit,
    onNewFolder: () -> Unit,
    onUploadClick: () -> Unit,
    onUploadFolderClick: () -> Unit,
) {
    val user = state.user
    val maxLimitLabel = TelegramLimits.formatLimitLabel(user?.maxFileSizeBytes ?: TelegramLimits.STANDARD_MAX_BYTES)

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        // Breadcrumbs + Storage Limit pill
        BreadcrumbRow(
            breadcrumbs = state.breadcrumbs,
            onNavigate = onNavigateFolder,
        )

        // Search + Telegram size limit info strip
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search files & folders...", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Slate500) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Slate50,
                border = BorderStroke(1.dp, Slate200),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${formatBytes(state.stats.totalBytes)} · ${formatCount(state.stats.totalFiles, "file")}",
                        fontSize = 12.sp,
                        color = Slate500,
                    )
                    Text(
                        text = "Telegram limit: $maxLimitLabel / file${if (user?.isPremium == true) " (Premium)" else ""}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TelefilesBlue,
                    )
                }
            }
        }

        if (state.loadingContent && state.folders.isEmpty() && state.files.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TelefilesBlue)
            }
        } else if (state.folders.isEmpty() && state.files.isEmpty()) {
            val folderName = state.breadcrumbs.lastOrNull()?.name ?: "My Drive"
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = Slate200,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (state.searchQuery.isNotBlank()) "No matching results" else "$folderName is empty",
                    style = MaterialTheme.typography.titleMedium,
                    color = Slate900,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Create folders or upload files up to $maxLimitLabel each.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Slate500,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onUploadFolderClick, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Folder")
                    }
                    Button(onClick = onUploadClick, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload Files")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.folders.isNotEmpty()) {
                    item {
                        Text(
                            text = "Folders (${state.folders.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Slate500,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )
                    }
                    items(state.folders, key = { "folder_${it.id}" }) { folder ->
                        FolderRowCard(
                            folder = folder,
                            onClick = { onNavigateFolder(folder.id) },
                            onOpenGallery = { onOpenFolderGallery(folder.id) },
                            onShare = { onShareFolder(folder) },
                            onRename = { onRenameFolder(folder) },
                            onMove = { onMoveFolder(folder) },
                            onDelete = { onDeleteFolder(folder) },
                        )
                    }
                }

                if (state.files.isNotEmpty()) {
                    item {
                        Text(
                            text = "Files (${state.files.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Slate500,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                    }
                    items(state.files, key = { "file_${it.id}" }) { file ->
                        FileRowCard(
                            file = file,
                            imageLoader = imageLoader,
                            thumbnailUrl = thumbnailUrlProvider(file.id),
                            onClick = { onPreviewFile(file, state.files) },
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

@Composable
fun BreadcrumbRow(
    breadcrumbs: List<BreadcrumbItem>,
    onNavigate: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Slate50)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        breadcrumbs.forEachIndexed { idx, crumb ->
            val isLast = idx == breadcrumbs.lastIndex
            if (idx > 0) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Slate500,
                    modifier = Modifier.size(16.dp),
                )
            }
            Surface(
                onClick = { onNavigate(crumb.id) },
                shape = RoundedCornerShape(6.dp),
                color = if (isLast) Color.White else Color.Transparent,
                border = if (isLast) BorderStroke(1.dp, Slate200) else null,
            ) {
                Text(
                    text = crumb.name,
                    fontSize = 13.sp,
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isLast) Slate900 else Slate500,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun FolderRowCard(
    folder: FolderItem,
    onClick: () -> Unit,
    onOpenGallery: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Slate200),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = TelefilesBlueSoft,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = TelefilesBlue)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Slate900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(formatCount(folder.fileCount, "file"))
                        if (folder.totalBytes > 0) append(" · ${formatBytes(folder.totalBytes)}")
                    },
                    fontSize = 12.sp,
                    color = Slate500,
                )
            }
            if (folder.mediaCount > 0) {
                Surface(
                    onClick = onOpenGallery,
                    shape = RoundedCornerShape(8.dp),
                    color = Slate50,
                    border = BorderStroke(1.dp, Slate200),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Collections,
                            contentDescription = "Open folder gallery",
                            tint = TelefilesBlue,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("${folder.mediaCount}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                    }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Folder actions", tint = Slate500)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Open in Gallery") },
                        onClick = {
                            menuOpen = false
                            onOpenGallery()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Share folder link") },
                        onClick = {
                            menuOpen = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to folder") },
                        onClick = {
                            menuOpen = false
                            onMove()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = DangerRed) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FileRowCard(
    file: FileItem,
    imageLoader: ImageLoader,
    thumbnailUrl: String,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Slate200),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (file.mediaKind == "image") {
                AsyncImage(
                    model = thumbnailUrl,
                    imageLoader = imageLoader,
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Slate50),
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Slate50,
                    border = BorderStroke(1.dp, Slate200),
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = fileKindIcon(file.mediaKind),
                            contentDescription = null,
                            tint = fileKindTint(file.mediaKind),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Slate900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${formatBytes(file.size)} · ${file.mediaKind.replaceFirstChar { it.uppercase() }}",
                    fontSize = 12.sp,
                    color = Slate500,
                )
            }

            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share ${file.name}", tint = Slate500)
            }

            IconButton(onClick = onDownload) {
                Icon(Icons.Rounded.Download, contentDescription = "Download ${file.name}", tint = TelefilesBlue)
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "File actions", tint = Slate500)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Share link") },
                        onClick = {
                            menuOpen = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Download") },
                        onClick = {
                            menuOpen = false
                            onDownload()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to folder") },
                        onClick = {
                            menuOpen = false
                            onMove()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = DangerRed) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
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

fun fileKindTint(kind: String): Color = when (kind) {
    "image" -> TelefilesBlue
    "video" -> Color(0xFF4F46E5)
    "audio" -> Color(0xFF059669)
    "document" -> Color(0xFFD97706)
    else -> Slate500
}
