package com.telefiles.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.telefiles.app.data.BiometricHelper
import com.telefiles.app.data.FileCategoryFilter
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatCount
import com.telefiles.app.ui.AuthScreen
import com.telefiles.app.ui.BatchDeleteDialog
import com.telefiles.app.ui.ConfirmDeleteDialog
import com.telefiles.app.ui.DeleteFileDialog
import com.telefiles.app.ui.DriveScreen
import com.telefiles.app.ui.GalleryScreen
import com.telefiles.app.ui.MainTab
import com.telefiles.app.ui.MoveItemDialog
import com.telefiles.app.ui.NameInputDialog
import com.telefiles.app.ui.PreviewDialog
import com.telefiles.app.ui.SettingsScreen
import com.telefiles.app.ui.TelefilesMotion
import com.telefiles.app.ui.TelefilesViewModel
import com.telefiles.app.ui.TransferProgressBanner
import com.telefiles.app.ui.UpdatesQuickDialog
import com.telefiles.app.ui.UploadActionsSheet
import com.telefiles.app.ui.pressScale
import com.telefiles.app.ui.tabTransitionSpec
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.TelefilesTheme

private sealed interface ActiveDialog {
    data object CreateFolder : ActiveDialog
    data object UpdatesQuick : ActiveDialog
    data object BatchMove : ActiveDialog
    data object BatchDelete : ActiveDialog
    data class RenameFolder(val folder: FolderItem) : ActiveDialog
    data class MoveFolder(val folder: FolderItem) : ActiveDialog
    data class DeleteFolder(val folder: FolderItem) : ActiveDialog
    data class RenameFile(val file: FileItem) : ActiveDialog
    data class MoveFile(val file: FileItem) : ActiveDialog
    data class DeleteFile(val file: FileItem) : ActiveDialog
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: TelefilesViewModel = viewModel()
            val state by vm.state.collectAsState()
            TelefilesTheme(themeMode = state.themeMode) { isDark ->
                DisposableEffect(isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                    )
                    onDispose {}
                }
                TelefilesApp(activity = this, vm = vm, isDark = isDark)
            }
        }
    }
}

