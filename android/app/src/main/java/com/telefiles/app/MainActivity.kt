package com.telefiles.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.telefiles.app.ui.DriveScreen
import com.telefiles.app.ui.GalleryScreen
import com.telefiles.app.ui.MainTab
import com.telefiles.app.ui.MoveItemDialog
import com.telefiles.app.ui.NameInputDialog
import com.telefiles.app.ui.PreviewDialog
import com.telefiles.app.ui.QrScannerDialog
import com.telefiles.app.ui.SettingsDialog
import com.telefiles.app.ui.TelefilesViewModel
import com.telefiles.app.ui.TransferProgressBanner
import com.telefiles.app.ui.theme.Slate50
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesTheme

private enum class QrScanPurpose { LOGIN_FROM_PC, AUTHORIZE_PC }

private sealed interface ActiveDialog {
    data object CreateFolder : ActiveDialog
    data object Settings : ActiveDialog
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
        setContent {
            TelefilesTheme {
                TelefilesApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelefilesApp(vm: TelefilesViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeDialog by remember { mutableStateOf<ActiveDialog?>(null) }
    var previewPair by remember { mutableStateOf<Pair<FileItem, List<FileItem>>?>(null) }
    var activeQrScan by remember { mutableStateOf<QrScanPurpose?>(null) }
    var pendingQrPurpose by remember { mutableStateOf<QrScanPurpose?>(null) }
    var pendingAutoUploadConfig by remember { mutableStateOf<Triple<Boolean, String?, String>?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) vm.uploadFiles(uris)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) vm.uploadFolderTree(treeUri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val purpose = pendingQrPurpose
        pendingQrPurpose = null
        if (granted && purpose != null) {
            activeQrScan = purpose
        }
    }

    val photoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingAutoUploadConfig
        pendingAutoUploadConfig = null
        if (granted && pending != null) {
            vm.configureAutoUpload(pending.first, pending.second, pending.third)
        } else if (!granted) {
            vm.configureAutoUpload(false, null, "Camera Uploads")
        }
    }

    fun launchQrScanner(purpose: QrScanPurpose) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            activeQrScan = purpose
        } else {
            pendingQrPurpose = purpose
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
            vm.configureAutoUpload(true, folderId, folderName)
        } else {
            pendingAutoUploadConfig = Triple(true, folderId, folderName)
            photoPermissionLauncher.launch(permission)
        }
    }

    LaunchedEffect(Unit) {
        vm.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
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
        Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
            Box(modifier = Modifier.padding(padding)) {
                AuthScreen(
                    state = state,
                    onSaveCredentials = vm::saveTelegramCredentials,
                    onScanQrFromPc = { launchQrScanner(QrScanPurpose.LOGIN_FROM_PC) },
                    onSendPhone = vm::sendPhoneNumber,
                    onSubmitCode = vm::submitAuthCode,
                    onSubmitPassword = vm::submitAuthPassword,
                    onOpenSettings = { activeDialog = ActiveDialog.Settings },
                )
            }
        }
    } else {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Telefiles", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                            Text(
                                text = "${user.firstName} · ${user.storageChannelTitle}",
                                fontSize = 11.sp,
                                color = Slate500,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { launchQrScanner(QrScanPurpose.AUTHORIZE_PC) }) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan PC QR to sign in on PC", tint = TelefilesBlue)
                        }
                        IconButton(onClick = vm::syncFromTelegram) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Sync from Telegram", tint = Slate500)
                        }
                        IconButton(onClick = { activeDialog = ActiveDialog.Settings }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings & Updates", tint = Slate500)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Slate50) {
                    NavigationBarItem(
                        selected = state.activeTab == MainTab.FILES,
                        onClick = { vm.selectTab(MainTab.FILES) },
                        icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                        label = { Text("All Files") },
                    )
                    NavigationBarItem(
                        selected = state.activeTab == MainTab.GALLERY,
                        onClick = { vm.selectTab(MainTab.GALLERY) },
                        icon = { Icon(Icons.Rounded.Collections, contentDescription = null) },
                        label = { Text("Folder Gallery") },
                    )
                }
            },
            floatingActionButton = {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SmallFloatingActionButton(
                        onClick = { activeDialog = ActiveDialog.CreateFolder },
                        containerColor = Color.White,
                        contentColor = Slate900,
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New folder")
                    }
                    SmallFloatingActionButton(
                        onClick = { folderPicker.launch(null) },
                        containerColor = Color.White,
                        contentColor = TelefilesBlue,
                    ) {
                        Icon(Icons.Rounded.DriveFolderUpload, contentDescription = "Upload folder")
                    }
                    FloatingActionButton(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        containerColor = TelefilesBlue,
                        contentColor = Color.White,
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = "Upload files")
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
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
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
                            onDownloadFile = vm::downloadFile,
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
                            onDownloadFile = vm::downloadFile,
                            onShareFile = vm::shareFile,
                            onNewFolder = { activeDialog = ActiveDialog.CreateFolder },
                            onUploadClick = { filePicker.launch(arrayOf("image/*", "video/*")) },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = state.transfer != null,
                    enter = slideInVertically(tween(220)) { it } + fadeIn(tween(180)),
                    exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(140)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    state.transfer?.let { transfer -> TransferProgressBanner(transfer = transfer) }
                }
            }
        }
    }

    // In-App Camera QR Code Scanner (Bidirectional PC <-> Mobile!)
    activeQrScan?.let { purpose ->
        QrScannerDialog(
            title = if (purpose == QrScanPurpose.LOGIN_FROM_PC) "Scan QR from PC" else "Scan PC Login QR",
            subtitle = if (purpose == QrScanPurpose.LOGIN_FROM_PC)
                "Open Telefiles on PC → Link Mobile via QR Code and point camera at the QR."
            else
                "Point camera at the Telegram Login QR shown on Telefiles PC to sign in on PC.",
            onScanned = { scanned ->
                activeQrScan = null
                if (purpose == QrScanPurpose.LOGIN_FROM_PC) {
                    vm.handleScannedPairQrOnLogin(scanned)
                } else {
                    vm.handleScannedPcLoginQr(scanned)
                }
            },
            onDismiss = { activeQrScan = null },
        )
    }

    previewPair?.let { (file, list) ->
        PreviewDialog(
            file = file,
            items = list,
            tdlib = vm.tdlib,
            onSelect = { previewPair = it to list },
            onDownload = vm::downloadFile,
            onShare = vm::shareFile,
            onDismiss = { previewPair = null },
        )
    }

    when (val dlg = activeDialog) {
        ActiveDialog.Settings -> SettingsDialog(
            state = state,
            onDismiss = { activeDialog = null },
            onScanPcQr = { launchQrScanner(QrScanPurpose.AUTHORIZE_PC) },
            onSaveAutoUpload = ::requestAutoUploadSave,
            onSyncPhotosNow = vm::syncNewPhotosNow,
            onSaveGithubToken = vm::saveGithubToken,
            onCheckUpdates = vm::checkForUpdates,
            onInstallUpdate = vm::downloadAndInstallUpdate,
            onLogout = vm::logout,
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

        is ActiveDialog.DeleteFile -> ConfirmDeleteDialog(
            title = "Delete \"${dlg.file.name}\"?",
            description = "This permanently removes the file from Telefiles and deletes its message from Telegram.",
            onDismiss = { activeDialog = null },
            onConfirm = { vm.deleteFile(dlg.file) },
        )

        null -> Unit
    }
}
