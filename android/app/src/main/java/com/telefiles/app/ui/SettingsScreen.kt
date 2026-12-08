package com.telefiles.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telefiles.app.BuildConfig
import com.telefiles.app.data.DeviceFolderBackupStatus
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesBlueDark
import com.telefiles.app.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    state: TelefilesUiState,
    onSelectTheme: (ThemeMode) -> Unit,
    onScanDeviceFolders: () -> Unit,
    onToggleDeviceFolderApproved: (DeviceFolderBackupStatus, Boolean) -> Unit,
    onBackupApprovedFolders: (onlyBucketId: String?) -> Unit,
    onSaveAutoUpload: (Boolean, String?, String) -> Unit,
    onSyncPhotosNow: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onScanQrLink: () -> Unit,
    onLogout: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val user = state.user

    var autoEnabled by remember(state.autoUpload.enabled) { mutableStateOf(state.autoUpload.enabled) }
    var targetFolderId by remember(state.autoUpload.targetFolderId) { mutableStateOf(state.autoUpload.targetFolderId) }
    var targetFolderName by remember(state.autoUpload.targetFolderName) { mutableStateOf(state.autoUpload.targetFolderName) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showAllDeviceFolders by remember { mutableStateOf(false) }

    val totalUnbackedUp = remember(state.deviceFolders) { state.deviceFolders.sumOf { it.unbackedUpPhotos } }
    val approvedPendingTotal = remember(state.deviceFolders) {
        state.deviceFolders.filter { it.approved }.sumOf { it.unbackedUpPhotos }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Account & Cloud Storage Card
        if (user != null) {
            item {
                val fullName = buildString {
                    append(user.firstName)
                    if (!user.lastName.isNullOrBlank()) append(" ${user.lastName}")
                }.trim().ifBlank { "Telegram User" }
                val initials = fullName.split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercase() }
                    .ifBlank { "T" }
                val limitLabel = TelegramLimits.formatLimitLabel(user.maxFileSizeBytes)

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = c.surface),
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(
                                        Brush.linearGradient(listOf(TelefilesBlue, TelefilesBlueDark)),
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = initials,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = fullName,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (user.isPremium) {
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = c.accentSoft,
                                        ) {
                                            Text(
                                                text = "Premium",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = c.accent,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = user.phone.ifBlank { user.username?.let { "@$it" } ?: "Connected" },
                                    fontSize = 12.sp,
                                    color = c.textMuted,
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatPill(
                                label = "Stored",
                                value = formatBytes(state.stats.totalBytes),
                                modifier = Modifier.weight(1f),
                            )
                            StatPill(
                                label = "Files",
                                value = "${state.stats.totalFiles}",
                                modifier = Modifier.weight(1f),
                            )
                            StatPill(
                                label = "File Limit",
                                value = limitLabel,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = c.success, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Private channel: ${user.storageChannelTitle} · Direct MTProto",
                                fontSize = 11.sp,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 2. Device Picture Backup Scanner & Exact-Folder Approval
        item {
            SettingsCard(
                icon = Icons.Rounded.PhotoLibrary,
                title = "Device Folder Backup",
                subtitle = "Checks which phone pictures are not backed up yet. Approve any folder to back it up with its exact folder name.",
                trailingBadge = when {
                    !state.hasScannedDeviceFolders -> null
                    totalUnbackedUp > 0 -> "$totalUnbackedUp pending"
                    else -> "All synced"
                },
            ) {
                if (!state.hasScannedDeviceFolders && !state.scanningDeviceFolders) {
                    Button(
                        onClick = onScanDeviceFolders,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Check Unbacked-Up Pictures", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else if (state.scanningDeviceFolders) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = c.accent)
                        Spacer(Modifier.width(10.dp))
                        Text("Checking device picture folders...", fontSize = 13.sp, color = c.textMuted)
                    }
                } else if (state.deviceFolders.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("No picture folders found on this device.", fontSize = 12.sp, color = c.textMuted)
                        TextButton(onClick = onScanDeviceFolders) {
                            Text("Rescan", fontSize = 12.sp, color = c.accent)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Summary status pill + rescan button
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = if (totalUnbackedUp > 0) c.surfaceMuted else c.successSoft,
                            border = BorderStroke(1.dp, if (totalUnbackedUp > 0) c.border else c.successBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = if (totalUnbackedUp > 0) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDone,
                                        contentDescription = null,
                                        tint = if (totalUnbackedUp > 0) c.accent else c.success,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (totalUnbackedUp > 0) {
                                            "${formatCount(totalUnbackedUp, "picture")} not backed up across ${formatCount(state.deviceFolders.count { it.unbackedUpPhotos > 0 }, "folder")}"
                                        } else {
                                            "All device pictures are backed up!"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (totalUnbackedUp > 0) c.textPrimary else c.successText,
                                    )
                                }
                                IconButton(
                                    onClick = onScanDeviceFolders,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan folders", tint = c.accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        // Individual device folders with Approve Switch + exact folder name
                        val visibleFolders = if (showAllDeviceFolders || state.deviceFolders.size <= 4) {
                            state.deviceFolders
                        } else {
                            state.deviceFolders.take(4)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(animationSpec = tween(320, easing = TelefilesMotion.SmoothOut)),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            visibleFolders.forEach { folder ->
                                DeviceFolderApprovalRow(
                                    folder = folder,
                                    busy = state.transfer != null,
                                    onToggleApproved = { approved -> onToggleDeviceFolderApproved(folder, approved) },
                                    onBackupThisFolder = { onBackupApprovedFolders(folder.bucketId) },
                                )
                            }
                        }

                        if (state.deviceFolders.size > 4) {
                            OutlinedButton(
                                onClick = { showAllDeviceFolders = !showAllDeviceFolders },
                                border = BorderStroke(1.dp, c.borderStrong),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(38.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    text = if (showAllDeviceFolders) "Show fewer folders" else "Show all ${state.deviceFolders.size} device folders",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (showAllDeviceFolders) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // Primary CTA to back up ALL approved folders at once
                        if (approvedPendingTotal > 0) {
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = { onBackupApprovedFolders(null) },
                                enabled = state.transfer == null,
                                colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Back Up All Approved (${formatCount(approvedPendingTotal, "picture")})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Appearance Card (System / Light / Dark)
        item {
            SettingsCard(
                icon = Icons.Rounded.Palette,
                title = "Appearance",
                subtitle = "Switch between Light, Dark, or follow your phone theme.",
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = c.surfaceMuted,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ThemeOptionButton(
                            label = "System",
                            icon = Icons.Rounded.SettingsBrightness,
                            selected = state.themeMode == ThemeMode.SYSTEM,
                            onClick = { onSelectTheme(ThemeMode.SYSTEM) },
                            modifier = Modifier.weight(1f),
                        )
                        ThemeOptionButton(
                            label = "Light",
                            icon = Icons.Rounded.LightMode,
                            selected = state.themeMode == ThemeMode.LIGHT,
                            onClick = { onSelectTheme(ThemeMode.LIGHT) },
                            modifier = Modifier.weight(1f),
                        )
                        ThemeOptionButton(
                            label = "Dark",
                            icon = Icons.Rounded.DarkMode,
                            selected = state.themeMode == ThemeMode.DARK,
                            onClick = { onSelectTheme(ThemeMode.DARK) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 4. App Updates Card
        item {
            SettingsCard(
                icon = Icons.Rounded.SystemUpdate,
                title = "App Updates",
                trailingBadge = "v${BuildConfig.VERSION_NAME}",
                subtitle = "In-place updates keep your Telegram sign-in and files safe.",
            ) {
                UpdatesStatusBody(
                    state = state,
                    onCheckUpdates = onCheckUpdates,
                    onInstallUpdate = onInstallUpdate,
                )
            }
        }

        // 5. Auto-Upload New Pictures Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = c.surface),
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = c.accentSoft,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Auto-Upload New Photos", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                                Text(
                                    "Also back up future camera photos into one folder.",
                                    fontSize = 12.sp,
                                    color = c.textMuted,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = autoEnabled,
                            onCheckedChange = {
                                autoEnabled = it
                                onSaveAutoUpload(it, targetFolderId, targetFolderName)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = c.accentButton,
                                uncheckedThumbColor = if (c.isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                uncheckedTrackColor = c.surfaceSubtle,
                                uncheckedBorderColor = c.borderStrong,
                            ),
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Destination folder: $targetFolderName",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textSecondary,
                    )
                    Spacer(Modifier.height(8.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = c.surfaceMuted,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 148.dp)
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            item {
                                FolderChoiceRow(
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
                                FolderChoiceRow(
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
                    }

                    if (state.autoUpload.enabled) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onSyncPhotosNow,
                            border = BorderStroke(1.dp, c.borderStrong),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Sync New Photos Now (${state.autoUpload.uploadedCount} backed up)",
                                fontSize = 13.sp,
                                color = c.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        // 6. QR Device Link Card
        item {
            SettingsCard(
                icon = Icons.Rounded.QrCodeScanner,
                title = "Link Telegram Device",
                subtitle = "Scan a Telegram login QR code on another device to authorize it.",
            ) {
                OutlinedButton(
                    onClick = onScanQrLink,
                    border = BorderStroke(1.dp, c.borderStrong),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open QR Scanner", fontSize = 13.sp, color = c.textPrimary)
                }
            }
        }

        // 7. Sign Out Card
        item {
            Surface(
                onClick = { showLogoutConfirm = true },
                shape = RoundedCornerShape(16.dp),
                color = c.dangerSoft,
                border = BorderStroke(1.dp, c.dangerBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sign Out from Telegram",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.danger,
                    )
                }
            }
        }
    }

    if (showLogoutConfirm) {
        ConfirmDeleteDialog(
            title = "Sign out of Telefiles?",
            description = "Your files remain safely stored in your private Telegram channel. You can sign back in anytime to access them.",
            confirmText = "Sign Out",
            onDismiss = { showLogoutConfirm = false },
            onConfirm = onLogout,
        )
    }
}

@Composable
private fun DeviceFolderApprovalRow(
    folder: DeviceFolderBackupStatus,
    busy: Boolean,
    onToggleApproved: (Boolean) -> Unit,
    onBackupThisFolder: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(13.dp),
        color = if (folder.approved) c.accentSoft.copy(alpha = if (c.isDark) 0.55f else 0.45f) else c.surfaceMuted,
        border = BorderStroke(1.dp, if (folder.approved) c.accent.copy(alpha = 0.4f) else c.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (folder.latestThumbUri != null) {
                        AsyncImage(
                            model = remember(folder.latestThumbUri) {
                                ImageRequest.Builder(context)
                                    .data(folder.latestThumbUri)
                                    .crossfade(TelefilesMotion.IMAGE_CROSSFADE_MS)
                                    .build()
                            },
                            contentDescription = folder.folderName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.folderName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    if (folder.unbackedUpPhotos > 0) {
                        Text(
                            text = "${folder.unbackedUpPhotos} not backed up (${formatBytes(folder.unbackedUpBytes)}) · ${folder.backedUpPhotos} saved",
                            fontSize = 11.sp,
                            color = c.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "All ${folder.totalPhotos} pictures backed up",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.successText,
                            )
                        }
                    }
                }

                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = folder.approved,
                    onCheckedChange = onToggleApproved,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = c.accentButton,
                        uncheckedThumbColor = if (c.isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                        uncheckedTrackColor = c.surfaceSubtle,
                        uncheckedBorderColor = c.borderStrong,
                    ),
                )
            }

            if (folder.approved && folder.unbackedUpPhotos > 0) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onBackupThisFolder,
                    enabled = !busy,
                    border = BorderStroke(1.dp, c.accent.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Back up ${folder.unbackedUpPhotos} to \"${folder.folderName}\"",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun UpdatesQuickDialog(
    state: TelefilesUiState,
    onDismiss: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(20.dp),
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = c.accent) },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("App Updates", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.textPrimary)
                Surface(shape = RoundedCornerShape(6.dp), color = c.accentSoft) {
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        },
        text = {
            UpdatesStatusBody(
                state = state,
                onCheckUpdates = onCheckUpdates,
                onInstallUpdate = onInstallUpdate,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = c.accent) }
        },
    )
}

@Composable
private fun UpdatesStatusBody(
    state: TelefilesUiState,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val updateInfo = state.updateInfo

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            state.checkingUpdate -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = c.accent)
                    Spacer(Modifier.width(10.dp))
                    Text("Checking GitHub Releases...", fontSize = 13.sp, color = c.textMuted)
                }
            }

            state.updateDownloadProgress != null -> {
                val pct = (state.updateDownloadProgress * 100).toInt()
                Text("Downloading update ($pct%)...", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.accent)
                LinearProgressIndicator(
                    progress = { state.updateDownloadProgress.coerceIn(0.04f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = c.accent,
                    trackColor = c.border,
                )
            }

            updateInfo != null && updateInfo.isNewer -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = c.successSoft,
                    border = BorderStroke(1.dp, c.successBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "New version available: ${updateInfo.versionTag} (${formatBytes(updateInfo.apkSizeBytes)})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.successText,
                        )
                        if (updateInfo.notes.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = updateInfo.notes.take(240),
                                fontSize = 11.sp,
                                color = c.textSecondary,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
                Button(
                    onClick = onInstallUpdate,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Download & Install ${updateInfo.versionTag}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            updateInfo != null && !updateInfo.isNewer -> {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = c.successSoft,
                    border = BorderStroke(1.dp, c.successBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "You're up to date (${updateInfo.versionTag}).",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.successText,
                        )
                    }
                }
            }
        }

        if (!state.updateError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = c.dangerSoft,
                border = BorderStroke(1.dp, c.dangerBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = state.updateError,
                    fontSize = 12.sp,
                    color = c.danger,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        OutlinedButton(
            onClick = onCheckUpdates,
            enabled = !state.checkingUpdate && state.updateDownloadProgress == null,
            border = BorderStroke(1.dp, c.borderStrong),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("Check for Updates", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
        }
    }
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingBadge: String? = null,
    content: @Composable () -> Unit,
) {
    val c = LocalTelefilesColors.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.accentSoft,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                        Text(subtitle, fontSize = 12.sp, color = c.textMuted, lineHeight = 16.sp)
                    }
                }
                if (trailingBadge != null) {
                    Spacer(Modifier.width(8.dp))
                    Surface(shape = RoundedCornerShape(8.dp), color = c.surfaceMuted, border = BorderStroke(1.dp, c.border)) {
                        Text(
                            text = trailingBadge,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun ThemeOptionButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) c.surface else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, c.accent) else null,
        shadowElevation = if (selected && !c.isDark) 1.dp else 0.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) c.accent else c.textMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) c.textPrimary else c.textMuted,
            )
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = c.surfaceMuted,
        border = BorderStroke(1.dp, c.border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, fontSize = 10.sp, color = c.textMuted, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FolderChoiceRow(
    name: String,
    selected: Boolean,
    isRoot: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) c.accentSoft else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isRoot) Icons.Rounded.Storage else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (selected) c.accent else c.textMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = name,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) c.textPrimary else c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
