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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefiles.app.data.BreadcrumbItem
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.telefilesTextFieldColors
import java.io.File

@Composable
fun DriveScreen(
    state: TelefilesUiState,
    tdlib: TdLibManager,
    onNavigateFolder: (String?) -> Unit,
    onOpenFolderGallery: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onPreviewFile: (FileItem, List<FileItem>) -> Unit,
    onDownloadFile: (FileItem) -> Unit,
    onShareFile: (FileItem) -> Unit,
    onRenameFolder: (FolderItem) -> Unit,
    onMoveFolder: (FolderItem) -> Unit,
    onDeleteFolder: (FolderItem) -> Unit,
    onRenameFile: (FileItem) -> Unit,
    onMoveFile: (FileItem) -> Unit,
    onDeleteFile: (FileItem) -> Unit,
    onUploadClick: () -> Unit,
    onUploadFolderClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val user = state.user
    val maxLimitLabel = TelegramLimits.formatLimitLabel(user?.maxFileSizeBytes ?: TelegramLimits.STANDARD_MAX_BYTES)

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        BreadcrumbRow(breadcrumbs = state.breadcrumbs, onNavigate = onNavigateFolder)

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search files & folders...", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary),
                colors = telefilesTextFieldColors(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${formatBytes(state.stats.totalBytes)} · ${formatCount(state.stats.totalFiles, "file")}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textSecondary,
                    )
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = c.accentSoft,
                    ) {
                        Text(
                            text = "Max $maxLimitLabel${if (user?.isPremium == true) " · Pro" else ""}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }

        if (state.syncing && state.folders.isEmpty() && state.files.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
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
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.accent, modifier = Modifier.size(36.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (state.searchQuery.isNotBlank()) "No matching results" else "$folderName is empty",
                    style = MaterialTheme.typography.titleMedium,
                    color = c.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Upload multiple files or an entire folder directly to Telegram (up to $maxLimitLabel each).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textMuted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onUploadFolderClick,
                        border = BorderStroke(1.dp, c.borderStrong),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.DriveFolderUpload, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Folder", color = c.textPrimary)
                    }
                    Button(
                        onClick = onUploadClick,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload Files")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.folders.isNotEmpty()) {
                    item {
                        Text(
                            text = "Folders (${state.folders.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textMuted,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )
                    }
                    items(state.folders, key = { "folder_${it.id}" }) { folder ->
                        FolderRowCard(
                            folder = folder,
                            onClick = { onNavigateFolder(folder.id) },
                            onOpenGallery = { onOpenFolderGallery(folder.id) },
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
                            color = c.textMuted,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                    }
                    items(state.files, key = { "file_${it.id}" }) { file ->
                        FileRowCard(
                            file = file,
                            tdlib = tdlib,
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
fun TelegramThumbImage(
    file: FileItem,
    tdlib: TdLibManager,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    var localPath by remember(file.telegramMessageId) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.telegramMessageId) {
        if (file.mediaKind == "image") {
            localPath = tdlib.getThumbnailPath(file)
        }
    }

    if (localPath != null) {
        AsyncImage(
            model = File(localPath!!),
            contentDescription = file.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(c.surfaceMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = fileKindIcon(file.mediaKind),
                contentDescription = null,
                tint = fileKindTint(file.mediaKind, c.isDark),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun BreadcrumbRow(
    breadcrumbs: List<BreadcrumbItem>,
    onNavigate: (String?) -> Unit,
) {
    val c = LocalTelefilesColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.topBar)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        breadcrumbs.forEachIndexed { idx, crumb ->
            val isLast = idx == breadcrumbs.lastIndex
            if (idx > 0) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(16.dp))
            }
            Surface(
                onClick = { onNavigate(crumb.id) },
                shape = RoundedCornerShape(8.dp),
                color = if (isLast) c.accentSoft else Color.Transparent,
                border = if (isLast) BorderStroke(1.dp, c.accent.copy(alpha = 0.25f)) else null,
            ) {
                Text(
                    text = crumb.name,
                    fontSize = 13.sp,
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isLast) c.accent else c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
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
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = c.accentSoft,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = buildString {
                        append(formatCount(folder.fileCount, "file"))
                        if (folder.totalBytes > 0) append(" · ${formatBytes(folder.totalBytes)}")
                    },
                    fontSize = 12.sp,
                    color = c.textMuted,
                )
            }
            if (folder.mediaCount > 0) {
                Surface(
                    onClick = onOpenGallery,
                    shape = RoundedCornerShape(8.dp),
                    color = c.surfaceMuted,
                    border = BorderStroke(1.dp, c.border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Collections, contentDescription = "Open gallery", tint = c.accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${folder.mediaCount}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                    }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Folder actions", tint = c.textMuted)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = c.surface,
                ) {
                    DropdownMenuItem(text = { Text("Open in Gallery", color = c.textPrimary) }, onClick = { menuOpen = false; onOpenGallery() })
                    DropdownMenuItem(text = { Text("Rename", color = c.textPrimary) }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Move to folder", color = c.textPrimary) }, onClick = { menuOpen = false; onMove() })
                    DropdownMenuItem(text = { Text("Delete", color = c.danger) }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun FileRowCard(
    file: FileItem,
    tdlib: TdLibManager,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TelegramThumbImage(
                file = file,
                tdlib = tdlib,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )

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
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "${formatBytes(file.size)} · ${file.mediaKind.replaceFirstChar { it.uppercase() }}",
                    fontSize = 12.sp,
                    color = c.textMuted,
                )
            }

            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share ${file.name}", tint = c.textMuted, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onDownload) {
                Icon(Icons.Rounded.Download, contentDescription = "Download ${file.name}", tint = c.accent, modifier = Modifier.size(21.dp))
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "File actions", tint = c.textMuted)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = c.surface,
                ) {
                    DropdownMenuItem(text = { Text("Share file", color = c.textPrimary) }, onClick = { menuOpen = false; onShare() })
                    DropdownMenuItem(text = { Text("Download", color = c.textPrimary) }, onClick = { menuOpen = false; onDownload() })
                    DropdownMenuItem(text = { Text("Rename", color = c.textPrimary) }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Move to folder", color = c.textPrimary) }, onClick = { menuOpen = false; onMove() })
                    DropdownMenuItem(text = { Text("Delete", color = c.danger) }, onClick = { menuOpen = false; onDelete() })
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

fun fileKindTint(kind: String, isDark: Boolean = false): Color = when (kind) {
    "image" -> if (isDark) Color(0xFF38BDF8) else TelefilesBlue
    "video" -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
    "audio" -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
    "document" -> if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    else -> if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
}
