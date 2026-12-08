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
import com.telefiles.app.data.FileCategoryFilter
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.GalleryFolderSummary
import com.telefiles.app.data.SecurityPrefs
import com.telefiles.app.data.StorageStats
import com.telefiles.app.data.StoredFileRecord
import com.telefiles.app.data.StoredFolderRecord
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

data class ShareMultipleFilesEvent(
    val uris: List<Uri>,
    val mimeType: String,
    val title: String,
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
    val fileCategoryFilter: FileCategoryFilter = FileCategoryFilter.ALL,
    val categoryCounts: Map<FileCategoryFilter, Int> = emptyMap(),
    val syncing: Boolean = false,
    val transfer: TransferProgress? = null,
    val autoUpload: AutoUploadSettings = AutoUploadSettings(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,

    // Multi-select state (works for both photos/files and folders)
    val selectedFolderIds: Set<String> = emptySet(),
    val selectedFileIds: Set<String> = emptySet(),

    // Biometric lock & Hidden folders vault
    val biometricAppLockEnabled: Boolean = false,
    val appLocked: Boolean = false,
    val hiddenUnlocked: Boolean = false,
    val viewingHiddenFolder: Boolean = false,
    val hiddenFolderCount: Int = 0,
    val hiddenFolders: List<FolderItem> = emptyList(),

    // Device Picture Backup Scanner state
    val deviceFolders: List<DeviceFolderBackupStatus> = emptyList(),
    val scanningDeviceFolders: Boolean = false,
    val hasScannedDeviceFolders: Boolean = false,

    // In-app updater state
    val checkingUpdate: Boolean = false,
    val updateInfo: UpdateReleaseInfo? = null,
    val updateError: String? = null,
    val updateDownloadProgress: Float? = null,
) {
    val isSelectionMode: Boolean get() = selectedFolderIds.isNotEmpty() || selectedFileIds.isNotEmpty()
    val selectedTotalCount: Int get() = selectedFolderIds.size + selectedFileIds.size
}

class TelefilesViewModel(application: Application) : AndroidViewModel(application) {
    val tdlib = TdLibManager.getInstance(application.applicationContext)
    private val autoUploadPrefs = AutoUploadPrefs(application.applicationContext)
    private val securityPrefs = SecurityPrefs(application.applicationContext)
    private val uiPrefs = application.applicationContext.getSharedPreferences("telefiles_ui_prefs", Context.MODE_PRIVATE)
    private val updater = AppUpdater(application.applicationContext)

    private val initialLockEnabled = securityPrefs.isBiometricAppLockEnabled()

    private val _state = MutableStateFlow(
        TelefilesUiState(
            creds = tdlib.getSavedCredentials(),
            autoUpload = autoUploadPrefs.getSettings(),
            themeMode = ThemeMode.fromKey(uiPrefs.getString("theme_mode", ThemeMode.SYSTEM.key)),
            biometricAppLockEnabled = initialLockEnabled,
            appLocked = initialLockEnabled,
        ),
    )
    val state: StateFlow<TelefilesUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _shareFileEvents = MutableSharedFlow<ShareFileEvent>(extraBufferCapacity = 4)
    val shareFileEvents: SharedFlow<ShareFileEvent> = _shareFileEvents.asSharedFlow()

    private val _shareMultipleEvents = MutableSharedFlow<ShareMultipleFilesEvent>(extraBufferCapacity = 4)
    val shareMultipleEvents: SharedFlow<ShareMultipleFilesEvent> = _shareMultipleEvents.asSharedFlow()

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
        val hiddenSubtreeIds = tdlib.getHiddenFolderSubtreeIds(manifest.folders)
        val hiddenUnlocked = current.hiddenUnlocked

        // If hidden vault was locked while browsing inside a hidden folder, step safely back to root
        val folderId = if (!hiddenUnlocked && current.currentFolderId != null && current.currentFolderId in hiddenSubtreeIds) {
            null
        } else {
            current.currentFolderId
        }

        // Hidden means HIDDEN:
        // - In normal Files, Gallery, Search, Category Filters, and Stats, hidden folders & files NEVER appear
        //   (even if hiddenUnlocked == true).
        // - Only when the user opens a hidden folder from Settings -> Hidden folders (inHiddenContext == true)
        //   do we show that hidden folder's files, photos, and nested subfolders.
        val inHiddenContext = hiddenUnlocked && folderId != null && folderId in hiddenSubtreeIds

        val q = current.searchQuery.trim().lowercase()
        val category = current.fileCategoryFilter

        val nonHiddenFolders = manifest.folders.filterNot { it.id in hiddenSubtreeIds }
        val nonHiddenFiles = manifest.files.filterNot { it.folderId != null && it.folderId in hiddenSubtreeIds }

        val activeSubtreeIds = if (inHiddenContext) {
            tdlib.getDescendantFolderIds(folderId!!, manifest.folders)
        } else {
            emptySet()
        }
        val activeFolders = if (inHiddenContext) {
            manifest.folders.filter { it.id in activeSubtreeIds }
        } else {
            nonHiddenFolders
        }
        val activeFiles = if (inHiddenContext) {
            manifest.files.filter { it.folderId != null && it.folderId in activeSubtreeIds }
        } else {
            nonHiddenFiles
        }

        val folderNameById = manifest.folders.associate { it.id to it.name }

        val allFolders = (if (inHiddenContext) manifest.folders else nonHiddenFolders)
            .sortedBy { it.name.lowercase() }
            .map { tdlib.enrichFolder(it, manifest) }

        val hiddenFoldersList = manifest.folders
            .filter { it.isHidden }
            .sortedBy { it.name.lowercase() }
            .map { tdlib.enrichFolder(it, manifest) }

        // Scope files for category counting & category filtering:
        // At root -> all non-hidden files; inside a folder -> files in this folder + its subfolders
        val scopedFilesForCategories = if (folderId == null) {
            activeFiles
        } else {
            val subIds = tdlib.getDescendantFolderIds(folderId, activeFolders)
            activeFiles.filter { it.folderId != null && it.folderId in subIds }
        }
        val categoryCounts = buildMap {
            put(FileCategoryFilter.ALL, scopedFilesForCategories.size)
            for (cat in FileCategoryFilter.entries) {
                if (cat != FileCategoryFilter.ALL) {
                    put(cat, scopedFilesForCategories.count { it.mediaKind == cat.key })
                }
            }
        }

        val visibleFolders = when {
            category != FileCategoryFilter.ALL -> emptyList()
            q.isNotEmpty() -> activeFolders.filter { it.id != folderId && it.name.lowercase().contains(q) }
            else -> activeFolders.filter { it.parentId == folderId }
        }.sortedBy { it.name.lowercase() }
            .map { tdlib.enrichFolder(it, manifest) }

        val showFolderHint = q.isNotEmpty() || category != FileCategoryFilter.ALL
        val visibleFiles = when {
            category != FileCategoryFilter.ALL -> scopedFilesForCategories.filter { rec ->
                rec.mediaKind == category.key && (q.isEmpty() || rec.name.lowercase().contains(q))
            }
            q.isNotEmpty() -> activeFiles.filter { it.name.lowercase().contains(q) }
            else -> activeFiles.filter { it.folderId == folderId }
        }.map { rec ->
            val hint = if (showFolderHint) rec.folderId?.let { folderNameById[it] } ?: "My Drive" else null
            toFileItem(rec, folderNameHint = hint)
        }.sortedWith(
            compareByDescending<FileItem> { it.effectiveTimestampMs }
                .thenByDescending { it.name.lowercase() },
        )

        val gallerySubfolders = activeFolders
            .filter { it.parentId == folderId }
            .sortedBy { it.name.lowercase() }
            .map { folder ->
                val enriched = tdlib.enrichFolder(folder, manifest)
                val subIds = tdlib.getDescendantFolderIds(folder.id, activeFolders)
                val previews = activeFiles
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
                    isHidden = enriched.isHidden,
                )
            }

        val galleryMedia = activeFiles
            .filter { it.folderId == folderId && (it.mediaKind == "image" || it.mediaKind == "video") }
            .map { toFileItem(it) }
            .sortedWith(
                compareByDescending<FileItem> { it.effectiveTimestampMs }
                    .thenByDescending { it.name.lowercase() },
            )

        // Stats always reflect visible (non-hidden) storage so hidden files are never exposed
        val stats = StorageStats(
            totalFiles = nonHiddenFiles.size,
            totalFolders = nonHiddenFolders.size,
            totalBytes = nonHiddenFiles.sumOf { it.size },
            imageCount = nonHiddenFiles.count { it.mediaKind == "image" },
            videoCount = nonHiddenFiles.count { it.mediaKind == "video" },
        )

        val rawBreadcrumbs = tdlib.buildBreadcrumbs(folderId, manifest.folders)
        val breadcrumbs = if (inHiddenContext) {
            listOf(BreadcrumbItem(null, "Hidden folders")) +
                rawBreadcrumbs.filter { it.id != null && it.id in hiddenSubtreeIds }
        } else {
            rawBreadcrumbs
        }

        // Drop any stale IDs from selection if items were deleted or hidden
        val validFolderIds = (visibleFolders.map { it.id } + gallerySubfolders.map { it.id }).toSet()
        val validFileIds = (visibleFiles.map { it.id } + galleryMedia.map { it.id }).toSet()

        _state.update {
            it.copy(
                user = user,
                currentFolderId = folderId,
                viewingHiddenFolder = inHiddenContext,
                stats = stats,
                breadcrumbs = breadcrumbs,
                allFolders = allFolders,
                folders = visibleFolders,
                files = visibleFiles,
                gallerySubfolders = gallerySubfolders,
                galleryMedia = galleryMedia,
                categoryCounts = categoryCounts,
                hiddenFolderCount = hiddenFoldersList.size,
                hiddenFolders = hiddenFoldersList,
                selectedFolderIds = it.selectedFolderIds.intersect(validFolderIds),
                selectedFileIds = it.selectedFileIds.intersect(validFileIds),
                autoUpload = autoUploadPrefs.getSettings(),
            )
        }
    }

    private fun toFileItem(rec: StoredFileRecord, folderNameHint: String? = null): FileItem = FileItem(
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
        folderNameHint = folderNameHint,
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

    // --- Biometric Lock & Hidden Folders Vault ---
    fun setBiometricAppLock(enabled: Boolean) {
        securityPrefs.setBiometricAppLockEnabled(enabled)
        _state.update {
            it.copy(
                biometricAppLockEnabled = enabled,
                appLocked = if (!enabled) false else it.appLocked,
            )
        }
        emitMessage(if (enabled) "Biometric app lock enabled" else "Biometric app lock disabled")
    }

    fun unlockApp() {
        _state.update { it.copy(appLocked = false) }
    }

    fun onAppBackgrounded() {
        val current = _state.value
        val shouldLockApp = current.biometricAppLockEnabled && current.user != null
        val shouldLockHidden = current.hiddenUnlocked
        if (shouldLockApp || shouldLockHidden) {
            _state.update {
                it.copy(
                    appLocked = if (shouldLockApp) true else it.appLocked,
                    hiddenUnlocked = false,
                    selectedFolderIds = emptySet(),
                    selectedFileIds = emptySet(),
                )
            }
            if (shouldLockHidden) {
                applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
            }
        }
    }

    fun unlockHiddenFolders() {
        _state.update { it.copy(hiddenUnlocked = true) }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
        emitMessage("Hidden folders unlocked")
    }

    fun lockHiddenFolders() {
        _state.update {
            it.copy(
                hiddenUnlocked = false,
                selectedFolderIds = emptySet(),
                selectedFileIds = emptySet(),
            )
        }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
        emitMessage("Hidden folders locked")
    }

    fun setFolderHidden(folder: FolderItem, hidden: Boolean) {
        viewModelScope.launch {
            try {
                tdlib.setFoldersHidden(setOf(folder.id), hidden)
                emitMessage(
                    if (hidden) "\"${folder.name}\" hidden · open in Settings → Hidden folders"
                    else "\"${folder.name}\" is now visible in Files",
                )
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not update folder visibility")
            }
        }
    }

    // --- Category Filter & Multi-Select ---
    fun setFileCategoryFilter(filter: FileCategoryFilter) {
        _state.update {
            it.copy(
                fileCategoryFilter = filter,
                selectedFolderIds = emptySet(),
                selectedFileIds = emptySet(),
            )
        }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
    }

    fun toggleSelectFolder(folderId: String) {
        _state.update { s ->
            val next = if (folderId in s.selectedFolderIds) s.selectedFolderIds - folderId else s.selectedFolderIds + folderId
            s.copy(selectedFolderIds = next)
        }
    }

    fun toggleSelectFile(fileId: String) {
        _state.update { s ->
            val next = if (fileId in s.selectedFileIds) s.selectedFileIds - fileId else s.selectedFileIds + fileId
            s.copy(selectedFileIds = next)
        }
    }

    fun selectAllVisible() {
        _state.update { s ->
            when (s.activeTab) {
                MainTab.FILES -> s.copy(
                    selectedFolderIds = s.folders.map { it.id }.toSet(),
                    selectedFileIds = s.files.map { it.id }.toSet(),
                )
                MainTab.GALLERY -> s.copy(
                    selectedFolderIds = s.gallerySubfolders.map { it.id }.toSet(),
                    selectedFileIds = s.galleryMedia.map { it.id }.toSet(),
                )
                MainTab.SETTINGS -> s
            }
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedFolderIds = emptySet(), selectedFileIds = emptySet()) }
    }

    fun moveSelectedItems(targetFolderId: String?) {
        val folderIds = _state.value.selectedFolderIds
        val fileIds = _state.value.selectedFileIds
        if (folderIds.isEmpty() && fileIds.isEmpty()) return
        viewModelScope.launch {
            try {
                tdlib.moveItemsBatch(folderIds, fileIds, targetFolderId)
                clearSelection()
                val total = folderIds.size + fileIds.size
                emitMessage("Moved ${if (total == 1) "1 item" else "$total items"}")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Move failed")
            }
        }
    }

    fun setSelectedFoldersHidden(hidden: Boolean) {
        val folderIds = _state.value.selectedFolderIds
        if (folderIds.isEmpty()) return
        viewModelScope.launch {
            try {
                tdlib.setFoldersHidden(folderIds, hidden)
                clearSelection()
                emitMessage(
                    if (hidden) "Hidden ${if (folderIds.size == 1) "1 folder" else "${folderIds.size} folders"} · open in Settings"
                    else "Unhidden ${if (folderIds.size == 1) "1 folder" else "${folderIds.size} folders"}",
                )
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not update hidden state")
            }
        }
    }

    fun downloadSelectedFiles() {
        val selectedIds = _state.value.selectedFileIds
        if (selectedIds.isEmpty()) return
        val targets = (_state.value.files + _state.value.galleryMedia)
            .distinctBy { it.id }
            .filter { it.id in selectedIds }
        if (targets.isEmpty()) return
        val appCtx = getApplication<Application>()
        clearSelection()

        viewModelScope.launch {
            var savedCount = 0
            for ((idx, file) in targets.withIndex()) {
                val title = "Downloading ${idx + 1} of ${targets.size}"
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
                    tdlib.saveToDeviceDownloads(file) { pct ->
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
                    savedCount++
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Download failed for ${file.name}")
                }
            }
            if (savedCount > 0) {
                val msg = "Saved ${if (savedCount == 1) "1 file" else "$savedCount files"} to Downloads/Telefiles"
                emitMessage(msg)
                TransferNotificationHelper.showComplete(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                    title = "Download complete",
                    message = msg,
                    isUpload = false,
                )
            } else {
                TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_DOWNLOAD_ID)
            }
            _state.update { it.copy(transfer = null) }
        }
    }

    fun shareSelectedFiles() {
        val selectedIds = _state.value.selectedFileIds
        if (selectedIds.isEmpty()) return
        val targets = (_state.value.files + _state.value.galleryMedia)
            .distinctBy { it.id }
            .filter { it.id in selectedIds }
        if (targets.isEmpty()) return
        if (targets.size == 1) {
            clearSelection()
            shareFile(targets.first())
            return
        }
        val appCtx = getApplication<Application>()
        clearSelection()

        viewModelScope.launch {
            val uris = mutableListOf<Uri>()
            for ((idx, file) in targets.withIndex()) {
                val title = "Preparing share (${idx + 1}/${targets.size})"
                _state.update {
                    it.copy(transfer = TransferProgress(title, file.name, 0.06f, isUpload = false))
                }
                TransferNotificationHelper.showProgress(
                    context = appCtx,
                    notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_ID,
                    title = title,
                    subtitle = file.name,
                    progress = 0.06f,
                    isUpload = false,
                    force = true,
                )
                runCatching {
                    val uri = tdlib.prepareShareUri(file) { pct ->
                        _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                    }
                    uris.add(uri)
                }
            }
            TransferNotificationHelper.cancel(appCtx, TransferNotificationHelper.NOTIF_DOWNLOAD_ID)
            _state.update { it.copy(transfer = null) }
            if (uris.isNotEmpty()) {
                val allImages = targets.all { it.mediaKind == "image" }
                val allVideos = targets.all { it.mediaKind == "video" }
                val mime = when {
                    allImages -> "image/*"
                    allVideos -> "video/*"
                    else -> "*/*"
                }
                _shareMultipleEvents.tryEmit(ShareMultipleFilesEvent(uris, mime, "Share ${uris.size} files"))
            } else {
                emitMessage("Could not prepare selected files for sharing")
            }
        }
    }

    fun deleteSelectedItems(alsoDeleteFromDevice: Boolean) {
        val folderIds = _state.value.selectedFolderIds
        val fileIds = _state.value.selectedFileIds
        if (folderIds.isEmpty() && fileIds.isEmpty()) return
        val total = folderIds.size + fileIds.size
        clearSelection()

        viewModelScope.launch {
            try {
                val deletedRecords = tdlib.deleteItemsBatch(folderIds, fileIds)
                if (alsoDeleteFromDevice && deletedRecords.isNotEmpty()) {
                    val deletedItems = deletedRecords.map { toFileItem(it) }
                    when (val outcome = tdlib.deleteDeviceCopiesForFiles(deletedItems)) {
                        is DeviceDeleteOutcome.DeletedDirectly -> {
                            emitMessage("Deleted $total items from Telegram and device")
                        }
                        is DeviceDeleteOutcome.NeedsSystemConfirmation -> {
                            emitMessage("Deleted from Telegram · confirm device removal")
                            _deviceDeleteIntents.tryEmit(outcome.intentSender)
                        }
                        DeviceDeleteOutcome.NothingOnDevice -> {
                            emitMessage("Deleted $total items from Telegram")
                        }
                    }
                } else {
                    emitMessage("Deleted ${if (total == 1) "1 item" else "$total items"} from Telegram")
                }
            } catch (e: Exception) {
                emitMessage(e.message ?: "Delete failed")
            }
        }
    }

    // --- Navigation & Sync ---
    fun selectTab(tab: MainTab) {
        _state.update { s ->
            val clearHiddenFolder = s.viewingHiddenFolder && (tab == MainTab.SETTINGS || tab == s.activeTab)
            s.copy(
                activeTab = tab,
                currentFolderId = if (clearHiddenFolder) null else s.currentFolderId,
                searchQuery = "",
                selectedFolderIds = emptySet(),
                selectedFileIds = emptySet(),
            )
        }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
    }

    fun navigateToFolder(folderId: String?, switchToTab: MainTab? = null) {
        val current = _state.value
        val returningToHiddenVault = folderId == null && current.viewingHiddenFolder && switchToTab == null
        _state.update {
            it.copy(
                currentFolderId = folderId,
                activeTab = when {
                    switchToTab != null -> switchToTab
                    returningToHiddenVault -> MainTab.SETTINGS
                    else -> it.activeTab
                },
                searchQuery = "",
                fileCategoryFilter = FileCategoryFilter.ALL,
                selectedFolderIds = emptySet(),
                selectedFileIds = emptySet(),
            )
        }
        applyManifestAndUser(tdlib.userProfile.value, tdlib.manifest.value)
    }

    fun navigateUp(): Boolean {
        val current = _state.value
        if (current.isSelectionMode) {
            clearSelection()
            return true
        }
        if (current.searchQuery.isNotEmpty()) {
            updateSearch("")
            return true
        }
        if (current.fileCategoryFilter != FileCategoryFilter.ALL) {
            setFileCategoryFilter(FileCategoryFilter.ALL)
            return true
        }
        if (current.currentFolderId != null) {
            val crumbs = current.breadcrumbs
            val parentId = if (crumbs.size >= 2) crumbs[crumbs.lastIndex - 1].id else null
            if (current.viewingHiddenFolder && parentId == null) {
                navigateToFolder(null, switchToTab = MainTab.SETTINGS)
            } else {
                navigateToFolder(parentId)
            }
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