@Composable
fun TelefilesApp(
    activity: FragmentActivity,
    vm: TelefilesViewModel,
    isDark: Boolean,
) {
    val c = LocalTelefilesColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeDialog by remember { mutableStateOf<ActiveDialog?>(null) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var previewPair by remember { mutableStateOf<Pair<FileItem, List<FileItem>>?>(null) }
    var pendingAutoUploadConfig by remember { mutableStateOf<Triple<Boolean, String?, String>?>(null) }
    var pendingDeviceScan by remember { mutableStateOf(false) }
    var askedNotifications by remember { mutableStateOf(false) }
    var suppressNextBackgroundLock by remember { mutableStateOf(false) }
    var biometricErrorMsg by remember { mutableStateOf<String?>(null) }

    // Auto-lock app (if biometric app lock enabled) and re-lock hidden folders when app leaves foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (suppressNextBackgroundLock) {
                        suppressNextBackgroundLock = false
                    } else {
                        vm.onAppBackgrounded()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    suppressNextBackgroundLock = false
                    if (vm.state.value.user != null) {
                        vm.refreshDeviceStorage(silent = vm.state.value.deviceStorage.measured)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun promptBiometric(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
    ) {
        biometricErrorMsg = null
        suppressNextBackgroundLock = true
        BiometricHelper.authenticate(
            activity = activity,
            title = title,
            subtitle = subtitle,
            onSuccess = {
                suppressNextBackgroundLock = false
                onSuccess()
            },
            onError = { err ->
                suppressNextBackgroundLock = false
                biometricErrorMsg = err
            },
        )
    }

    LaunchedEffect(biometricErrorMsg) {
        val err = biometricErrorMsg ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
        biometricErrorMsg = null
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                suppressNextBackgroundLock = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            ensureNotificationPermission()
            vm.uploadFiles(uris)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            ensureNotificationPermission()
            vm.uploadFolderTree(treeUri)
        }
    }

    val deviceDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { _ -> }

    val requiredMediaPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasAllMediaPermissions(): Boolean = requiredMediaPermissions.all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val anyGranted = results.values.any { it }
        val pending = pendingAutoUploadConfig
        pendingAutoUploadConfig = null
        val wantScan = pendingDeviceScan
        pendingDeviceScan = false
        if (anyGranted) {
            ensureNotificationPermission()
            if (pending != null) {
                vm.configureAutoUpload(pending.first, pending.second, pending.third)
            }
            if (wantScan) {
                vm.scanDeviceFolders()
            }
        } else if (pending != null) {
            vm.configureAutoUpload(false, null, "Camera Uploads")
        }
    }

    fun requestDeviceFolderScan() {
        if (hasAllMediaPermissions()) {
            vm.scanDeviceFolders()
        } else {
            suppressNextBackgroundLock = true
            pendingDeviceScan = true
            mediaPermissionLauncher.launch(requiredMediaPermissions)
        }
    }

    fun requestAutoUploadSave(enabled: Boolean, folderId: String?, folderName: String) {
        if (!enabled) {
            vm.configureAutoUpload(false, folderId, folderName)
            return
        }
        if (hasAllMediaPermissions()) {
            ensureNotificationPermission()
            vm.configureAutoUpload(true, folderId, folderName)
        } else {
            suppressNextBackgroundLock = true
            pendingAutoUploadConfig = Triple(true, folderId, folderName)
            mediaPermissionLauncher.launch(requiredMediaPermissions)
        }
    }

    fun launchFilePicker(mimeTypes: Array<String>) {
        suppressNextBackgroundLock = true
        filePicker.launch(mimeTypes)
    }

    fun launchFolderPicker() {
        suppressNextBackgroundLock = true
        folderPicker.launch(null)
    }

    val canNavigateBackInApp = state.user != null && !state.appLocked && (
        state.isSelectionMode ||
            state.searchQuery.isNotEmpty() ||
            state.fileCategoryFilter != FileCategoryFilter.ALL ||
            state.currentFolderId != null ||
            state.activeTab != MainTab.FILES
        )
    BackHandler(enabled = canNavigateBackInApp) {
        vm.navigateUp()
    }

    LaunchedEffect(state.user != null) {
        if (state.user != null && !askedNotifications) {
            askedNotifications = true
            ensureNotificationPermission()
            // If user already had photo backup enabled on Android 13+, request video read permission seamlessly
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (state.autoUpload.enabled || state.autoUpload.approvedBuckets.isNotEmpty()) &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED
            ) {
                suppressNextBackgroundLock = true
                pendingDeviceScan = true
                mediaPermissionLauncher.launch(requiredMediaPermissions)
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        vm.deviceDeleteIntents.collect { intentSender ->
            runCatching {
                suppressNextBackgroundLock = true
                deviceDeleteLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.shareFileEvents.collect { evt ->
            suppressNextBackgroundLock = true
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = evt.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, evt.uri)
                putExtra(Intent.EXTRA_SUBJECT, evt.fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share \"${evt.fileName}\""))
        }
    }

    LaunchedEffect(Unit) {
        vm.shareMultipleEvents.collect { evt ->
            suppressNextBackgroundLock = true
            val uriArray = ArrayList<Uri>(evt.uris)
            val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = evt.mimeType.ifBlank { "*/*" }
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriArray)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, evt.title))
        }
    }

    val user = state.user
    if (user == null) {
        Scaffold(
            containerColor = c.canvas,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = c.primaryButtonBg,
                        contentColor = c.primaryButtonText,
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            },
        ) { _ ->
            AuthScreen(
                state = state,
                onSaveCredentials = vm::saveTelegramCredentials,
                onSendPhone = vm::sendPhoneNumber,
                onSubmitCode = vm::submitAuthCode,
                onSubmitPassword = vm::submitAuthPassword,
                onCheckUpdates = {
                    activeDialog = ActiveDialog.UpdatesQuick
                    vm.checkForUpdates()
                },
                onToggleTheme = { vm.toggleLightDark(isDark) },
            )
        }
    } else if (state.appLocked) {
        // Biometric App Lock Screen
        BiometricLockScreen(
            onUnlockClick = {
                promptBiometric(
                    title = "Unlock Telefiles",
                    subtitle = "Verify with fingerprint, face unlock, or screen PIN",
                    onSuccess = vm::unlockApp,
                )
            },
        )
    } else {
        val insideFolder = state.currentFolderId != null && state.activeTab != MainTab.SETTINGS
        val currentFolderTitle = state.breadcrumbs.lastOrNull()?.name ?: "Telefiles"

        val syncRotation = if (state.syncing) {
            val infiniteTransition = rememberInfiniteTransition(label = "sync_spin")
            infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(900, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "sync_angle",
            ).value
        } else {
            0f
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.canvas),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header: seamlessly switches between normal header and Multi-Select header
                AnimatedContent(
                    targetState = state.isSelectionMode,
                    transitionSpec = {
                        fadeIn(tween(200, easing = TelefilesMotion.SmoothOut)) togetherWith
                            fadeOut(tween(140))
                    },
                    label = "top_header_mode",
                ) { selecting ->
                    if (selecting) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularHeaderButton(
                                    icon = Icons.Rounded.Close,
                                    contentDescription = "Clear selection",
                                    onClick = vm::clearSelection,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "${state.selectedTotalCount} selected",
                                        style = TextStyle(
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.textPrimary,
                                            fontFeatureSettings = "tnum",
                                        ),
                                    )
                                    val detail = buildList {
                                        if (state.selectedFolderIds.isNotEmpty()) add(formatCount(state.selectedFolderIds.size, "folder"))
                                        if (state.selectedFileIds.isNotEmpty()) add(formatCount(state.selectedFileIds.size, "file"))
                                    }.joinToString(" · ")
                                    Text(
                                        text = detail,
                                        style = TextStyle(fontSize = 12.sp, color = c.textMuted, fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                            Surface(
                                onClick = vm::selectAllVisible,
                                shape = RoundedCornerShape(999.dp),
                                color = c.surface,
                                shadowElevation = if (c.isDark) 0.dp else 2.dp,
                                border = BorderStroke(1.dp, c.border),
                            ) {
                                Text(
                                    text = "Select all",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                AnimatedContent(
                                    targetState = insideFolder,
                                    transitionSpec = {
                                        (fadeIn(tween(220, easing = TelefilesMotion.SmoothOut)) + scaleIn(initialScale = 0.88f, animationSpec = tween(220, easing = TelefilesMotion.SmoothOut))) togetherWith
                                            (fadeOut(tween(160)) + scaleOut(targetScale = 0.88f, animationSpec = tween(160)))
                                    },
                                    label = "header_leading",
                                ) { showBack ->
                                    if (showBack) {
                                        CircularHeaderButton(
                                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Back",
                                            onClick = { vm.navigateUp() },
                                        )
                                    } else {
                                        // New Telefiles Folder-Vault Brand Mark
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF111114),
                                            border = if (c.isDark) BorderStroke(1.dp, c.borderStrong) else null,
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Image(
                                                    painter = painterResource(id = R.drawable.ic_telefiles_mark),
                                                    contentDescription = "Telefiles",
                                                    modifier = Modifier.size(26.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    val titleText = when {
                                        insideFolder -> currentFolderTitle
                                        state.activeTab == MainTab.FILES -> "Telefiles"
                                        state.activeTab == MainTab.GALLERY -> "Gallery"
                                        else -> "Settings"
                                    }
                                    AnimatedContent(
                                        targetState = titleText,
                                        transitionSpec = {
                                            fadeIn(tween(220, easing = TelefilesMotion.SmoothOut)) togetherWith
                                                fadeOut(tween(150))
                                        },
                                        label = "header_title",
                                    ) { shownTitle ->
                                        Text(
                                            text = shownTitle,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = (-0.3).sp,
                                            color = c.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = if (state.viewingHiddenFolder) {
                                            "Hidden folder"
                                        } else {
                                            "${formatBytes(state.stats.totalBytes)} · ${formatCount(state.stats.totalFiles, "file")}"
                                        },
                                        style = TextStyle(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = if (state.viewingHiddenFolder) c.accent else c.textMuted,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularHeaderButton(
                                    icon = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = if (isDark) "Switch to Light mode" else "Switch to Dark mode",
                                    onClick = { vm.toggleLightDark(isDark) },
                                )
                                CircularHeaderButton(
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Sync from Telegram",
                                    iconRotation = syncRotation,
                                    onClick = vm::syncFromTelegram,
                                )
                            }
                        }
                    }
                }

                // Main tab content area
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = state.activeTab,
                        transitionSpec = {
                            tabTransitionSpec(forward = targetState.ordinal >= initialState.ordinal)
                        },
                        label = "main_tab",
                    ) { tab ->
                        when (tab) {
                            MainTab.FILES -> DriveScreen(
                                state = state,
                                tdlib = vm.tdlib,
                                onNavigateFolder = { vm.navigateToFolder(it) },
                                onOpenFolderGallery = { vm.navigateToFolder(it, MainTab.GALLERY) },
                                onSearchChange = vm::updateSearch,
                                onSelectCategory = vm::setFileCategoryFilter,
                                onToggleSelectFolder = vm::toggleSelectFolder,
                                onToggleSelectFile = vm::toggleSelectFile,
                                onPreviewFile = { file, list -> previewPair = file to list },
                                onDownloadFile = {
                                    ensureNotificationPermission()
                                    vm.downloadFile(it)
                                },
                                onShareFile = vm::shareFile,
                                onRenameFolder = { activeDialog = ActiveDialog.RenameFolder(it) },
                                onMoveFolder = { activeDialog = ActiveDialog.MoveFolder(it) },
                                onToggleHideFolder = { folder, hide -> vm.setFolderHidden(folder, hide) },
                                onDeleteFolder = { activeDialog = ActiveDialog.DeleteFolder(it) },
                                onRenameFile = { activeDialog = ActiveDialog.RenameFile(it) },
                                onMoveFile = { activeDialog = ActiveDialog.MoveFile(it) },
                                onDeleteFile = { activeDialog = ActiveDialog.DeleteFile(it) },
                                onUploadClick = { launchFilePicker(arrayOf("*/*")) },
                                onUploadFolderClick = { launchFolderPicker() },
                            )

                            MainTab.GALLERY -> GalleryScreen(
                                state = state,
                                tdlib = vm.tdlib,
                                onNavigateFolder = { vm.navigateToFolder(it) },
                                onToggleSelectFolder = vm::toggleSelectFolder,
                                onToggleSelectFile = vm::toggleSelectFile,
                                onOpenLightbox = { file, list -> previewPair = file to list },
                                onDownloadFile = {
                                    ensureNotificationPermission()
                                    vm.downloadFile(it)
                                },
                                onShareFile = vm::shareFile,
                                onNewFolder = { activeDialog = ActiveDialog.CreateFolder },
                                onUploadClick = { launchFilePicker(arrayOf("image/*", "video/*")) },
                                onReviewBackupFolders = {
                                    vm.selectTab(MainTab.SETTINGS)
                                    requestDeviceFolderScan()
                                },
                            )

                            MainTab.SETTINGS -> SettingsScreen(
                                state = state,
                                onSelectTheme = vm::setThemeMode,
                                onToggleBiometricAppLock = { wantEnabled ->
                                    promptBiometric(
                                        title = if (wantEnabled) "Enable biometric lock" else "Disable biometric lock",
                                        subtitle = "Confirm with fingerprint, face unlock, or screen PIN",
                                        onSuccess = { vm.setBiometricAppLock(wantEnabled) },
                                    )
                                },
                                onUnlockHiddenFolders = {
                                    promptBiometric(
                                        title = "Unlock hidden folders",
                                        subtitle = "Verify with fingerprint, face unlock, or screen PIN",
                                        onSuccess = vm::unlockHiddenFolders,
                                    )
                                },
                                onLockHiddenFolders = vm::lockHiddenFolders,
                                onOpenHiddenFolder = { folderId ->
                                    vm.navigateToFolder(folderId, MainTab.FILES)
                                },
                                onUnhideFolder = { folder -> vm.setFolderHidden(folder, false) },
                                onScanDeviceFolders = ::requestDeviceFolderScan,
                                onToggleDeviceFolderApproved = { folder, approved ->
                                    if (approved) ensureNotificationPermission()
                                    vm.setDeviceFolderApproved(folder, approved)
                                },
                                onBackupApprovedFolders = { onlyBucketId ->
                                    ensureNotificationPermission()
                                    vm.backupApprovedDeviceFolders(onlyBucketId)
                                },
                                onToggleMobileDataBackup = vm::setMobileDataBackupAllowed,
                                onSaveAutoUpload = ::requestAutoUploadSave,
                                onSyncPhotosNow = {
                                    ensureNotificationPermission()
                                    vm.syncNewPhotosNow()
                                },
                                onRefreshStorage = { vm.refreshDeviceStorage(silent = false) },
                                onRequestUsageAccess = {
                                    suppressNextBackgroundLock = true
                                    val pkgIntent = Intent(
                                        Settings.ACTION_USAGE_ACCESS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"),
                                    )
                                    val fallbackIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    runCatching { context.startActivity(pkgIntent) }
                                        .onFailure {
                                            runCatching { context.startActivity(fallbackIntent) }
                                        }
                                },
                                onClearTelefilesCache = vm::clearTelefilesCache,
                                onCheckUpdates = vm::checkForUpdates,
                                onInstallUpdate = {
                                    ensureNotificationPermission()
                                    vm.downloadAndInstallUpdate()
                                },
                                onLogout = vm::logout,
                            )
                        }
                    }
                }
            }

            // Live transfer banner floating above the bottom capsule bar
            AnimatedVisibility(
                visible = state.transfer != null,
                enter = slideInVertically(tween(280, easing = TelefilesMotion.SmoothOut)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(tween(220, easing = TelefilesMotion.SmoothOut)) { it } + fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 84.dp),
            ) {
                state.transfer?.let { transfer ->
                    TransferProgressBanner(
                        transfer = transfer,
                        onCancel = vm::cancelActiveTransfer,
                    )
                }
            }

            // High-contrast floating Add (+) button (hidden on Settings and during Multi-Select)
            val showFab = state.activeTab != MainTab.SETTINGS && state.transfer == null && !state.isSelectionMode
            AnimatedVisibility(
                visible = showFab,
                enter = scaleIn(initialScale = 0.85f, animationSpec = tween(220, easing = TelefilesMotion.SmoothOut)) + fadeIn(tween(200)),
                exit = scaleOut(targetScale = 0.85f, animationSpec = tween(160)) + fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 92.dp),
            ) {
                val addInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = c.primaryButtonBg,
                    shadowElevation = if (c.isDark) 0.dp else 8.dp,
                    border = if (c.isDark) BorderStroke(1.dp, c.borderStrong) else null,
                    modifier = Modifier
                        .size(52.dp)
                        .pressScale(addInteraction, pressedScale = 0.94f)
                        .clickable(interactionSource = addInteraction, indication = null) {
                            showUploadSheet = true
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add files or folder",
                            tint = c.primaryButtonText,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            // High-contrast Snackbar Host positioned above FAB / bottom capsule with zero overlap
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (showFab) 152.dp else 86.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = c.primaryButtonBg,
                    contentColor = c.primaryButtonText,
                    shape = RoundedCornerShape(14.dp),
                )
            }

            // Bottom Floating Capsule: smoothly morphs between Tab Bar and Multi-Select Action Bar
            AnimatedContent(
                targetState = state.isSelectionMode,
                transitionSpec = {
                    (slideInVertically(tween(240, easing = TelefilesMotion.SmoothOut)) { it / 2 } + fadeIn(tween(200))) togetherWith
                        (slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(140)))
                },
                label = "bottom_capsule_mode",
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) { selecting ->
                if (selecting) {
                    val allSelectedFoldersHidden = state.selectedFolderIds.isNotEmpty() &&
                        state.selectedFolderIds.all { id ->
                            (state.folders + state.allFolders).firstOrNull { it.id == id }?.isHidden == true
                        }
                    MultiSelectActionBar(
                        hasFolders = state.selectedFolderIds.isNotEmpty(),
                        hasFiles = state.selectedFileIds.isNotEmpty(),
                        allFoldersHidden = allSelectedFoldersHidden,
                        onMove = { activeDialog = ActiveDialog.BatchMove },
                        onToggleHideFolders = { vm.setSelectedFoldersHidden(!allSelectedFoldersHidden) },
                        onDownload = {
                            ensureNotificationPermission()
                            vm.downloadSelectedFiles()
                        },
                        onShare = vm::shareSelectedFiles,
                        onDelete = { activeDialog = ActiveDialog.BatchDelete },
                    )
                } else {
                    FloatingCapsuleTabBar(
                        activeTab = state.activeTab,
                        onSelectTab = vm::selectTab,
                    )
                }
            }
        }
    }

    if (showUploadSheet) {
        UploadActionsSheet(
            onDismiss = { showUploadSheet = false },
            onUploadFiles = {
                if (state.activeTab == MainTab.GALLERY) {
                    launchFilePicker(arrayOf("image/*", "video/*"))
                } else {
                    launchFilePicker(arrayOf("*/*"))
                }
            },
            onUploadFolder = { launchFolderPicker() },
            onCreateFolder = { activeDialog = ActiveDialog.CreateFolder },
        )
    }

    previewPair?.let { (file, list) ->
        PreviewDialog(
            initialFile = file,
            items = list,
            tdlib = vm.tdlib,
            onDownload = {
                ensureNotificationPermission()
                vm.downloadFile(it)
            },
            onShare = vm::shareFile,
            onDelete = { activeDialog = ActiveDialog.DeleteFile(it) },
            onDismiss = { previewPair = null },
        )
    }

    when (val dlg = activeDialog) {
        ActiveDialog.UpdatesQuick -> UpdatesQuickDialog(
            state = state,
            onDismiss = { activeDialog = null },
            onCheckUpdates = vm::checkForUpdates,
            onInstallUpdate = {
                ensureNotificationPermission()
                vm.downloadAndInstallUpdate()
            },
        )

        ActiveDialog.CreateFolder -> NameInputDialog(
            title = "New folder",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { activeDialog = null },
            onConfirm = vm::createFolder,
        )

        ActiveDialog.BatchMove -> MoveItemDialog(
            itemName = "${state.selectedTotalCount} selected items",
            currentParentId = state.currentFolderId,
            excludeFolderIds = state.selectedFolderIds,
            allFolders = state.allFolders,
            onDismiss = { activeDialog = null },
            onConfirm = { targetId -> vm.moveSelectedItems(targetId) },
        )

        ActiveDialog.BatchDelete -> BatchDeleteDialog(
            folderCount = state.selectedFolderIds.size,
            fileCount = state.selectedFileIds.size,
            onDismiss = { activeDialog = null },
            onConfirm = { alsoDevice -> vm.deleteSelectedItems(alsoDevice) },
        )

        is ActiveDialog.RenameFolder -> NameInputDialog(
            title = "Rename folder",
            label = "Folder name",
            initialValue = dlg.folder.name,
            confirmLabel = "Save",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.renameFolder(dlg.folder.id, it) },
        )

        is ActiveDialog.MoveFolder -> MoveItemDialog(
            itemName = "\"${dlg.folder.name}\"",
            currentParentId = dlg.folder.parentId,
            excludeFolderId = dlg.folder.id,
            allFolders = state.allFolders,
            onDismiss = { activeDialog = null },
            onConfirm = { vm.moveFolder(dlg.folder.id, it) },
        )

        is ActiveDialog.DeleteFolder -> ConfirmDeleteDialog(
            title = "Delete \"${dlg.folder.name}\"?",
            description = if (dlg.folder.fileCount > 0)
                "This permanently deletes the folder and ${dlg.folder.fileCount} files from your Telegram storage channel."
            else
                "This permanently deletes the empty folder.",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.deleteFolder(dlg.folder) },
        )

        is ActiveDialog.RenameFile -> NameInputDialog(
            title = "Rename file",
            label = "File name",
            initialValue = dlg.file.name,
            confirmLabel = "Save",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.renameFile(dlg.file.id, it) },
        )

        is ActiveDialog.MoveFile -> MoveItemDialog(
            itemName = "\"${dlg.file.name}\"",
            currentParentId = dlg.file.folderId,
            allFolders = state.allFolders,
            onDismiss = { activeDialog = null },
            onConfirm = { vm.moveFile(dlg.file.id, it) },
        )

        is ActiveDialog.DeleteFile -> DeleteFileDialog(
            file = dlg.file,
            onDismiss = { activeDialog = null },
            onConfirm = { alsoDeleteFromDevice ->
                vm.deleteFile(dlg.file, alsoDeleteFromDevice)
            },
        )

        null -> Unit
    }
}

