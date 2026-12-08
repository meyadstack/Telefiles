package com.telefiles.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.theme.DangerRed
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.telefilesTextFieldColors

@Composable
fun NameInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val c = LocalTelefilesColors.current
    var text by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.textPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(label, color = c.placeholder) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary),
                colors = telefilesTextFieldColors(),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (text.isNotBlank()) {
                        onConfirm(text.trim())
                        onDismiss()
                    }
                },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primaryButtonBg,
                    contentColor = c.primaryButtonText,
                ),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(confirmLabel, color = c.primaryButtonText, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
        },
    )
}

@Composable
fun DeleteFileDialog(
    file: FileItem,
    onDismiss: () -> Unit,
    onConfirm: (alsoDeleteFromDevice: Boolean) -> Unit,
) {
    val c = LocalTelefilesColors.current
    var alsoRemoveFromDevice by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Delete \"${file.name}\"?",
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = c.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Removes this file from Telefiles and deletes its copy from your Telegram channel.",
                    fontSize = 14.sp,
                    color = c.textMuted,
                    lineHeight = 20.sp,
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (alsoRemoveFromDevice) c.dangerSoft else c.surfaceMuted,
                    border = if (alsoRemoveFromDevice) BorderStroke(1.dp, c.dangerBorder) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { alsoRemoveFromDevice = !alsoRemoveFromDevice },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = alsoRemoveFromDevice,
                            onCheckedChange = { alsoRemoveFromDevice = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = DangerRed,
                                uncheckedColor = c.textMuted,
                                checkmarkColor = Color.White,
                            ),
                        )
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = "Also remove from this device",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                            )
                            Text(
                                text = "Delete matching copy from phone Gallery or Downloads",
                                fontSize = 12.sp,
                                color = c.textMuted,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(alsoRemoveFromDevice)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(if (alsoRemoveFromDevice) "Delete everywhere" else "Delete from cloud", color = Color.White, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
        },
    )
}

@Composable
fun BatchDeleteDialog(
    folderCount: Int,
    fileCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (alsoDeleteFromDevice: Boolean) -> Unit,
) {
    val c = LocalTelefilesColors.current
    var alsoRemoveFromDevice by remember { mutableStateOf(false) }

    val summary = buildList {
        if (folderCount > 0) add(formatCount(folderCount, "folder"))
        if (fileCount > 0) add(formatCount(fileCount, "file"))
    }.joinToString(" and ")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Delete $summary?",
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = c.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (folderCount > 0)
                        "Selected folders, their contents, and selected files will be permanently deleted from your Telegram channel."
                    else
                        "Selected files will be permanently deleted from Telefiles and your Telegram channel.",
                    fontSize = 14.sp,
                    color = c.textMuted,
                    lineHeight = 20.sp,
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (alsoRemoveFromDevice) c.dangerSoft else c.surfaceMuted,
                    border = if (alsoRemoveFromDevice) BorderStroke(1.dp, c.dangerBorder) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { alsoRemoveFromDevice = !alsoRemoveFromDevice },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = alsoRemoveFromDevice,
                            onCheckedChange = { alsoRemoveFromDevice = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = DangerRed,
                                uncheckedColor = c.textMuted,
                                checkmarkColor = Color.White,
                            ),
                        )
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = "Also remove from this device",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                            )
                            Text(
                                text = "Delete matching copies from phone Gallery or Downloads",
                                fontSize = 12.sp,
                                color = c.textMuted,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(alsoRemoveFromDevice)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(if (alsoRemoveFromDevice) "Delete everywhere" else "Delete", color = Color.White, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
        },
    )
}

@Composable
fun MoveItemDialog(
    itemName: String,
    currentParentId: String?,
    excludeFolderId: String? = null,
    excludeFolderIds: Set<String> = emptySet(),
    allFolders: List<FolderItem>,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
) {
    val c = LocalTelefilesColors.current
    var selectedId by remember { mutableStateOf(currentParentId) }

    val excluded = remember(allFolders, excludeFolderId, excludeFolderIds) {
        val set = mutableSetOf<String>()
        if (excludeFolderId != null) set.add(excludeFolderId)
        set.addAll(excludeFolderIds)
        if (set.isNotEmpty()) {
            var added = true
            while (added) {
                added = false
                for (f in allFolders) {
                    if (f.parentId != null && f.parentId in set && f.id !in set) {
                        set.add(f.id)
                        added = true
                    }
                }
            }
        }
        set
    }
    val selectable = remember(allFolders, excluded) {
        allFolders.filter { it.id !in excluded }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Move $itemName", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.textPrimary) },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    MoveTargetRow(
                        name = "My Drive (Root)",
                        selected = selectedId == null,
                        isRoot = true,
                        onClick = { selectedId = null },
                    )
                }
                items(selectable, key = { it.id }) { folder ->
                    MoveTargetRow(
                        name = folder.name,
                        selected = selectedId == folder.id,
                        isRoot = false,
                        onClick = { selectedId = folder.id },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(selectedId)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primaryButtonBg,
                    contentColor = c.primaryButtonText,
                ),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text("Move here", color = c.primaryButtonText, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
        },
    )
}

@Composable
private fun MoveTargetRow(
    name: String,
    selected: Boolean,
    isRoot: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) c.surfacePill else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isRoot) Icons.Rounded.Storage else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (selected) c.textPrimary else c.textMuted,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) c.textPrimary else c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ConfirmDeleteDialog(
    title: String,
    description: String,
    confirmText: String = "Delete",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.textPrimary) },
        text = { Text(description, fontSize = 14.sp, color = c.textMuted, lineHeight = 20.sp) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(confirmText, color = Color.White, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadActionsSheet(
    onDismiss: () -> Unit,
    onUploadFiles: () -> Unit,
    onUploadFolder: () -> Unit,
    onCreateFolder: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Add to Telefiles", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
            Spacer(Modifier.height(4.dp))
            SheetActionRow(
                icon = Icons.Rounded.UploadFile,
                title = "Upload files",
                subtitle = "Select photos, videos, or documents",
                onClick = { onDismiss(); onUploadFiles() },
            )
            SheetActionRow(
                icon = Icons.Rounded.DriveFolderUpload,
                title = "Upload entire folder",
                subtitle = "Preserves nested subfolders",
                onClick = { onDismiss(); onUploadFolder() },
            )
            SheetActionRow(
                icon = Icons.Rounded.CreateNewFolder,
                title = "New folder",
                subtitle = "Create a folder in this location",
                onClick = { onDismiss(); onCreateFolder() },
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = c.surfacePill,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = c.surface,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                Text(subtitle, fontSize = 12.sp, color = c.textMuted)
            }
        }
    }
}

@Composable
fun TransferProgressBanner(
    transfer: TransferProgress,
    onCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = transfer.progress.coerceIn(0.04f, 1f),
        animationSpec = tween(durationMillis = 220, easing = TelefilesMotion.SmoothOut),
        label = "transfer_progress",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        color = c.surface,
        shadowElevation = if (c.isDark) 0.dp else 8.dp,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = transfer.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${(transfer.progress * 100).toInt()}%",
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accent,
                        fontFeatureSettings = "tnum",
                    ),
                )
                if (onCancel != null) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = onCancel,
                        shape = RoundedCornerShape(999.dp),
                        color = c.surfacePill,
                        modifier = Modifier.size(24.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel transfer",
                                tint = c.textMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = transfer.fileName,
                fontSize = 12.sp,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                color = c.accent,
                trackColor = c.surfacePill,
            )
        }
    }
}
