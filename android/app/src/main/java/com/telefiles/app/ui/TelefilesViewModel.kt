package com.telefiles.app.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.telefiles.app.data.AppUpdater
import com.telefiles.app.data.AutoUploadPrefs
import com.telefiles.app.data.AutoUploadScheduler
import com.telefiles.app.data.AutoUploadSettings
import com.telefiles.app.data.BreadcrumbItem
import com.telefiles.app.data.CloudIndexManifest
import com.telefiles.app.data.DeviceBackupScanner
import com.telefiles.app.data.DeviceDeleteOutcome
import com.telefiles.app.data.DeviceFolderBackupStatus
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.GalleryFolderSummary
import com.telefiles.app.data.StorageStats
import com.telefiles.app.data.StoredFileRecord
import com.telefiles.app.data.TdAuthState
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.TelegramApiCreds
import com.telefiles.app.data.TelegramLimits
import com.telefiles.app.data.TransferNotificationHelper
import com.telefiles.app.data.UpdateReleaseInfo
import com.telefiles.app.data.UserProfile
import com.telefiles.app.data.resolveEffectiveTimestampMs
import com.telefiles.app.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab { FILES, GALLERY, SETTINGS }

data class TransferProgress(
    val label: String,
    val fileName: String,
    val progress: Float,
    val isUpload: Boolean,
)

data class ShareFileEvent(
    val uri: Uri,
    val mimeType: String,
    val fileName: String,
)