@Composable
private fun BiometricLockScreen(
    onUnlockClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var promptedSinceStop by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!promptedSinceStop) {
                        promptedSinceStop = true
                        onUnlockClick()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    promptedSinceStop = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (!promptedSinceStop && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            promptedSinceStop = true
            onUnlockClick()
        }
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF111114),
            border = if (c.isDark) BorderStroke(1.dp, c.borderStrong) else null,
            shadowElevation = if (c.isDark) 0.dp else 4.dp,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(id = R.drawable.ic_telefiles_mark),
                    contentDescription = "Telefiles",
                    modifier = Modifier.size(46.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Telefiles is locked",
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.textPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Verify with fingerprint, face unlock, or screen PIN to open your vault",
            fontSize = 14.sp,
            color = c.textMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onUnlockClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = c.primaryButtonBg,
                contentColor = c.primaryButtonText,
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(50.dp),
        ) {
            Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = c.primaryButtonText, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Unlock", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.primaryButtonText)
        }
    }
}

@Composable
private fun MultiSelectActionBar(
    hasFolders: Boolean,
    hasFiles: Boolean,
    allFoldersHidden: Boolean,
    onMove: () -> Unit,
    onToggleHideFolders: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        shape = RoundedCornerShape(999.dp),
        color = c.surface,
        shadowElevation = if (c.isDark) 0.dp else 10.dp,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionBarButton(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                label = "Move",
                tint = c.textPrimary,
                onClick = onMove,
                modifier = Modifier.weight(1f),
            )
            if (hasFolders) {
                ActionBarButton(
                    icon = if (allFoldersHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    label = if (allFoldersHidden) "Unhide" else "Hide",
                    tint = c.accent,
                    onClick = onToggleHideFolders,
                    modifier = Modifier.weight(1f),
                )
            }
            if (hasFiles) {
                ActionBarButton(
                    icon = Icons.Rounded.Download,
                    label = "Save",
                    tint = c.textPrimary,
                    onClick = onDownload,
                    modifier = Modifier.weight(1f),
                )
                ActionBarButton(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    tint = c.textPrimary,
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                )
            }
            ActionBarButton(
                icon = Icons.Rounded.DeleteOutline,
                label = "Delete",
                tint = c.danger,
                onClick = onDelete,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActionBarButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .pressScale(interactionSource, pressedScale = 0.94f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = tint, maxLines = 1)
    }
}

@Composable
private fun CircularHeaderButton(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color? = null,
    iconRotation: Float = 0f,
    onClick: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = c.surface,
        shadowElevation = if (c.isDark) 0.dp else 2.dp,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier
            .size(40.dp)
            .pressScale(interactionSource, pressedScale = 0.94f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint ?: c.textPrimary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = iconRotation },
            )
        }
    }
}

