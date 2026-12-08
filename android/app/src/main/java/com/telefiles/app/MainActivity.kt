package com.telefiles.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.ui.AuthScreen
import com.telefiles.app.ui.ConfirmDeleteDialog
import com.telefiles.app.ui.DeleteFileDialog
import com.telefiles.app.ui.DriveScreen
import com.telefiles.app.ui.GalleryScreen
import com.telefiles.app.ui.MainTab
import com.telefiles.app.ui.MoveItemDialog
import com.telefiles.app.ui.NameInputDialog
import com.telefiles.app.ui.PreviewDialog
import com.telefiles.app.ui.QrScannerDialog
import com.telefiles.app.ui.SettingsScreen
import com.telefiles.app.ui.TelefilesMotion
import com.telefiles.app.ui.TelefilesViewModel
import com.telefiles.app.ui.TransferProgressBanner
import com.telefiles.app.ui.UpdatesQuickDialog
import com.telefiles.app.ui.UploadActionsSheet
import com.telefiles.app.ui.tabTransitionSpec
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesBlueDark
import com.telefiles.app.ui.theme.TelefilesTheme

private sealed interface ActiveDialog {
    data object CreateFolder : ActiveDialog
    data object UpdatesQuick : ActiveDialog
    data class RenameFolder(val folder: FolderItem) : ActiveDialog
    data class MoveFolder(val folder: FolderItem) : ActiveDialog
    data class DeleteFolder(val folder: FolderItem) : ActiveDialog
    data class RenameFile(val file: FileItem) : ActiveDialog
    data class MoveFile(val file: FileItem) : ActiveDialog
    data class DeleteFile(val file: FileItem) : ActiveDialog
}

class MainActivity : ComponentActivity() {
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
                TelefilesApp(vm = vm, isDark = isDark)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelefilesApp(
    vm: TelefilesViewModel,
    isDark: Boolean,
) {
    val c = LocalTelefilesColors.current
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeDialog by remember { mutableStateOf<ActiveDialog?>(null) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var previewPair by remember { mutableStateOf<Pair<FileItem, List<FileItem>>?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var pendingAutoUploadConfig by remember { mutableStateOf<Triple<Boolean, String?, String>?>(null) }
    var pendingDeviceScan by remember { mutableStateOf(false) }
    var askedNotifications by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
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

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) showQrScanner = true
    }

    val photoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingAutoUploadConfig
        pendingAutoUploadConfig = null
        val wantScan = pendingDeviceScan
        pendingDeviceScan = false
        if (granted) {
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
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            vm.scanDeviceFolders()
        } else {
            pendingDeviceScan = true
            photoPermissionLauncher.launch(permission)
        }
    }

