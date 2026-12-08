package com.telefiles.app.ui

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.telefiles.app.data.AppUpdater
import com.telefiles.app.data.AutoUploadPrefs
import com.telefiles.app.data.AutoUploadScheduler
import com.telefiles.app.data.AutoUploadSettings
import com.telefiles.app.data.BreadcrumbItem
import com.telefiles.app.data.CloudIndexManifest
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.GalleryFolderSummary
import com.telefiles.app.data.StorageStats
import com.telefiles.app.data.TdAuthState
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.TelegramApiCreds
import com.telefiles.app.data.UpdateReleaseInfo
import com.telefiles.app.data.UserProfile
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

enum class MainTab { FILES, GALLERY }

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

    // In-app updater state
    val githubToken: String = "",
    val checkingUpdate: Boolean = false,
    val updateInfo: UpdateReleaseInfo? = null,
    val updateError: String? = null,
    val updateDownloadProgress: Float? = null,
)

class TelefilesViewModel(application: Application) : AndroidViewModel(application) {
    val tdlib = TdLibManager.getInstance(application.applicationContext)
    private val autoUploadPrefs = AutoUploadPrefs(application.applicationContext)
    private val updater = AppUpdater(application.applicationContext)

    private val _state = MutableStateFlow(
        TelefilesUiState(
            creds = tdlib.getSavedCredentials(),
            autoUpload = autoUploadPrefs.getSettings(),
            githubToken = updater.getSavedToken(),
        ),
    )
    val state: StateFlow<TelefilesUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _shareFileEvents = MutableSharedFlow<ShareFileEvent>(extraBufferCapacity = 4)
    val shareFileEvents: SharedFlow<ShareFileEvent> = _shareFileEvents.asSharedFlow()

    private var mediaObserver: ContentObserver? = null

    init {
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
                    if (user != null && autoUploadPrefs.getSettings().enabled) {
                        AutoUploadScheduler.scheduleMediaObserver(getApplication())
                        registerForegroundObserver()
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
        ).sortedByDescending { it.createdAt }.map { toFileItem(it) }

        val gallerySubfolders = manifest.folders
            .filter { it.parentId == folderId }
            .sortedBy { it.name.lowercase() }
            .map { folder ->
                val enriched = tdlib.enrichFolder(folder, manifest)
                val subIds = tdlib.getDescendantFolderIds(folder.id, manifest.folders)
                val previews = manifest.files
                    .filter { it.folderId != null && it.folderId in subIds && (it.mediaKind == "image" || it.mediaKind == "video") }
                    .sortedByDescending { it.createdAt }
                    .take(4)
                    .map { toFileItem(it) }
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
            .sortedByDescending { it.createdAt }
            .map { toFileItem(it) }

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

    private fun toFileItem(rec: com.telefiles.app.data.StoredFileRecord): FileItem = FileItem(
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
    )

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

    // Unauthenticated Mobile scans PC's telefiles://pair?apiId=...&apiHash=...&phone=... QR!
    fun handleScannedPairQrOnLogin(scannedText: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                val uri = Uri.parse(scannedText.trim())
                if (uri.scheme != "telefiles" || uri.host != "pair") {
                    throw IllegalArgumentException("Scan the 'Link Mobile via QR Code' shown on your logged-in Telefiles PC.")
                }
                val apiId = uri.getQueryParameter("apiId")?.toIntOrNull()
                    ?: throw IllegalArgumentException("QR code missing Telegram API ID.")
                val apiHash = uri.getQueryParameter("apiHash")?.takeIf { it.length >= 16 }
                    ?: throw IllegalArgumentException("QR code missing Telegram API Hash.")
                val phone = uri.getQueryParameter("phone")?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("QR code missing phone number.")

                val saved = tdlib.saveCredentials(apiId, apiHash)
                _state.update { it.copy(creds = saved) }
                tdlib.waitUntilReadyForPhone(saved)

                if (tdlib.authState.value is TdAuthState.WaitPhoneNumber) {
                    tdlib.sendPhoneNumber(phone)
                    emitMessage("Code sent! Enter the 5-digit code shown on your PC.")
                }
                _state.update { it.copy(authLoading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Could not parse PC QR code") }
            }
        }
    }

    // Logged-in Mobile scans unauthenticated PC's tg://login?token=... QR -> authorizes PC!
    fun handleScannedPcLoginQr(scannedText: String) {
        viewModelScope.launch {
            try {
                tdlib.confirmPcQrLogin(scannedText)
                emitMessage("PC signed in successfully!")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not authorize PC QR code")
            }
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

    fun logout() {
        viewModelScope.launch {
            unregisterForegroundObserver()
            AutoUploadScheduler.cancel(getApplication())
            tdlib.logout()
            _state.update { it.copy(currentFolderId = null, searchQuery = "", user = null) }
            emitMessage("Signed out from Telegram")
        }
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

    fun deleteFile(file: FileItem) {
        viewModelScope.launch {
            try {
                tdlib.deleteFile(file.id)
                emitMessage("Deleted \"${file.name}\"")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Delete failed")
            }
        }
    }

    // --- Uploads (Multiple Files + Whole Folder Tree) ---
    fun uploadFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val targetFolderId = _state.value.currentFolderId
        viewModelScope.launch {
            var uploaded = 0
            for ((idx, uri) in uris.withIndex()) {
                val meta = tdlib.queryUriMeta(uri)
                _state.update {
                    it.copy(
                        transfer = TransferProgress(
                            label = "Uploading ${idx + 1} of ${uris.size}",
                            fileName = meta.name,
                            progress = 0.05f,
                            isUpload = true,
                        ),
                    )
                }
                try {
                    tdlib.uploadUri(
                        uri = uri,
                        folderId = targetFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                        },
                    )
                    uploaded++
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Upload failed for ${meta.name}")
                }
            }
            if (uploaded > 0) {
                runCatching { tdlib.flushCloudIndex() }
                emitMessage(if (uploaded == 1) "Uploaded to Telegram Cloud" else "Uploaded $uploaded files to Telegram Cloud")
            }
            _state.update { it.copy(transfer = null) }
        }
    }

    fun uploadFolderTree(treeUri: Uri) {
        val rootDoc = DocumentFile.fromTreeUri(getApplication(), treeUri)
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
                _state.update {
                    it.copy(
                        transfer = TransferProgress(
                            label = "Uploading folder (${idx + 1}/${collected.size})",
                            fileName = "${relFolders.joinToString("/")}/$fileName",
                            progress = 0.05f,
                            isUpload = true,
                        ),
                    )
                }
                try {
                    val destFolderId = tdlib.ensureFolderPath(baseFolderId, relFolders)
                    tdlib.uploadUri(
                        uri = docFile.uri,
                        folderId = destFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                        },
                    )
                    uploaded++
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Failed to upload $fileName")
                }
            }

            if (uploaded > 0) {
                runCatching { tdlib.flushCloudIndex() }
                emitMessage("Uploaded \"$topName\" ($uploaded files)")
            }
            _state.update { it.copy(transfer = null) }
        }
    }