@Composable
private fun FloatingCapsuleTabBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp),
        shape = RoundedCornerShape(999.dp),
        color = c.surface,
        shadowElevation = if (c.isDark) 0.dp else 10.dp,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsuleTabItem(
                label = "Files",
                icon = Icons.Rounded.Folder,
                selected = activeTab == MainTab.FILES,
                onClick = { onSelectTab(MainTab.FILES) },
                modifier = Modifier.weight(1f),
            )
            CapsuleTabItem(
                label = "Gallery",
                icon = Icons.Rounded.Collections,
                selected = activeTab == MainTab.GALLERY,
                onClick = { onSelectTab(MainTab.GALLERY) },
                modifier = Modifier.weight(1f),
            )
            CapsuleTabItem(
                label = "Settings",
                icon = Icons.Rounded.Settings,
                selected = activeTab == MainTab.SETTINGS,
                onClick = { onSelectTab(MainTab.SETTINGS) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CapsuleTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    val bgColor by animateColorAsState(
        targetValue = if (selected) c.navActiveBg else Color.Transparent,
        animationSpec = tween(220, easing = TelefilesMotion.SmoothOut),
        label = "tab_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) c.textPrimary else c.textMuted,
        animationSpec = tween(220, easing = TelefilesMotion.SmoothOut),
        label = "tab_content",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        modifier = modifier
            .fillMaxHeight()
            .pressScale(interactionSource, pressedScale = 0.96f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
