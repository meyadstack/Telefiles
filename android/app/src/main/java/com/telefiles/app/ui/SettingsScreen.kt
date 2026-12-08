package com.telefiles.app.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telefiles.app.BuildConfig
import com.telefiles.app.data.DeviceFolderBackupStatus
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    state: TelefilesUiState,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleBiometricAppLock: (Boolean) -> Unit,
    onUnlockHiddenFolders: () -> Unit,
    onLockHiddenFolders: () -> Unit,
    onOpenHiddenFolder: (String) -> Unit,
    onUnhideFolder: (FolderItem) -> Unit,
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
            .background(c.canvas)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Account & Storage Summary Card
        if (user != null) {
            item(key = "account_card") {
                val fullName = buildString {
                    append(user.firstName)
                    if (!user.lastName.isNullOrBlank()) append(" ${user.lastName}")
                }.trim().ifBlank { "Telegram user" }
                val initials = fullName.split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercase() }
                    .ifBlank { "T" }
                val limitLabel = TelegramLimits.formatLimitLabel(user.maxFileSizeBytes)

                SettingsPanelCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = c.primaryButtonBg,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initials,
                                    color = c.primaryButtonText,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 18.sp,
                                )
                            }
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
                                    Spacer(Modifier.width(8.dp))
                                    Surface(shape = RoundedCornerShape(999.dp), color = c.surfacePill) {
                                        Text(
                                            text = "Premium",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${user.phone.ifBlank { "Connected" }} · ${user.storageChannelTitle}",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    color = c.textMuted,
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = c.border, thickness = 1.dp)
                    Spacer(Modifier.height(16.dp))

                    // Clean tabular stat row (no boxes inside boxes)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatColumn(label = "Stored", value = formatBytes(state.stats.totalBytes), modifier = Modifier.weight(1f))
                        StatColumn(label = "Files", value = "${state.stats.totalFiles}", modifier = Modifier.weight(1f))
                        StatColumn(label = "Per-file limit", value = limitLabel, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 2. Privacy & Security Card (Biometric App Lock + Hidden Folders Vault)
        item(key = "security_card") {
            SettingsPanelCard {
                Text("Privacy and security", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                Spacer(Modifier.height(2.dp))
                Text("Protect Telefiles and hidden folders with biometrics", fontSize = 13.sp, color = c.textMuted)
                Spacer(Modifier.height(14.dp))

                // Biometric App Lock row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = c.surfacePill,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Biometric app lock", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                            Text("Fingerprint, face unlock, or screen PIN", fontSize = 12.sp, color = c.textMuted)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = state.biometricAppLockEnabled,
                        onCheckedChange = onToggleBiometricAppLock,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = c.accent,
                            uncheckedThumbColor = if (c.isDark) Color(0xFF94949E) else Color(0xFF71717A),
                            uncheckedTrackColor = c.surfacePill,
                            uncheckedBorderColor = c.borderStrong,
                        ),
                    )
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = c.border, thickness = 1.dp)
                Spacer(Modifier.height(14.dp))

                // Hidden Folders Vault section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.hiddenUnlocked) c.mintSoft else c.surfacePill,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.hiddenUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (state.hiddenUnlocked) c.success else c.textPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Hidden folders", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                            Text(
                                text = when {
                                    state.hiddenFolderCount == 0 -> "Hide any folder from its menu or long-press"
                                    state.hiddenUnlocked -> "${formatCount(state.hiddenFolderCount, "folder")} unlocked"
                                    else -> "${formatCount(state.hiddenFolderCount, "folder")} locked"
                                },
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    color = if (state.hiddenUnlocked) c.mintText else c.textMuted,
                                    fontFeatureSettings = "tnum",
                                ),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (state.hiddenUnlocked) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.hiddenFolders.forEach { folder ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = c.surfaceMuted,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(folder.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "${formatCount(folder.fileCount, "file")} · ${formatBytes(folder.totalBytes)}",
                                            style = TextStyle(fontSize = 12.sp, color = c.textMuted, fontFeatureSettings = "tnum"),
                                        )
                                    }
                                    TextButton(onClick = { onOpenHiddenFolder(folder.id) }) {
                                        Text("Open", fontSize = 12.sp, color = c.textPrimary, fontWeight = FontWeight.Medium)
                                    }
                                    TextButton(onClick = { onUnhideFolder(folder) }) {
                                        Text("Unhide", fontSize = 12.sp, color = c.accent, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                        Surface(
                            onClick = onLockHiddenFolders,
                            shape = RoundedCornerShape(999.dp),
                            color = c.surfacePill,
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Lock hidden folders", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                            }
                        }
                    }
                } else {
                    Surface(
                        onClick = onUnlockHiddenFolders,
                        shape = RoundedCornerShape(999.dp),
                        color = c.surfacePill,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.hiddenFolderCount > 0) "Unlock hidden folders (${state.hiddenFolderCount})" else "Unlock hidden folders",
                                style = TextStyle(
                                    fontSize = 14.sp,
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

        // 3. Device Picture Backup Scanner & Exact-Folder Approval
        item(key = "device_backup_card") {
            SettingsPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Device folder backup",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Approve phone folders to back up using exact folder names",
                            fontSize = 13.sp,
                            color = c.textMuted,
                            lineHeight = 18.sp,
                        )
                    }
                    if (state.hasScannedDeviceFolders) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = onScanDeviceFolders,
                            shape = CircleShape,
                            color = c.surfacePill,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan", tint = c.textPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (!state.hasScannedDeviceFolders && !state.scanningDeviceFolders) {
                    Button(
                        onClick = onScanDeviceFolders,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.primaryButtonBg,
                            contentColor = c.primaryButtonText,
                        ),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Check unbacked-up pictures", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.primaryButtonText)
                    }
                } else if (state.scanningDeviceFolders) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = c.textPrimary)
                        Spacer(Modifier.width(10.dp))
                        Text("Checking device picture folders", fontSize = 13.sp, color = c.textMuted)
                    }
                } else if (state.deviceFolders.isEmpty()) {
                    Text("No picture folders found on this device", fontSize = 13.sp, color = c.textMuted)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Status line
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (totalUnbackedUp > 0) c.surfacePill else c.mintSoft,
                            border = if (totalUnbackedUp > 0) null else BorderStroke(1.dp, c.mintBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (totalUnbackedUp > 0) c.accent else c.success),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (totalUnbackedUp > 0) {
                                        "${formatCount(totalUnbackedUp, "picture")} not backed up · ${formatCount(state.deviceFolders.count { it.unbackedUpPhotos > 0 }, "folder")}"
                                    } else {
                                        "All device pictures are backed up"
                                    },
                                    style = TextStyle(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (totalUnbackedUp > 0) c.textPrimary else c.mintText,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }

                        val visibleFolders = if (showAllDeviceFolders || state.deviceFolders.size <= 4) {
                            state.deviceFolders
                        } else {
                            state.deviceFolders.take(4)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(animationSpec = tween(280, easing = TelefilesMotion.SmoothOut)),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            Surface(
                                onClick = { showAllDeviceFolders = !showAllDeviceFolders },
                                shape = RoundedCornerShape(999.dp),
                                color = c.surfacePill,
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (showAllDeviceFolders) "Show fewer folders" else "Show all ${state.deviceFolders.size} folders",
                                        style = TextStyle(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textPrimary,
                                            fontFeatureSettings = "tnum",
                                        ),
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
                        }

                        if (approvedPendingTotal > 0) {
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = { onBackupApprovedFolders(null) },
                                enabled = state.transfer == null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.primaryButtonBg,
                                    contentColor = c.primaryButtonText,
                                ),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Icon(Icons.Rounded.Backup, contentDescription = null, tint = c.primaryButtonText, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Back up approved (${formatCount(approvedPendingTotal, "picture")})",
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.primaryButtonText,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Appearance Card (System / Light / Dark)
        item(key = "appearance_card") {
            SettingsPanelCard {
                Text("Appearance", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                Spacer(Modifier.height(2.dp))
                Text("Choose Light, Dark, or follow your phone theme", fontSize = 13.sp, color = c.textMuted)
                Spacer(Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = c.surfacePill,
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
        item(key = "updates_card") {
            SettingsPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App updates", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text("In-place updates keep your Telegram session and files", fontSize = 13.sp, color = c.textMuted)
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(shape = RoundedCornerShape(999.dp), color = c.surfacePill) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                UpdatesStatusBody(
                    state = state,
                    onCheckUpdates = onCheckUpdates,
                    onInstallUpdate = onInstallUpdate,
                )
            }
        }

        // 5. Auto-Upload New Photos Card
        item(key = "autoupload_card") {
            SettingsPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-upload new photos", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text("Back up future camera shots to one folder", fontSize = 13.sp, color = c.textMuted)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = autoEnabled,
                        onCheckedChange = {
                            autoEnabled = it
                            onSaveAutoUpload(it, targetFolderId, targetFolderName)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = c.accent,
                            uncheckedThumbColor = if (c.isDark) Color(0xFF94949E) else Color(0xFF71717A),
                            uncheckedTrackColor = c.surfacePill,
                            uncheckedBorderColor = c.borderStrong,
                        ),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Destination · $targetFolderName",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textMuted,
                )
                Spacer(Modifier.height(8.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = c.surfaceMuted,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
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
                    Surface(
                        onClick = onSyncPhotosNow,
                        shape = RoundedCornerShape(999.dp),
                        color = c.surfacePill,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Sync new photos (${state.autoUpload.uploadedCount} saved)",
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

        // 6. Link Telegram Device via QR
        item(key = "qr_link_card") {
            SettingsPanelCard {
                Text("Link Telegram device", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                Spacer(Modifier.height(2.dp))
                Text("Scan a Telegram QR login code to authorize another device", fontSize = 13.sp, color = c.textMuted)
                Spacer(Modifier.height(14.dp))
                Surface(
                    onClick = onScanQrLink,
                    shape = RoundedCornerShape(999.dp),
                    color = c.surfacePill,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open QR scanner", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                    }
                }
            }
        }

        // 7. Sign Out
        item(key = "logout_card") {
            Surface(
                onClick = { showLogoutConfirm = true },
                shape = RoundedCornerShape(999.dp),
                color = c.dangerSoft,
                border = BorderStroke(1.dp, c.dangerBorder),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sign out from Telegram",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.danger,
                    )
                }
            }
        }
    }

    if (showLogoutConfirm) {
        ConfirmDeleteDialog(
            title = "Sign out of Telefiles?",
            description = "Your files remain safely stored in your private Telegram channel. Sign back in anytime to access them.",
            confirmText = "Sign out",
            onDismiss = { showLogoutConfirm = false },
            onConfirm = onLogout,
        )
    }
}

@Composable
private fun SettingsPanelCard(
    content: @Composable () -> Unit,
) {
    val c = LocalTelefilesColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = c.surface,
        shadowElevation = if (c.isDark) 0.dp else 2.dp,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
    }
}

@Composable
private fun StatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    Column(modifier = modifier) {
        Text(
            text = value,
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textPrimary,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 12.sp, color = c.textMuted)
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
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceMuted,
        border = if (folder.approved) BorderStroke(1.dp, c.accent.copy(alpha = 0.45f)) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surfacePill),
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
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.folderName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    if (folder.unbackedUpPhotos > 0) {
                        Text(
                            text = "${folder.unbackedUpPhotos} pending (${formatBytes(folder.unbackedUpBytes)}) · ${folder.backedUpPhotos} saved",
                            style = TextStyle(
                                fontSize = 12.sp,
                                color = c.textMuted,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "All ${folder.totalPhotos} backed up",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.mintText,
                                    fontFeatureSettings = "tnum",
                                ),
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = folder.approved,
                    onCheckedChange = onToggleApproved,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = c.accent,
                        uncheckedThumbColor = if (c.isDark) Color(0xFF94949E) else Color(0xFF71717A),
                        uncheckedTrackColor = c.surfacePill,
                        uncheckedBorderColor = c.borderStrong,
                    ),
                )
            }

            if (folder.approved && folder.unbackedUpPhotos > 0) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { if (!busy) onBackupThisFolder() },
                    shape = RoundedCornerShape(999.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Back up ${folder.unbackedUpPhotos} to \"${folder.folderName}\"",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("App updates", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.textPrimary)
                Surface(shape = RoundedCornerShape(999.dp), color = c.surfacePill) {
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary,
                            fontFeatureSettings = "tnum",
                        ),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
            TextButton(onClick = onDismiss) { Text("Close", color = c.textPrimary) }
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
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = c.textPrimary)
                    Spacer(Modifier.width(10.dp))
                    Text("Checking GitHub Releases", fontSize = 13.sp, color = c.textMuted)
                }
            }

            state.updateDownloadProgress != null -> {
                val pct = (state.updateDownloadProgress * 100).toInt()
                Text(
                    text = "Downloading update · $pct%",
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textPrimary,
                        fontFeatureSettings = "tnum",
                    ),
                )
                LinearProgressIndicator(
                    progress = { state.updateDownloadProgress.coerceIn(0.04f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                    color = c.accent,
                    trackColor = c.surfacePill,
                )
            }

            updateInfo != null && updateInfo.isNewer -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = c.mintSoft,
                    border = BorderStroke(1.dp, c.mintBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Update available · ${updateInfo.versionTag} (${formatBytes(updateInfo.apkSizeBytes)})",
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.mintText,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                        if (updateInfo.notes.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = updateInfo.notes.take(220),
                                fontSize = 12.sp,
                                color = c.textSecondary,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }
                Button(
                    onClick = onInstallUpdate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primaryButtonBg,
                        contentColor = c.primaryButtonText,
                    ),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text("Download and install ${updateInfo.versionTag}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.primaryButtonText)
                }
            }

            updateInfo != null && !updateInfo.isNewer -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = c.mintSoft,
                    border = BorderStroke(1.dp, c.mintBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Up to date · ${updateInfo.versionTag}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.mintText,
                        )
                    }
                }
            }
        }

        if (!state.updateError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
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

        Surface(
            onClick = { if (!state.checkingUpdate && state.updateDownloadProgress == null) onCheckUpdates() },
            shape = RoundedCornerShape(999.dp),
            color = c.surfacePill,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("Check for updates", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
            }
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
    val bg by animateColorAsState(
        targetValue = if (selected) c.surface else Color.Transparent,
        animationSpec = tween(220, easing = TelefilesMotion.SmoothOut),
        label = "theme_seg_bg",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        shadowElevation = if (selected && !c.isDark) 2.dp else 0.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) c.textPrimary else c.textMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) c.textPrimary else c.textMuted,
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
        shape = RoundedCornerShape(10.dp),
        color = if (selected) c.surface else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isRoot) Icons.Rounded.Storage else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (selected) c.textPrimary else c.textMuted,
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