    // --- Downloads & Native File Sharing ---
    fun downloadFile(file: FileItem) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    transfer = TransferProgress(
                        label = "Downloading from Telegram",
                        fileName = file.name,
                        progress = 0.05f,
                        isUpload = false,
                    ),
                )
            }
            try {
                val saved = tdlib.saveToDeviceDownloads(file) { pct ->
                    _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                }
                emitMessage("Saved to $saved")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Download failed")
            } finally {
                _state.update { it.copy(transfer = null) }
            }
        }
    }

    fun shareFile(file: FileItem) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    transfer = TransferProgress(
                        label = "Preparing file to share",
                        fileName = file.name,
                        progress = 0.1f,
                        isUpload = false,
                    ),
                )
            }
            try {
                val shareUri = tdlib.prepareShareUri(file) { pct ->
                    _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                }
                _shareFileEvents.tryEmit(ShareFileEvent(shareUri, file.mimeType, file.name))
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not prepare file for sharing")
            } finally {
                _state.update { it.copy(transfer = null) }
            }
        }
    }

    // --- Auto-Upload New Pictures ---
    private fun registerForegroundObserver() {
        if (mediaObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (autoUploadPrefs.getSettings().enabled && tdlib.userProfile.value != null) {
                    AutoUploadScheduler.triggerImmediateSync(getApplication())
                    viewModelScope.launch {
                        delay(3500)
                        _state.update { it.copy(autoUpload = autoUploadPrefs.getSettings()) }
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

    // --- In-App Update Checker ---
    fun saveGithubToken(token: String) {
        updater.saveToken(token)
        _state.update { it.copy(githubToken = updater.getSavedToken(), updateError = null) }
        emitMessage(if (token.isBlank()) "GitHub token cleared" else "GitHub token saved")
    }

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
            _state.update { it.copy(updateDownloadProgress = 0.05f, updateError = null) }
            try {
                val apkFile = updater.downloadApk(info) { pct ->
                    _state.update { it.copy(updateDownloadProgress = pct) }
                }
                _state.update { it.copy(updateDownloadProgress = null) }
                val started = updater.launchApkInstaller(apkFile)
                if (!started) {
                    emitMessage("Enable 'Install unknown apps' for Telefiles, then tap Install again.")
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(updateDownloadProgress = null, updateError = e.message ?: "APK download failed")
                }
            }
        }
    }
}
