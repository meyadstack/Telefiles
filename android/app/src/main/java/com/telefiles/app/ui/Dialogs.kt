package com.telefiles.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.data.AutoUploadSettings
import com.telefiles.app.data.FolderItem
import com.telefiles.app.ui.theme.DangerRed
import com.telefiles.app.ui.theme.Slate200
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesBlueSoft

@Composable
fun NameInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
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
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun MoveItemDialog(
    itemName: String,
    currentParentId: String?,
    excludeFolderId: String? = null,
    allFolders: List<FolderItem>,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
) {
    var selectedId by remember { mutableStateOf(currentParentId) }

    val excluded = remember(allFolders, excludeFolderId) {
        val set = mutableSetOf<String>()
        if (excludeFolderId != null) {
            set.add(excludeFolderId)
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
        title = { Text("Move \"$itemName\"", fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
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
            Button(onClick = {
                onConfirm(selectedId)
                onDismiss()
            }) {
                Text("Move Here")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) TelefilesBlueSoft else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isRoot) Icons.Rounded.Storage else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (selected) TelefilesBlue else Slate500,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Slate900 else Slate500,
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
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = { Text(description, fontSize = 14.sp, color = Slate500) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun TransferProgressBanner(transfer: TransferProgress, modifier: Modifier = Modifier) {
    val animatedProgress by animateFloatAsState(
        targetValue = transfer.progress.coerceIn(0.04f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "transfer_progress",
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Slate200),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = transfer.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate900,
                )
                Text(
                    text = "${(transfer.progress * 100).toInt()}%",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = TelefilesBlue,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = transfer.fileName,
                fontSize = 12.sp,
                color = Slate500,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = TelefilesBlue,
                trackColor = Slate200,
            )
        }
    }
}

@Composable
fun AutoUploadDialog(
    settings: AutoUploadSettings,
    allFolders: List<FolderItem>,
    onDismiss: () -> Unit,
    onRequestSave: (enabled: Boolean, folderId: String?, folderName: String) -> Unit,
    onSyncNow: () -> Unit,
) {
    var enabled by remember(settings.enabled) { mutableStateOf(settings.enabled) }
    var selectedFolderId by remember(settings.targetFolderId) { mutableStateOf(settings.targetFolderId) }
    var selectedFolderName by remember(settings.targetFolderName) { mutableStateOf(settings.targetFolderName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = TelefilesBlue) },
        title = { Text("Auto-Upload New Pictures", fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Back up new photos automatically", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Slate900)
                        Text(
                            "Watches your gallery and uploads new photos to Telegram.",
                            fontSize = 12.sp,
                            color = Slate500,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                Text("Destination folder", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Slate500)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        MoveTargetRow(
                            name = "Camera Uploads (Auto)",
                            selected = selectedFolderId == null,
                            isRoot = true,
                            onClick = {
                                selectedFolderId = null
                                selectedFolderName = "Camera Uploads"
                            },
                        )
                    }
                    items(allFolders, key = { it.id }) { folder ->
                        MoveTargetRow(
                            name = folder.name,
                            selected = selectedFolderId == folder.id,
                            isRoot = false,
                            onClick = {
                                selectedFolderId = folder.id
                                selectedFolderName = folder.name
                            },
                        )
                    }
                }

                if (settings.uploadedCount > 0) {
                    Text(
                        text = "${settings.uploadedCount} new photo${if (settings.uploadedCount == 1) "" else "s"} auto-uploaded so far.",
                        fontSize = 11.sp,
                        color = Slate500,
                    )
                }

                if (settings.enabled) {
                    OutlinedButton(
                        onClick = {
                            onSyncNow()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text("Sync New Photos Now", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onRequestSave(enabled, selectedFolderId, selectedFolderName)
                    onDismiss()
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