data class TelefilesUiState(
    val creds: TelegramApiCreds? = null,
    val authState: TdAuthState = TdAuthState.Idle,
    val authLoading: Boolean = false,
    val authError: String? = null,

    val user: UserProfile? = null,
    val stats: StorageStats = StorageStats(),
    val activeTab: MainTab = MainTab.FILES,
    val currentFolderId: String? = null,
    val breadcrumbs: List<BreadcrumbItem> = listOf(BreadcrumbItem(null, "My Drive")),
    val allFolders: List<FolderItem> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val files: List<FileItem> = emptyList(),
    val gallerySubfolders: List<GalleryFolderSummary> = emptyList(),
    val galleryMedia: List<FileItem> = emptyList(),
    val searchQuery: String = "",
    val syncing: Boolean = false,
    val transfer: TransferProgress? = null,
    val autoUpload: AutoUploadSettings = AutoUploadSettings(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,

    // Device Picture Backup Scanner state
    val deviceFolders: List<DeviceFolderBackupStatus> = emptyList(),
    val scanningDeviceFolders: Boolean = false,
    val hasScannedDeviceFolders: Boolean = false,

    // In-app updater state
    val checkingUpdate: Boolean = false,
    val updateInfo: UpdateReleaseInfo? = null,
    val updateError: String? = null,
    val updateDownloadProgress: Float? = null,
)

class TelefilesViewModel(application: Application) : AndroidViewModel(application) {
    val tdlib = TdLibManager.getInstance(application.applicationContext)
    private val autoUploadPrefs = AutoUploadPrefs(application.applicationContext)
    private val uiPrefs = application.applicationContext.getSharedPreferences("telefiles_ui_prefs", Context.MODE_PRIVATE)
    private val updater = AppUpdater(application.applicationContext)

    private val _state = MutableStateFlow(
        TelefilesUiState(
            creds = tdlib.getSavedCredentials(),
            autoUpload = autoUploadPrefs.getSettings(),
            themeMode = ThemeMode.fromKey(uiPrefs.getString("theme_mode", ThemeMode.SYSTEM.key)),
        ),
    )
    val state: StateFlow<TelefilesUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _shareFileEvents = MutableSharedFlow<ShareFileEvent>(extraBufferCapacity = 4)
    val shareFileEvents: SharedFlow<ShareFileEvent> = _shareFileEvents.asSharedFlow()

    private val _deviceDeleteIntents = MutableSharedFlow<IntentSender>(extraBufferCapacity = 4)
    val deviceDeleteIntents: SharedFlow<IntentSender> = _deviceDeleteIntents.asSharedFlow()

    private var mediaObserver: ContentObserver? = null

    init {
        TransferNotificationHelper.ensureChannels(application.applicationContext)
        tdlib.startIfConfigured()

        viewModelScope.launch {
            tdlib.authState.collect { auth ->
                _state.update { it.copy(authState = auth, authLoading = false) }
            }
        }

        viewModelScope.launch {
            combine(tdlib.userProfile, tdlib.manifest) { user, manifest -> user to manifest }
                .collect { (user, manifest) ->
                    applyManifestAndUser(user, manifest)
                    if (user != null) {
                        if (autoUploadPrefs.hasActiveBackup()) {
                            AutoUploadScheduler.scheduleMediaObserver(getApplication())
                            registerForegroundObserver()
                        }
                        if (hasPhotoReadPermission()) {
                            scanDeviceFolders(silent = true)
                        }
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        unregisterForegroundObserver()
    }

    private fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    private fun applyManifestAndUser(user: UserProfile?, manifest: CloudIndexManifest) {
        val current = _state.value
        val folderId = current.currentFolderId
        val q = current.searchQuery.trim().lowercase()

        val allFolders = manifest.folders
            .sortedBy { it.name.lowercase() }
            .map { tdlib.enrichFolder(it, manifest) }

        val visibleFolders = (
            if (q.isNotEmpty()) manifest.folders.filter { it.name.lowercase().contains(q) }
            else manifest.folders.filter { it.parentId == folderId }
        ).sortedBy { it.name.lowercase() }.map { tdlib.enrichFolder(it, manifest) }

        val visibleFiles = (
            if (q.isNotEmpty()) manifest.files.filter { it.name.lowercase().contains(q) }
            else manifest.files.filter { it.folderId == folderId }
        ).map { toFileItem(it) }
            .sortedWith(
                compareByDescending<FileItem> { it.effectiveTimestampMs }
                    .thenByDescending { it.name.lowercase() },
            )

        val gallerySubfolders = manifest.folders
            .filter { it.parentId == folderId }
            .sortedBy { it.name.lowercase() }
            .map { folder ->
                val enriched = tdlib.enrichFolder(folder, manifest)
                val subIds = tdlib.getDescendantFolderIds(folder.id, manifest.folders)
                val previews = manifest.files
                    .filter { it.folderId != null && it.folderId in subIds && (it.mediaKind == "image" || it.mediaKind == "video") }
                    .map { toFileItem(it) }
                    .sortedWith(
                        compareByDescending<FileItem> { it.effectiveTimestampMs }
                            .thenByDescending { it.name.lowercase() },
                    )
                    .take(4)
                GalleryFolderSummary(
                    id = enriched.id,
                    name = enriched.name,
                    parentId = enriched.parentId,
                    fileCount = enriched.fileCount,
                    subfolderCount = enriched.subfolderCount,
                    mediaCount = enriched.mediaCount,
                    totalBytes = enriched.totalBytes,
                    previewFiles = previews,
                )
            }

        val galleryMedia = manifest.files
            .filter { it.folderId == folderId && (it.mediaKind == "image" || it.mediaKind == "video") }
            .map { toFileItem(it) }
            .sortedWith(
                compareByDescending<FileItem> { it.effectiveTimestampMs }
                    .thenByDescending { it.name.lowercase() },
            )

        val stats = StorageStats(
            totalFiles = manifest.files.size,
            totalFolders = manifest.folders.size,
            totalBytes = manifest.files.sumOf { it.size },
            imageCount = manifest.files.count { it.mediaKind == "image" },
            videoCount = manifest.files.count { it.mediaKind == "video" },
        )

        _state.update {
            it.copy(
                user = user,
                stats = stats,
                breadcrumbs = tdlib.buildBreadcrumbs(folderId, manifest.folders),
                allFolders = allFolders,
                folders = visibleFolders,
                files = visibleFiles,
                gallerySubfolders = gallerySubfolders,
                galleryMedia = galleryMedia,
                autoUpload = autoUploadPrefs.getSettings(),
            )
        }
    }

    private fun toFileItem(rec: StoredFileRecord): FileItem = FileItem(
        id = rec.id,
        folderId = rec.folderId,
        name = rec.name,
        mimeType = rec.mimeType,
        size = rec.size,
        mediaKind = rec.mediaKind,
        width = rec.width,
        height = rec.height,
        telegramMessageId = rec.telegramMessageId,
        createdAt = rec.createdAt,
        updatedAt = rec.updatedAt,
        takenAt = rec.takenAt,
        effectiveTimestampMs = resolveEffectiveTimestampMs(rec.takenAt, rec.name, rec.createdAt),
    )

    private fun hasPhotoReadPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(getApplication(), perm) == PackageManager.PERMISSION_GRANTED
    }

    // --- Telegram Direct Auth ---
    fun saveTelegramCredentials(apiIdStr: String, apiHash: String) {
        val apiId = apiIdStr.trim().toIntOrNull()
        if (apiId == null || apiId <= 0) {
            _state.update { it.copy(authError = "Enter a valid numeric Telegram API ID.") }
            return
        }
        try {
            val saved = tdlib.saveCredentials(apiId, apiHash)
            _state.update { it.copy(creds = saved, authError = null) }
            tdlib.ensureClientStarted(saved)
            emitMessage("Telegram API credentials saved")
        } catch (e: Exception) {
            _state.update { it.copy(authError = e.message ?: "Invalid Telegram API credentials") }
        }
    }

    fun sendPhoneNumber(phone: String) {
        val creds = tdlib.getSavedCredentials()
        if (creds == null) {
            _state.update { it.copy(authError = "Save your Telegram API ID & Hash first.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                tdlib.waitUntilReadyForPhone(creds)
                tdlib.sendPhoneNumber(phone)
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Failed to send verification code") }
            }
        }
    }

    fun submitAuthCode(code: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                tdlib.submitAuthCode(code)
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Invalid verification code") }
            }
        }
    }

    fun submitAuthPassword(password: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                tdlib.submitAuthPassword(password)
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Incorrect cloud password") }
            }
        }
    }

    fun handleScannedQrAuthorize(scannedText: String) {
        viewModelScope.launch {
            try {
                tdlib.confirmQrLink(scannedText)
                emitMessage("Device authorized via Telegram QR!")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not authorize Telegram QR code")
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            unregisterForegroundObserver()
            AutoUploadScheduler.cancel(getApplication())
            tdlib.logout()
            _state.update { it.copy(currentFolderId = null, searchQuery = "", user = null, activeTab = MainTab.FILES) }
            emitMessage("Signed out from Telegram")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        uiPrefs.edit().putString("theme_mode", mode.key).apply()
        _state.update { it.copy(themeMode = mode) }
    }

    fun toggleLightDark(currentlyDark: Boolean) {
        setThemeMode(if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
    }

    // --- Navigation & Sync ---
    fun selectTab(tab: MainTab) {
        _state.update { it.copy(activeTab = tab, searchQuery = "") }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
    }

    fun navigateToFolder(folderId: String?, switchToTab: MainTab? = null) {
        _state.update {
            it.copy(
                currentFolderId = folderId,
                activeTab = switchToTab ?: it.activeTab,
                searchQuery = "",
            )
        }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
    }

    fun navigateUp(): Boolean {
        val current = _state.value
        if (current.searchQuery.isNotEmpty()) {
            updateSearch("")
            return true
        }
        if (current.currentFolderId != null) {
            val crumbs = current.breadcrumbs
            val parentId = if (crumbs.size >= 2) crumbs[crumbs.lastIndex - 1].id else null
            navigateToFolder(parentId)
            return true
        }
        if (current.activeTab != MainTab.FILES) {
            selectTab(MainTab.FILES)
            return true
        }
        return false
    }

    fun updateSearch(query: String) {
        _state.update { it.copy(searchQuery = query) }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
    }

    fun syncFromTelegram() {
        viewModelScope.launch {
            _state.update { it.copy(syncing = true) }
            try {
                tdlib.loadCloudIndex()
                emitMessage("Synced with Telegram Cloud")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Sync failed")
            } finally {
                _state.update { it.copy(syncing = false) }
            }
        }
    }

    // --- Folder & File CRUD ---
    fun createFolder(name: String) {
        viewModelScope.launch {
            try {
                tdlib.createFolder(name, _state.value.currentFolderId)
                emitMessage("Folder \"$name\" created")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not create folder")
            }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            try {
                tdlib.renameFolder(folderId, newName)
                emitMessage("Renamed to \"$newName\"")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Rename failed")
            }
        }
    }

    fun moveFolder(folderId: String, targetParentId: String?) {
        viewModelScope.launch {
            try {
                tdlib.moveFolder(folderId, targetParentId)
                emitMessage("Folder moved")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Move failed")
            }
        }
    }

    fun deleteFolder(folder: FolderItem) {
        viewModelScope.launch {
            try {
                tdlib.deleteFolder(folder.id)
                if (_state.value.currentFolderId == folder.id) {
                    _state.update { it.copy(currentFolderId = folder.parentId) }
                }
                emitMessage("Deleted \"${folder.name}\"")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Delete failed")
            }
        }
    }

    fun renameFile(fileId: String, newName: String) {
        viewModelScope.launch {
            try {
                tdlib.renameFile(fileId, newName)
                emitMessage("Renamed to \"$newName\"")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Rename failed")
            }
        }
    }

    fun moveFile(fileId: String, targetFolderId: String?) {
        viewModelScope.launch {
            try {
                tdlib.moveFile(fileId, targetFolderId)
                emitMessage("File moved")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Move failed")
            }
        }
    }

    fun deleteFile(file: FileItem, alsoDeleteFromDevice: Boolean) {
        viewModelScope.launch {
            try {
                tdlib.deleteFileFromCloud(file.id)
                if (alsoDeleteFromDevice) {
                    when (val outcome = tdlib.deleteDeviceCopyForFile(file)) {
                        is DeviceDeleteOutcome.DeletedDirectly -> {
                            emitMessage("Deleted \"${file.name}\" from Telegram and device")
                        }
                        is DeviceDeleteOutcome.NeedsSystemConfirmation -> {
                            emitMessage("Deleted from Telegram — confirm device removal")
                            _deviceDeleteIntents.tryEmit(outcome.intentSender)
                        }
                        DeviceDeleteOutcome.NothingOnDevice -> {
                            emitMessage("Deleted \"${file.name}\" from Telegram (no local copy on device)")
                        }
                    }
                } else {
                    emitMessage("Deleted \"${file.name}\" from Telegram Cloud")
                }
            } catch (e: Exception) {
                emitMessage(e.message ?: "Delete failed")
            }
        }
    }

    // --- Uploads with Live Notification Bar Progress ---
    fun uploadFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val targetFolderId = _state.value.currentFolderId
        val appCtx = getApplication<Application>()

        viewModelScope.launch {
            var uploaded = 0
            for ((idx, uri) in uris.withIndex()) {
                val meta = tdlib.queryUriMeta(uri)
                val title = "Uploading ${idx + 1} of ${uris.size}"
                _state.update {
                    it.copy(transfer = TransferProgress(title, meta.name, 0.04f, isUpload = true))
                }
                TransferNotificationHelper.showProgress(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                    title = title,
                    subtitle = meta.name,
                    progress = 0.04f,
                    isUpload = true,
                    force = true,
                )
                try {
                    tdlib.uploadUri(
                        uri = uri,
                        folderId = targetFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                            TransferNotificationHelper.showProgress(
                                context = appCtx,
                                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                                title = title,
                                subtitle = meta.name,
                                progress = pct,
                                isUpload = true,
                            )
                        },
                    )
                    uploaded++
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Upload failed for ${meta.name}")
                }
            }
            if (uploaded > 0) {
                runCatching { tdlib.flushCloudIndex() }
                val doneMsg = if (uploaded == 1) "Uploaded 1 file to Telegram Cloud" else "Uploaded $uploaded files to Telegram Cloud"
                emitMessage(doneMsg)
                TransferNotificationHelper.showComplete(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                    title = "Upload complete",
                    message = doneMsg,
                    isUpload = true,
                )
            } else {
                TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_UPLOAD_ID)
            }
            _state.update { it.copy(transfer = null) }
        }
    }

    fun uploadFolderTree(treeUri: Uri) {
        val appCtx = getApplication<Application>()
        val rootDoc = DocumentFile.fromTreeUri(appCtx, treeUri)
        if (rootDoc == null || !rootDoc.exists()) {
            emitMessage("Could not access selected folder")
            return
        }
        val baseFolderId = _state.value.currentFolderId
        viewModelScope.launch {
            val collected = mutableListOf<Pair<List<String>, DocumentFile>>()
            fun walk(dir: DocumentFile, relPath: List<String>) {
                for (child in dir.listFiles()) {
                    val name = child.name ?: continue
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) walk(child, relPath + name)
                    else if (child.isFile) collected.add(relPath to child)
                }
            }

            val topName = rootDoc.name?.takeIf { it.isNotBlank() } ?: "Uploaded Folder"
            walk(rootDoc, listOf(topName))

            if (collected.isEmpty()) {
                runCatching { tdlib.createFolder(topName, baseFolderId) }
                emitMessage("Created empty folder \"$topName\"")
                return@launch
            }

            var uploaded = 0
            for ((idx, pair) in collected.withIndex()) {
                val (relFolders, docFile) = pair
                val fileName = docFile.name ?: "file_${idx + 1}"
                val title = "Uploading folder (${idx + 1}/${collected.size})"
                val subtitle = "${relFolders.joinToString("/")}/$fileName"
                _state.update {
                    it.copy(transfer = TransferProgress(title, subtitle, 0.04f, isUpload = true))
                }
                TransferNotificationHelper.showProgress(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                    title = title,
                    subtitle = subtitle,
                    progress = 0.04f,
                    isUpload = true,
                    force = true,
                )
                try {
                    val destFolderId = tdlib.ensureFolderPath(baseFolderId, relFolders)
                    tdlib.uploadUri(
                        uri = docFile.uri,
                        folderId = destFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                            TransferNotificationHelper.showProgress(
                                context = appCtx,
                                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                                title = title,
                                subtitle = subtitle,
                                progress = pct,
                                isUpload = true,
                            )
                        },
                    )
                    uploaded++
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Failed to upload $fileName")
                }
            }

            if (uploaded > 0) {
                runCatching { tdlib.flushCloudIndex() }
                val doneMsg = "Uploaded \"$topName\" ($uploaded files)"
                emitMessage(doneMsg)
                TransferNotificationHelper.showComplete(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                    title = "Folder upload complete",
                    message = doneMsg,
                    isUpload = true,
                )
            } else {
                TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_UPLOAD_ID)
            }
            _state.update { it.copy(transfer = null) }
        }
    }

    // --- Downloads with Live Notification Bar Progress ---
    fun downloadFile(file: FileItem) {
        val appCtx = getApplication<Application>()
        viewModelScope.launch {
            val title = "Downloading from Telegram"
            _state.update {
                it.copy(transfer = TransferProgress(title, file.name, 0.04f, isUpload = false))
            }
            TransferNotificationHelper.showProgress(
                context = appCtx,
                notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                title = title,
                subtitle = file.name,
                progress = 0.04f,
                isUpload = false,
                force = true,
            )
            try {
                val saved = tdlib.saveToDeviceDownloads(file) { pct ->
                    _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                    TransferNotificationHelper.showProgress(
                        context = appCtx,
                        notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                        title = title,
                        subtitle = file.name,
                        progress = pct,
                        isUpload = false,
                    )
                }
                emitMessage("Saved to $saved")
                TransferNotificationHelper.showComplete(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                    title = "Download complete",
                    message = "Saved ${file.name} to $saved",
                    isUpload = false,
                )
            } catch (e: Exception) {
                val errMsg = e.message ?: "Download failed"
                emitMessage(errMsg)
                TransferNotificationHelper.showComplete(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                    title = "Download failed",
                    message = errMsg,
                    isUpload = false,
                    isError = true,
                )
            } finally {
                _state.update { it.copy(transfer = null) }
            }
        }
    }

    fun shareFile(file: FileItem) {
        val appCtx = getApplication<Application>()
        viewModelScope.launch {
            _state.update {
                it.copy(transfer = TransferProgress("Preparing file to share", file.name, 0.08f, isUpload = false))
            }
            TransferNotificationHelper.showProgress(
                context = appCtx,
                notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                title = "Preparing share",
                subtitle = file.name,
                progress = 0.08f,
                isUpload = false,
                force = true,
            )
            try {
                val shareUri = tdlib.prepareShareUri(file) { pct ->
                    _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                    TransferNotificationHelper.showProgress(
                        context = appCtx,
                        notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                        title = "Preparing share",
                        subtitle = file.name,
                        progress = pct,
                        isUpload = false,
                    )
                }
                TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_DOWNLOAD_ID)
                _shareFileEvents.tryEmit(ShareFileEvent(shareUri, file.mimeType, file.name))
            } catch (e: Exception) {
                TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_DOWNLOAD_ID)
                emitMessage(e.message ?: "Could not prepare file for sharing")
            } finally {
                _state.update { it.copy(transfer = null) }
            }
        }
    }

    // --- Auto-Upload New Pictures & Approved Device Folder Backup ---
    fun scanDeviceFolders(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _state.update { it.copy(scanningDeviceFolders = true) }
            try {
                val maxBytes = tdlib.userProfile.value?.maxFileSizeBytes ?: TelegramLimits.STANDARD_MAX_BYTES
                val scanned = DeviceBackupScanner.scanPictureFolders(
                    context = getApplication(),
                    manifest = tdlib.manifest.value,
                    prefs = autoUploadPrefs,
                    maxFileSizeBytes = maxBytes,
                )
                _state.update {
                    it.copy(
                        deviceFolders = scanned,
                        scanningDeviceFolders = false,
                        hasScannedDeviceFolders = true,
                        autoUpload = autoUploadPrefs.getSettings(),
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(scanningDeviceFolders = false) }
                if (!silent) emitMessage(e.message ?: "Could not scan device picture folders")
            }
        }
    }

    fun setDeviceFolderApproved(folder: DeviceFolderBackupStatus, approved: Boolean) {
        autoUploadPrefs.setBucketApproved(folder.bucketId, approved)
        _state.update { s ->
            s.copy(
                autoUpload = autoUploadPrefs.getSettings(),
                deviceFolders = s.deviceFolders.map {
                    if (it.bucketId == folder.bucketId) it.copy(approved = approved) else it
                },
            )
        }
        if (autoUploadPrefs.hasActiveBackup()) {
            AutoUploadScheduler.scheduleMediaObserver(getApplication())
            registerForegroundObserver()
        } else {
            AutoUploadScheduler.cancel(getApplication())
            unregisterForegroundObserver()
        }
        if (approved) {
            emitMessage("Approved \"${folder.folderName}\" for backup with exact folder name")
        } else {
            emitMessage("Removed \"${folder.folderName}\" from folder backup")
        }
    }

    fun backupApprovedDeviceFolders(onlyBucketId: String? = null) {
        val appCtx = getApplication<Application>()
        viewModelScope.launch {
            val maxBytes = tdlib.userProfile.value?.maxFileSizeBytes ?: TelegramLimits.STANDARD_MAX_BYTES
            val freshFolders = DeviceBackupScanner.scanPictureFolders(
                context = appCtx,
                manifest = tdlib.manifest.value,
                prefs = autoUploadPrefs,
                maxFileSizeBytes = maxBytes,
            )
            val targetFolders = freshFolders.filter { folder ->
                folder.unbackedUpPhotos > 0 &&
                    if (onlyBucketId != null) folder.bucketId == onlyBucketId else folder.approved
            }
            if (targetFolders.isEmpty()) {
                emitMessage("All approved folders are already backed up!")
                _state.update { it.copy(deviceFolders = freshFolders, hasScannedDeviceFolders = true) }
                return@launch
            }

            val queue = targetFolders.flatMap { folder ->
                folder.pendingItems.map { item -> folder.folderName to item }
            }

            var uploaded = 0
            for ((idx, pair) in queue.withIndex()) {
                val (exactFolderName, photo) = pair
                val title = "Backing up $exactFolderName (${idx + 1}/${queue.size})"
                _state.update {
                    it.copy(transfer = TransferProgress(title, photo.displayName, 0.04f, isUpload = true))
                }
                TransferNotificationHelper.showProgress(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                    title = title,
                    subtitle = photo.displayName,
                    progress = 0.04f,
                    isUpload = true,
                    force = true,
                )
                try {
                    val destFolderId = tdlib.ensureFolderPath(null, listOf(exactFolderName))
                    tdlib.uploadUri(
                        uri = photo.uri,
                        folderId = destFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                            TransferNotificationHelper.showProgress(
                                context = appCtx,
                                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                                title = title,
                                subtitle = photo.displayName,
                                progress = pct,
                                isUpload = true,
                            )
                        },
                    )
                    autoUploadPrefs.markUploaded(photo.mediaId)
                    uploaded++
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Failed to back up ${photo.displayName}")
                }
            }

            if (uploaded > 0) {
                runCatching { tdlib.flushCloudIndex() }
                val folderSummary = if (targetFolders.size == 1) "\"${targetFolders.first().folderName}\"" else "${targetFolders.size} folders"
                val doneMsg = "Backed up $uploaded picture${if (uploaded == 1) "" else "s"} to $folderSummary"
                emitMessage(doneMsg)
                TransferNotificationHelper.showComplete(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_UPLOAD_ID,
                    title = "Folder backup complete",
                    message = doneMsg,
                    isUpload = true,
                )
            } else {
                TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_UPLOAD_ID)
            }
            _state.update { it.copy(transfer = null) }
            scanDeviceFolders(silent = true)
        }
    }

    private fun registerForegroundObserver() {
        if (mediaObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (tdlib.userProfile.value != null) {
                    if (autoUploadPrefs.hasActiveBackup()) {
                        AutoUploadScheduler.triggerImmediateSync(getApplication())
                    }
                    viewModelScope.launch {
                        delay(3000)
                        if (hasPhotoReadPermission()) scanDeviceFolders(silent = true)
                    }
                }
            }
        }
        runCatching {
            getApplication<Application>().contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            mediaObserver = observer
        }
    }

    private fun unregisterForegroundObserver() {
        mediaObserver?.let { obs ->
            runCatching { getApplication<Application>().contentResolver.unregisterContentObserver(obs) }
        }
        mediaObserver = null
    }

    fun configureAutoUpload(enabled: Boolean, targetFolderId: String?, targetFolderName: String) {
        viewModelScope.launch {
            var resolvedId = targetFolderId
            var resolvedName = targetFolderName
            if (enabled && resolvedId == null) {
                val existing = tdlib.manifest.value.folders.firstOrNull {
                    it.parentId == null && it.name.equals("Camera Uploads", ignoreCase = true)
                }
                if (existing != null) {
                    resolvedId = existing.id
                    resolvedName = existing.name
                } else {
                    val created = runCatching { tdlib.createFolder("Camera Uploads", null) }.getOrNull()
                    if (created != null) {
                        resolvedId = created.id
                        resolvedName = created.name
                    }
                }
            }
            autoUploadPrefs.setEnabled(enabled, resolvedId, resolvedName)
            _state.update { it.copy(autoUpload = autoUploadPrefs.getSettings()) }

            if (enabled) {
                AutoUploadScheduler.scheduleMediaObserver(getApplication())
                registerForegroundObserver()
                emitMessage("Auto-upload enabled → $resolvedName")
            } else {
                AutoUploadScheduler.cancel(getApplication())
                unregisterForegroundObserver()
                emitMessage("Auto-upload paused")
            }
        }
    }

    fun syncNewPhotosNow() {
        if (!autoUploadPrefs.getSettings().enabled) {
            emitMessage("Enable Auto-Upload first")
            return
        }
        AutoUploadScheduler.triggerImmediateSync(getApplication())
        emitMessage("Checking for new pictures to back up...")
        viewModelScope.launch {
            delay(3000)
            _state.update { it.copy(autoUpload = autoUploadPrefs.getSettings()) }
        }
    }

    // --- In-App Update Checker (Public GitHub Releases — Zero Token Needed!) ---
    fun checkForUpdates() {
        viewModelScope.launch {
            _state.update { it.copy(checkingUpdate = true, updateError = null) }
            try {
                val info = updater.checkForUpdates()
                _state.update { it.copy(checkingUpdate = false, updateInfo = info) }
            } catch (e: Exception) {
                _state.update { it.copy(checkingUpdate = false, updateError = e.message ?: "Update check failed") }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _state.value.updateInfo ?: return
        viewModelScope.launch {
            _state.update { it.copy(updateDownloadProgress = 0.04f, updateError = null) }
            try {
                val apkFile = updater.downloadApk(info) { pct ->
                    _state.update { it.copy(updateDownloadProgress = pct) }
                }
                _state.update { it.copy(updateDownloadProgress = null) }
                val started = updater.launchApkInstaller(apkFile)
                if (!started) {
                    emitMessage("Allow 'Install unknown apps' for Telefiles, then tap Install again.")
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(updateDownloadProgress = null, updateError = e.message ?: "APK download failed")
                }
            }
        }
    }
}