    fun launchQrScanner() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            showQrScanner = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestAutoUploadSave(enabled: Boolean, folderId: String?, folderName: String) {
        if (!enabled) {
            vm.configureAutoUpload(false, folderId, folderName)
            return
        }
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            ensureNotificationPermission()
            vm.configureAutoUpload(true, folderId, folderName)
        } else {
            pendingAutoUploadConfig = Triple(true, folderId, folderName)
            photoPermissionLauncher.launch(permission)
        }
    }

    // Hierarchical Android Back button handling:
    // 1) Clear active search -> 2) Go up to parent folder -> 3) Return to Files tab -> 4) Exit app at Files root
    val canNavigateBackInApp = state.user != null && (
        state.searchQuery.isNotEmpty() ||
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
                deviceDeleteLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.shareFileEvents.collect { evt ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = evt.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, evt.uri)
                putExtra(Intent.EXTRA_SUBJECT, evt.fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share \"${evt.fileName}\""))
        }
    }

    val user = state.user
    if (user == null) {
        Scaffold(
            containerColor = c.canvas,
            snackbarHost = { SnackbarHost(snackbarHostState) },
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

        Scaffold(
            containerColor = c.canvas,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AnimatedContent(
                                    targetState = insideFolder,
                                    transitionSpec = {
                                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.85f, animationSpec = tween(240))) togetherWith
                                            (fadeOut(tween(180)) + scaleOut(targetScale = 0.85f, animationSpec = tween(180)))
                                    },
                                    label = "topbar_leading",
                                ) { showBack ->
                                    if (showBack) {
                                        IconButton(
                                            onClick = { vm.navigateUp() },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = "Back to parent folder",
                                                tint = c.textPrimary,
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(
                                                    Brush.linearGradient(listOf(TelefilesBlue, TelefilesBlueDark)),
                                                    RoundedCornerShape(10.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    val titleText = when {
                                        insideFolder -> currentFolderTitle
                                        state.activeTab == MainTab.FILES -> "Telefiles"
                                        state.activeTab == MainTab.GALLERY -> "Gallery"
                                        else -> "Settings"
                                    }
                                    AnimatedContent(
                                        targetState = titleText,
                                        transitionSpec = {
                                            fadeIn(tween(240, easing = TelefilesMotion.SmoothOut)) togetherWith
                                                fadeOut(tween(160))
                                        },
                                        label = "topbar_title",
                                    ) { shownTitle ->
                                        Text(
                                            text = shownTitle,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = c.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = "${user.firstName} · ${user.storageChannelTitle}",
                                        fontSize = 11.sp,
                                        color = c.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(onClick = { vm.toggleLightDark(isDark) }) {
                                AnimatedContent(
                                    targetState = isDark,
                                    transitionSpec = {
                                        (fadeIn(tween(260)) + scaleIn(initialScale = 0.7f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))) togetherWith
                                            (fadeOut(tween(180)) + scaleOut(targetScale = 0.7f, animationSpec = tween(180)))
                                    },
                                    label = "theme_icon",
                                ) { darkNow ->
                                    Icon(
                                        imageVector = if (darkNow) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                        contentDescription = if (darkNow) "Switch to Light Mode" else "Switch to Dark Mode",
                                        tint = c.textMuted,
                                    )
                                }
                            }
                            IconButton(onClick = vm::syncFromTelegram) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Sync from Telegram",
                                    tint = c.accent,
                                    modifier = Modifier.graphicsLayer { rotationZ = syncRotation },
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = c.topBar,
                            titleContentColor = c.textPrimary,
                        ),
                    )
                    HorizontalDivider(color = c.border, thickness = 1.dp)
                }
            },
            bottomBar = {
                Column {
                    HorizontalDivider(color = c.border, thickness = 1.dp)
                    NavigationBar(containerColor = c.navBar, tonalElevation = 0.dp) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = c.accent,
                            selectedTextColor = c.accent,
                            indicatorColor = c.accentSoft,
                            unselectedIconColor = c.textMuted,
                            unselectedTextColor = c.textMuted,
                        )
                        NavigationBarItem(
                            selected = state.activeTab == MainTab.FILES,
                            onClick = { vm.selectTab(MainTab.FILES) },
                            icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                            label = { Text("Files", fontWeight = FontWeight.Medium) },
                            colors = navColors,
                        )
                        NavigationBarItem(
                            selected = state.activeTab == MainTab.GALLERY,
                            onClick = { vm.selectTab(MainTab.GALLERY) },
                            icon = { Icon(Icons.Rounded.Collections, contentDescription = null) },
                            label = { Text("Gallery", fontWeight = FontWeight.Medium) },
                            colors = navColors,
                        )
                        NavigationBarItem(
                            selected = state.activeTab == MainTab.SETTINGS,
                            onClick = { vm.selectTab(MainTab.SETTINGS) },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text("Settings", fontWeight = FontWeight.Medium) },
                            colors = navColors,
                        )
                    }
                }
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = state.activeTab != MainTab.SETTINGS,
                    enter = scaleIn(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeIn(tween(240)),
                    exit = scaleOut(tween(200)) + fadeOut(tween(180)),
                ) {
                    FloatingActionButton(
                        onClick = { showUploadSheet = true },
                        containerColor = c.accentButton,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(16.dp),
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Upload or create folder")
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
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
                            onPreviewFile = { file, list -> previewPair = file to list },
                            onDownloadFile = {
                                ensureNotificationPermission()
                                vm.downloadFile(it)
                            },
                            onShareFile = vm::shareFile,
                            onRenameFolder = { activeDialog = ActiveDialog.RenameFolder(it) },
                            onMoveFolder = { activeDialog = ActiveDialog.MoveFolder(it) },
                            onDeleteFolder = { activeDialog = ActiveDialog.DeleteFolder(it) },
                            onRenameFile = { activeDialog = ActiveDialog.RenameFile(it) },
                            onMoveFile = { activeDialog = ActiveDialog.MoveFile(it) },
                            onDeleteFile = { activeDialog = ActiveDialog.DeleteFile(it) },
                            onUploadClick = { filePicker.launch(arrayOf("*/*")) },
                            onUploadFolderClick = { folderPicker.launch(null) },
                        )

                        MainTab.GALLERY -> GalleryScreen(
                            state = state,
                            tdlib = vm.tdlib,
                            onNavigateFolder = { vm.navigateToFolder(it) },
                            onOpenLightbox = { file, list -> previewPair = file to list },
                            onDownloadFile = {
                                ensureNotificationPermission()
                                vm.downloadFile(it)
                            },
                            onShareFile = vm::shareFile,
                            onNewFolder = { activeDialog = ActiveDialog.CreateFolder },
                            onUploadClick = { filePicker.launch(arrayOf("image/*", "video/*")) },
                            onReviewBackupFolders = {
                                vm.selectTab(MainTab.SETTINGS)
                                requestDeviceFolderScan()
                            },
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            state = state,
                            onSelectTheme = vm::setThemeMode,
                            onScanDeviceFolders = ::requestDeviceFolderScan,
                            onToggleDeviceFolderApproved = { folder, approved ->
                                if (approved) ensureNotificationPermission()
                                vm.setDeviceFolderApproved(folder, approved)
                            },
                            onBackupApprovedFolders = { onlyBucketId ->
                                ensureNotificationPermission()
                                vm.backupApprovedDeviceFolders(onlyBucketId)
                            },
                            onSaveAutoUpload = ::requestAutoUploadSave,
                            onSyncPhotosNow = vm::syncNewPhotosNow,
                            onCheckUpdates = vm::checkForUpdates,
                            onInstallUpdate = {
                                ensureNotificationPermission()
                                vm.downloadAndInstallUpdate()
                            },
                            onScanQrLink = ::launchQrScanner,
                            onLogout = vm::logout,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = state.transfer != null,
                    enter = slideInVertically(tween(300, easing = TelefilesMotion.SmoothOut)) { it } + fadeIn(tween(240)),
                    exit = slideOutVertically(tween(240, easing = TelefilesMotion.SmoothInOut)) { it } + fadeOut(tween(200)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    state.transfer?.let { transfer -> TransferProgressBanner(transfer = transfer) }
                }
            }
        }
    }

    if (showUploadSheet) {
        UploadActionsSheet(
            onDismiss = { showUploadSheet = false },
            onUploadFiles = {
                if (state.activeTab == MainTab.GALLERY) {
                    filePicker.launch(arrayOf("image/*", "video/*"))
                } else {
                    filePicker.launch(arrayOf("*/*"))
                }
            },
            onUploadFolder = { folderPicker.launch(null) },
            onCreateFolder = { activeDialog = ActiveDialog.CreateFolder },
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            title = "Scan Telegram Login QR",
            subtitle = "Point your camera at a Telegram QR login code to authorize it with your account.",
            onScanned = { scanned ->
                showQrScanner = false
                vm.handleScannedQrAuthorize(scanned)
            },
            onDismiss = { showQrScanner = false },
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
            title = "New Folder",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { activeDialog = null },
            onConfirm = vm::createFolder,
        )

        is ActiveDialog.RenameFolder -> NameInputDialog(
            title = "Rename Folder",
            label = "New folder name",
            initialValue = dlg.folder.name,
            confirmLabel = "Save",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.renameFolder(dlg.folder.id, it) },
        )

        is ActiveDialog.MoveFolder -> MoveItemDialog(
            itemName = dlg.folder.name,
            currentParentId = dlg.folder.parentId,
            excludeFolderId = dlg.folder.id,
            allFolders = state.allFolders,
            onDismiss = { activeDialog = null },
            onConfirm = { vm.moveFolder(dlg.folder.id, it) },
        )

        is ActiveDialog.DeleteFolder -> ConfirmDeleteDialog(
            title = "Delete \"${dlg.folder.name}\"?",
            description = if (dlg.folder.fileCount > 0)
                "This permanently deletes the folder and ${dlg.folder.fileCount} files inside it from your Telegram storage channel."
            else
                "This permanently deletes the empty folder.",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.deleteFolder(dlg.folder) },
        )

        is ActiveDialog.RenameFile -> NameInputDialog(
            title = "Rename File",
            label = "File name",
            initialValue = dlg.file.name,
            confirmLabel = "Save",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.renameFile(dlg.file.id, it) },
        )

        is ActiveDialog.MoveFile -> MoveItemDialog(
            itemName = dlg.file.name,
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
