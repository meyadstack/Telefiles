package com.telefiles.app.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.BuildConfig
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.formatBytes
import com.telefiles.app.ui.theme.DangerRed
import com.telefiles.app.ui.theme.Slate200
import com.telefiles.app.ui.theme.Slate50
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.SuccessGreen
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesBlueSoft

@Composable
fun SettingsDialog(
    state: TelefilesUiState,
    onDismiss: () -> Unit,
    onScanPcQr: () -> Unit,
    onSaveAutoUpload: (Boolean, String?, String) -> Unit,
    onSyncPhotosNow: () -> Unit,
    onSaveGithubToken: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onLogout: () -> Unit,
) {
    var autoEnabled by remember(state.autoUpload.enabled) { mutableStateOf(state.autoUpload.enabled) }
    var targetFolderId by remember(state.autoUpload.targetFolderId) { mutableStateOf(state.autoUpload.targetFolderId) }
    var targetFolderName by remember(state.autoUpload.targetFolderName) { mutableStateOf(state.autoUpload.targetFolderName) }
    var showTokenInput by remember { mutableStateOf(false) }
    var ghTokenInput by remember(state.githubToken) { mutableStateOf(state.githubToken) }

    val user = state.user

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings", fontWeight = FontWeight.SemiBold, fontSize = 18.sp) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Section 1: Link PC via QR Scanner
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Slate50,
                    border = BorderStroke(1.dp, Slate200),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("PC Login (QR Scanner)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "Already signed in here? Scan the QR code shown on Telefiles PC to sign into PC instantly.",
                            fontSize = 12.sp,
                            color = Slate500,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                onDismiss()
                                onScanPcQr()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Scan PC QR to Link PC", fontSize = 13.sp)
                        }
                    }
                }

                // Section 2: App Updates (In-App Self-Updater)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Slate50,
                    border = BorderStroke(1.dp, Slate200),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = TelefilesBlue, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("App Updates", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                            }
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Slate500,
                            )
                        }
                        Spacer(Modifier.height(6.dp))

                        val updateInfo = state.updateInfo
                        when {
                            state.checkingUpdate -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Checking GitHub Releases...", fontSize = 12.sp, color = Slate500)
                                }
                            }

                            state.updateDownloadProgress != null -> {
                                val pct = (state.updateDownloadProgress * 100).toInt()
                                Text("Downloading update ($pct%)...", fontSize = 12.sp, color = TelefilesBlue)
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { state.updateDownloadProgress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = TelefilesBlue,
                                    trackColor = Slate200,
                                )
                            }

                            updateInfo != null && updateInfo.isNewer -> {
                                Text(
                                    text = "Update available: ${updateInfo.versionTag} (${formatBytes(updateInfo.apkSizeBytes)})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SuccessGreen,
                                )
                                if (updateInfo.notes.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = updateInfo.notes.take(220),
                                        fontSize = 11.sp,
                                        color = Slate500,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = onInstallUpdate,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text("Download & Install ${updateInfo.versionTag}", fontSize = 12.sp)
                                }
                            }

                            updateInfo != null && !updateInfo.isNewer -> {
                                Text(
                                    text = "You're up to date (${updateInfo.versionTag}).",
                                    fontSize = 12.sp,
                                    color = SuccessGreen,
                                )
                            }
                        }

                        if (!state.updateError.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(state.updateError, fontSize = 11.sp, color = DangerRed)
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onCheckUpdates,
                                enabled = !state.checkingUpdate && state.updateDownloadProgress == null,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("Check for Updates", fontSize = 12.sp)
                            }
                            TextButton(onClick = { showTokenInput = !showTokenInput }) {
                                Text(if (state.githubToken.isNotBlank()) "Token ✓" else "Token", fontSize = 11.sp)
                            }
                        }

                        if (showTokenInput) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Optional: GitHub Personal Access Token (needed only if repository is private).",
                                fontSize = 11.sp,
                                color = Slate500,
                            )
                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = ghTokenInput,
                                onValueChange = { ghTokenInput = it },
                                label = { Text("GitHub Token (ghp_...)", fontSize = 12.sp) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    onSaveGithubToken(ghTokenInput)
                                    showTokenInput = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("Save Token", fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Section 3: Auto-Upload New Pictures
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Slate50,
                    border = BorderStroke(1.dp, Slate200),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = TelefilesBlue, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Auto-Upload New Pictures", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                                }
                                Text(
                                    "Automatically backs up new camera photos to Telegram.",
                                    fontSize = 11.sp,
                                    color = Slate500,
                                )
                            }
                            Switch(
                                checked = autoEnabled,
                                onCheckedChange = {
                                    autoEnabled = it
                                    onSaveAutoUpload(it, targetFolderId, targetFolderName)
                                },
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Text("Destination folder: $targetFolderName", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Slate500)
                        Spacer(Modifier.height(4.dp))

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            item {
                                FolderChoiceChip(
                                    name = "Camera Uploads (Auto)",
                                    selected = targetFolderId == null,
                                    isRoot = true,
                                    onClick = {
                                        targetFolderId = null
                                        targetFolderName = "Camera Uploads"
                                        if (autoEnabled) onSaveAutoUpload(true, null, "Camera Uploads")
                                    },
                                )
                            }
                            items(state.allFolders, key = { it.id }) { folder ->
                                FolderChoiceChip(
                                    name = folder.name,
                                    selected = targetFolderId == folder.id,
                                    isRoot = false,
                                    onClick = {
                                        targetFolderId = folder.id
                                        targetFolderName = folder.name
                                        if (autoEnabled) onSaveAutoUpload(true, folder.id, folder.name)
                                    },
                                )
                            }
                        }

                        if (state.autoUpload.enabled) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = onSyncPhotosNow,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("Sync New Photos Now (${state.autoUpload.uploadedCount} backed up)", fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Section 4: Account & Storage Limits
                if (user != null) {
                    HorizontalDivider(color = Slate200)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${user.firstName}${user.lastName?.let { " $it" } ?: ""} (${user.phone})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Slate900,
                        )
                        Text(
                            text = "Channel: ${user.storageChannelTitle} · Limit: ${TelegramLimits.formatLimitLabel(user.maxFileSizeBytes)} / file${if (user.isPremium) " (Premium)" else ""}",
                            fontSize = 11.sp,
                            color = Slate500,
                        )
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                onDismiss()
                                onLogout()
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = DangerRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign out from Telegram", color = DangerRed, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Composable
private fun FolderChoiceChip(
    name: String,
    selected: Boolean,
    isRoot: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) TelefilesBlueSoft else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isRoot) Icons.Rounded.Storage else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (selected) TelefilesBlue else Slate500,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = name,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Slate900 else Slate500,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
