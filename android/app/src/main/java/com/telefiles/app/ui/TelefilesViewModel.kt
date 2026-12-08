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
import coil.ImageLoader
import com.telefiles.app.data.ApiException
import com.telefiles.app.data.AuthConfigResponse
import com.telefiles.app.data.AutoUploadPrefs
import com.telefiles.app.data.AutoUploadScheduler
import com.telefiles.app.data.AutoUploadSettings
import com.telefiles.app.data.BreadcrumbItem
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.FolderItem
import com.telefiles.app.data.GalleryFolderSummary
import com.telefiles.app.data.StorageStats
import com.telefiles.app.data.TelefilesApi
import com.telefiles.app.data.UserProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthStep { PHONE, CODE, PASSWORD }
enum class LoginMethod { PHONE, QR }
enum class MainTab { FILES, GALLERY }

data class TransferProgress(
    val label: String,
    val fileName: String,
    val progress: Float,
    val isUpload: Boolean,
)

data class TelefilesUiState(
    val checkingAuth: Boolean = false,
    val serverUrl: String = "",
    val serverReachable: Boolean? = null,
    val checkingServer: Boolean = false,
    val authConfig: AuthConfigResponse = AuthConfigResponse(),
    val authMode: String = "telegram",
    val loginMethod: LoginMethod = LoginMethod.PHONE,
    val authStep: AuthStep = AuthStep.PHONE,
    val authLoading: Boolean = false,
    val authError: String? = null,
    val qrId: String? = null,
    val qrUrl: String? = null,
    val qrLoading: Boolean = false,
    val qrStatusText: String = "",
    val pendingLoginToken: String = "",
    val pendingPhone: String = "",
    val pendingIsViaApp: Boolean = true,
    val pendingSandboxHint: String? = null,
    val pendingPasswordHint: String? = null,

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
    val loadingContent: Boolean = false,
    val transfer: TransferProgress? = null,
    val autoUpload: AutoUploadSettings = AutoUploadSettings(),
)

class TelefilesViewModel(application: Application) : AndroidViewModel(application) {
    val api = TelefilesApi(application.applicationContext)
    private val autoUploadPrefs = AutoUploadPrefs(application.applicationContext)

    val imageLoader: ImageLoader = ImageLoader.Builder(application.applicationContext)
        .okHttpClient(api.httpClient)
        .crossfade(180)
        .build()

    private val _state = MutableStateFlow(
        TelefilesUiState(
            serverUrl = api.baseUrl,
            autoUpload = autoUploadPrefs.getSettings(),
        ),
    )
    val state: StateFlow<TelefilesUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _shareEvents = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 4)
    val shareEvents: SharedFlow<Pair<String, String>> = _shareEvents.asSharedFlow()

    private var searchJob: Job? = null
    private var qrPollJob: Job? = null
    private var mediaObserver: ContentObserver? = null

    init {
        bootstrap()
    }

    override fun onCleared() {
        super.onCleared()
        stopQrPolling()
        unregisterForegroundObserver()
    }

    private fun registerForegroundObserver() {
        if (mediaObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (autoUploadPrefs.getSettings().enabled && _state.value.user != null) {
                    AutoUploadScheduler.triggerImmediateSync(getApplication())
                    viewModelScope.launch {
                        delay(3500)
                        _state.update { it.copy(autoUpload = autoUploadPrefs.getSettings()) }
                        refreshAll()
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

    private fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    fun bootstrap() {
        viewModelScope.launch {
            val hasCookie = api.cookieJar.hasSession()
            // Never block launch on a loading screen when the user isn't logged in yet
            _state.update {
                it.copy(
                    checkingAuth = hasCookie,
                    checkingServer = true,
                    authError = null,
                )
            }

            if (hasCookie) {
                val me = withTimeoutOrNull(6000L) {
                    runCatching { api.me() }.getOrNull()
                }
                if (me != null) {
                    _state.update {
                        it.copy(
                            checkingAuth = false,
                            checkingServer = false,
                            serverReachable = true,
                            user = me.user,
                            stats = me.stats,
                            autoUpload = autoUploadPrefs.getSettings(),
                        )
                    }
                    if (autoUploadPrefs.getSettings().enabled) {
                        AutoUploadScheduler.scheduleMediaObserver(getApplication())
                        registerForegroundObserver()
                    }
                    refreshAll()
                    return@launch
                }
                _state.update { it.copy(checkingAuth = false, user = null) }
            }

            // Probe server config in the background while Sign-in screen is already interactive
            val cfgResult = withTimeoutOrNull(6000L) {
                runCatching { api.getAuthConfig() }
            }
            if (cfgResult != null && cfgResult.isSuccess) {
                _state.update {
                    it.copy(
                        checkingServer = false,
                        serverReachable = true,
                        authConfig = cfgResult.getOrThrow(),
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        checkingServer = false,
                        serverReachable = false,
                    )
                }
            }
        }
    }

    fun skipAuthLoading() {
        _state.update { it.copy(checkingAuth = false, serverReachable = false) }
    }

    fun updateServerUrl(url: String) {
        api.setServerUrl(url)
        _state.update {
            it.copy(
                serverUrl = api.baseUrl,
                checkingServer = true,
                serverReachable = null,
                authError = null,
            )
        }
        viewModelScope.launch {
            val res = withTimeoutOrNull(6000L) {
                runCatching { api.getAuthConfig() }
            }
            if (res != null && res.isSuccess) {
                val cfg = res.getOrThrow()
                _state.update {
                    it.copy(
                        checkingServer = false,
                        serverReachable = true,
                        authConfig = cfg,
                        authError = null,
                    )
                }
                emitMessage("Connected to ${api.baseUrl}")
                if (_state.value.loginMethod == LoginMethod.QR) {
                    startQrLogin()
                }
            } else {
                val errMsg = res?.exceptionOrNull()?.message
                    ?: "Timed out connecting to ${api.baseUrl}. Ensure your server is running and both devices are on the same Wi-Fi."
                _state.update {
                    it.copy(
                        checkingServer = false,
                        serverReachable = false,
                        authError = errMsg,
                    )
                }
            }
        }
    }

    fun setAuthMode(mode: String) {
        _state.update { it.copy(authMode = mode, authError = null) }
        if (_state.value.loginMethod == LoginMethod.QR) {
            startQrLogin()
        }
    }

    fun setLoginMethod(method: LoginMethod) {
        _state.update { it.copy(loginMethod = method, authError = null) }
        if (method == LoginMethod.QR) {
            startQrLogin()
        } else {
            stopQrPolling()
        }
    }

    fun stopQrPolling() {
        qrPollJob?.cancel()
        qrPollJob = null
    }

    fun startQrLogin() {
        stopQrPolling()
        val mode = _state.value.authMode
        if (mode == "telegram" && !_state.value.authConfig.telegramConfigured) {
            _state.update {
                it.copy(
                    qrId = null,
                    qrUrl = null,
                    qrLoading = false,
                    qrStatusText = "Save Telegram API credentials above first.",
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(qrLoading = true, authError = null, qrUrl = null, qrId = null) }
            try {
                val started = api.startQrLogin(mode)
                _state.update {
                    it.copy(
                        qrLoading = false,
                        qrId = started.qrId,
                        qrUrl = started.qrUrl,
                        qrStatusText = if (mode == "sandbox") "Ready to simulate Telegram QR scan" else "Scan from Telegram → Settings → Devices → Link Desktop Device",
                    )
                }
                beginQrPolling(started.qrId)
            } catch (e: Exception) {
                _state.update {
                    it.copy(qrLoading = false, authError = e.message ?: "Failed to start QR login")
                }
            }
        }
    }

    private fun beginQrPolling(qrId: String) {
        stopQrPolling()
        qrPollJob = viewModelScope.launch {
            while (true) {
                delay(2000)
                val status = runCatching { api.pollQrStatus(qrId) }.getOrNull() ?: continue
                when (status.status) {
                    "authenticated" -> {
                        val authUser = status.user
                        if (authUser != null) {
                            stopQrPolling()
                            _state.update {
                                it.copy(
                                    authStep = AuthStep.PHONE,
                                    loginMethod = LoginMethod.PHONE,
                                    qrId = null,
                                    qrUrl = null,
                                    user = authUser,
                                    stats = status.stats ?: StorageStats(),
                                    currentFolderId = null,
                                    activeTab = MainTab.FILES,
                                    autoUpload = autoUploadPrefs.getSettings(),
                                )
                            }
                            emitMessage("Signed in as ${authUser.firstName}")
                            refreshAll()
                            return@launch
                        }
                    }
                    "password_required" -> {
                        stopQrPolling()
                        _state.update {
                            it.copy(
                                authStep = AuthStep.PASSWORD,
                                pendingLoginToken = status.loginToken.orEmpty(),
                                pendingPasswordHint = status.passwordHint,
                                qrId = null,
                                qrUrl = null,
                            )
                        }
                        return@launch
                    }
                    "expired" -> {
                        startQrLogin()
                        return@launch
                    }
                    "pending" -> {
                        if (!status.qrUrl.isNullOrBlank()) {
                            _state.update { it.copy(qrUrl = status.qrUrl) }
                        }
                    }
                }
            }
        }
    }

    fun approveSandboxQr() {
        val qrId = _state.value.qrId ?: return
        viewModelScope.launch {
            runCatching { api.approveSandboxQr(qrId) }
                .onSuccess {
                    _state.update { it.copy(qrStatusText = "QR scan confirmed — signing you in...") }
                }
                .onFailure { e ->
                    _state.update { it.copy(authError = e.message ?: "Could not confirm QR") }
                }
        }
    }

    fun resetAuthToPhone() {
        stopQrPolling()
        _state.update { it.copy(authStep = AuthStep.PHONE, authError = null) }
    }

    fun saveTelegramCredentials(apiIdStr: String, apiHash: String) {
        val apiId = apiIdStr.trim().toIntOrNull()
        if (apiId == null || apiId <= 0) {
            _state.update { it.copy(authError = "Enter a valid numeric Telegram API ID.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                api.saveTelegramCredentials(apiId, apiHash)
                val cfg = api.getAuthConfig()
                _state.update { it.copy(authLoading = false, authConfig = cfg) }
                emitMessage("Telegram API credentials saved")
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Failed to save credentials") }
            }
        }
    }

    fun sendCode(phone: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                val res = api.sendCode(phone, _state.value.authMode)
                _state.update {
                    it.copy(
                        authLoading = false,
                        authStep = AuthStep.CODE,
                        pendingLoginToken = res.loginToken,
                        pendingPhone = res.phoneNumber,
                        pendingIsViaApp = res.isCodeViaApp,
                        pendingSandboxHint = res.sandboxHint,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Failed to send code") }
            }
        }
    }

    fun verifyCode(code: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                val res = api.verifyCode(_state.value.pendingLoginToken, code)
                if (res.status == "password_required") {
                    _state.update {
                        it.copy(
                            authLoading = false,
                            authStep = AuthStep.PASSWORD,
                            pendingPasswordHint = res.passwordHint,
                        )
                    }
                } else if (res.user != null) {
                    _state.update {
                        it.copy(
                            authLoading = false,
                            authStep = AuthStep.PHONE,
                            user = res.user,
                            stats = res.stats ?: StorageStats(),
                            currentFolderId = null,
                            activeTab = MainTab.FILES,
                        )
                    }
                    emitMessage("Signed in as ${res.user.firstName}")
                    refreshAll()
                }
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Verification failed") }
            }
        }
    }

    fun verifyPassword(password: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            try {
                val res = api.verifyPassword(_state.value.pendingLoginToken, password)
                if (res.user != null) {
                    _state.update {
                        it.copy(
                            authLoading = false,
                            authStep = AuthStep.PHONE,
                            user = res.user,
                            stats = res.stats ?: StorageStats(),
                            currentFolderId = null,
                            activeTab = MainTab.FILES,
                        )
                    }
                    emitMessage("Signed in as ${res.user.firstName}")
                    refreshAll()
                }
            } catch (e: Exception) {
                _state.update { it.copy(authLoading = false, authError = e.message ?: "Invalid password") }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            stopQrPolling()
            unregisterForegroundObserver()
            AutoUploadScheduler.cancel(getApplication())
            api.logout()
            _state.update {
                TelefilesUiState(
                    checkingAuth = false,
                    serverUrl = api.baseUrl,
                    authConfig = it.authConfig,
                    autoUpload = autoUploadPrefs.getSettings(),
                )
            }
            emitMessage("Signed out")
        }
    }

    fun shareItem(targetType: String, targetId: String, targetName: String) {
        viewModelScope.launch {
            try {
                val share = api.createShareLink(targetType, targetId, expiresInHours = null)
                val url = api.publicShareUrl(share.token)
                _shareEvents.tryEmit(targetName to url)
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not create share link")
            }
        }
    }

    fun configureAutoUpload(enabled: Boolean, targetFolderId: String?, targetFolderName: String) {
        viewModelScope.launch {
            var resolvedId = targetFolderId
            var resolvedName = targetFolderName
            if (enabled && resolvedId == null) {
                val existing = _state.value.allFolders.firstOrNull {
                    it.parentId == null && it.name.equals("Camera Uploads", ignoreCase = true)
                }
                if (existing != null) {
                    resolvedId = existing.id
                    resolvedName = existing.name
                } else {
                    val created = runCatching { api.createFolder("Camera Uploads", null) }.getOrNull()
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
                refreshAll()
            } else {
                AutoUploadScheduler.cancel(getApplication())
                unregisterForegroundObserver()
                emitMessage("Auto-upload paused")
            }
        }
    }

    fun syncNewPhotosNow() {
        if (!autoUploadPrefs.getSettings().enabled) {
            emitMessage("Enable Auto-upload first")
            return
        }
        AutoUploadScheduler.triggerImmediateSync(getApplication())
        emitMessage("Checking for new pictures to upload...")
        viewModelScope.launch {
            delay(3000)
            _state.update { it.copy(autoUpload = autoUploadPrefs.getSettings()) }
            refreshAll()
        }
    }

    fun uploadFolderTree(treeUri: Uri) {
        val currentUser = _state.value.user ?: return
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
                    if (child.isDirectory) {
                        walk(child, relPath + name)
                    } else if (child.isFile) {
                        collected.add(relPath to child)
                    }
                }
            }

            val topName = rootDoc.name?.takeIf { it.isNotBlank() } ?: "Uploaded Folder"
            walk(rootDoc, listOf(topName))

            if (collected.isEmpty()) {
                // Still create the empty folder so user sees it
                runCatching { api.createFolder(topName, baseFolderId) }
                emitMessage("Created empty folder \"$topName\"")
                refreshAll()
                return@launch
            }

            val folderCache = mutableMapOf<String, String>()
            val knownFolders = _state.value.allFolders.toMutableList()

            suspend fun ensurePath(segments: List<String>): String? {
                var parentId = baseFolderId
                var key = baseFolderId ?: "__root__"
                for (seg in segments) {
                    key = "$key/${seg.lowercase()}"
                    val cached = folderCache[key]
                    if (cached != null) {
                        parentId = cached
                        continue
                    }
                    val existing = knownFolders.firstOrNull {
                        it.parentId == parentId && it.name.equals(seg, ignoreCase = true)
                    }
                    if (existing != null) {
                        folderCache[key] = existing.id
                        parentId = existing.id
                        continue
                    }
                    val created = try {
                        api.createFolder(seg, parentId)
                    } catch (_: Exception) {
                        val refreshed = runCatching { api.getFolderTree().folders }.getOrDefault(emptyList())
                        refreshed.firstOrNull {
                            it.parentId == parentId && it.name.equals(seg, ignoreCase = true)
                        }
                    }
                    if (created != null) {
                        knownFolders.add(created)
                        folderCache[key] = created.id
                        parentId = created.id
                    }
                }
                return parentId
            }

            var uploadedCount = 0
            for ((index, pair) in collected.withIndex()) {
                val (relFolders, docFile) = pair
                val fileName = docFile.name ?: "file_${index + 1}"
                _state.update {
                    it.copy(
                        transfer = TransferProgress(
                            label = "Uploading folder (${index + 1}/${collected.size})",
                            fileName = "${relFolders.joinToString("/")}/$fileName",
                            progress = 0.05f,
                            isUpload = true,
                        ),
                    )
                }
                try {
                    val destFolderId = ensurePath(relFolders)
                    val res = api.uploadUri(
                        uri = docFile.uri,
                        folderId = destFolderId,
                        maxFileSizeBytes = currentUser.maxFileSizeBytes,
                        isPremium = currentUser.isPremium,
                        onProgress = { pct ->
                            _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                        },
                    )
                    _state.update { it.copy(stats = res.stats) }
                    uploadedCount += 1
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Failed to upload $fileName")
                }
            }

            _state.update { it.copy(transfer = null) }
            if (uploadedCount > 0) {
                emitMessage("Uploaded \"$topName\" ($uploadedCount files)")
                refreshAll()
            }
        }
    }

    fun selectTab(tab: MainTab) {
        if (_state.value.activeTab == tab) return
        _state.update { it.copy(activeTab = tab, searchQuery = "") }
        refreshCurrentView()
    }

    fun navigateToFolder(folderId: String?, switchToTab: MainTab? = null) {
        _state.update {
            it.copy(
                currentFolderId = folderId,
                activeTab = switchToTab ?: it.activeTab,
                searchQuery = "",
            )
        }
        refreshCurrentView()
    }

    fun updateSearch(query: String) {
        _state.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(220)
            refreshCurrentView()
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            runCatching { api.getFolderTree() }.onSuccess { tree ->
                _state.update { it.copy(allFolders = tree.folders, stats = tree.stats) }
            }
            refreshCurrentViewInternal()
        }
    }

    fun refreshCurrentView() {
        viewModelScope.launch { refreshCurrentViewInternal() }
    }

    private suspend fun refreshCurrentViewInternal() {
        val current = _state.value
        if (current.user == null) return
        _state.update { it.copy(loadingContent = true) }
        try {
            if (current.activeTab == MainTab.FILES) {
                val res = api.getFolderContents(current.currentFolderId, current.searchQuery)
                _state.update {
                    it.copy(
                        loadingContent = false,
                        breadcrumbs = res.breadcrumbs,
                        folders = res.folders,
                        files = res.files,
                        stats = res.stats,
                    )
                }
            } else {
                val res = api.getGallery(current.currentFolderId)
                _state.update {
                    it.copy(
                        loadingContent = false,
                        breadcrumbs = res.breadcrumbs,
                        gallerySubfolders = res.subfolders,
                        galleryMedia = res.media,
                        allFolders = res.allFolders,
                    )
                }
            }
        } catch (e: ApiException) {
            if (e.statusCode == 401) {
                api.cookieJar.clearSession()
                _state.update { it.copy(loadingContent = false, user = null) }
                emitMessage("Session expired. Sign in again.")
            } else {
                _state.update { it.copy(loadingContent = false) }
                emitMessage(e.message)
            }
        } catch (e: Exception) {
            _state.update { it.copy(loadingContent = false) }
            emitMessage(e.message ?: "Failed to load folder")
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            try {
                api.createFolder(name, _state.value.currentFolderId)
                emitMessage("Folder \"$name\" created")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not create folder")
            }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            try {
                api.renameFolder(folderId, newName)
                emitMessage("Renamed to \"$newName\"")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Rename failed")
            }
        }
    }

    fun moveFolder(folderId: String, targetParentId: String?) {
        viewModelScope.launch {
            try {
                api.moveFolder(folderId, targetParentId)
                emitMessage("Folder moved")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Move failed")
            }
        }
    }

    fun deleteFolder(folder: FolderItem) {
        viewModelScope.launch {
            try {
                api.deleteFolder(folder.id)
                if (_state.value.currentFolderId == folder.id) {
                    _state.update { it.copy(currentFolderId = folder.parentId) }
                }
                emitMessage("Deleted \"${folder.name}\"")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Delete failed")
            }
        }
    }

    fun renameFile(fileId: String, newName: String) {
        viewModelScope.launch {
            try {
                api.renameFile(fileId, newName)
                emitMessage("Renamed to \"$newName\"")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Rename failed")
            }
        }
    }

    fun moveFile(fileId: String, targetFolderId: String?) {
        viewModelScope.launch {
            try {
                api.moveFile(fileId, targetFolderId)
                emitMessage("File moved")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Move failed")
            }
        }
    }

    fun deleteFile(file: FileItem) {
        viewModelScope.launch {
            try {
                api.deleteFile(file.id)
                emitMessage("Deleted \"${file.name}\"")
                refreshAll()
            } catch (e: Exception) {
                emitMessage(e.message ?: "Delete failed")
            }
        }
    }

    fun uploadFiles(uris: List<Uri>) {
        val currentUser = _state.value.user ?: return
        if (uris.isEmpty()) return
        val targetFolderId = _state.value.currentFolderId

        viewModelScope.launch {
            var uploadedCount = 0
            for ((index, uri) in uris.withIndex()) {
                val meta = api.queryUriMeta(uri)
                _state.update {
                    it.copy(
                        transfer = TransferProgress(
                            label = "Uploading ${index + 1} of ${uris.size}",
                            fileName = meta.name,
                            progress = 0.05f,
                            isUpload = true,
                        ),
                    )
                }
                try {
                    val res = api.uploadUri(
                        uri = uri,
                        folderId = targetFolderId,
                        maxFileSizeBytes = currentUser.maxFileSizeBytes,
                        isPremium = currentUser.isPremium,
                        onProgress = { pct ->
                            _state.update { s ->
                                s.copy(transfer = s.transfer?.copy(progress = pct))
                            }
                        },
                    )
                    _state.update { it.copy(stats = res.stats) }
                    uploadedCount += 1
                } catch (e: Exception) {
                    emitMessage(e.message ?: "Failed to upload ${meta.name}")
                }
            }
            _state.update { it.copy(transfer = null) }
            if (uploadedCount > 0) {
                emitMessage(
                    if (uploadedCount == 1) "File uploaded successfully"
                    else "Uploaded $uploadedCount files",
                )
                refreshAll()
            }
        }
    }

    fun downloadFile(file: FileItem) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    transfer = TransferProgress(
                        label = "Downloading to device",
                        fileName = file.name,
                        progress = 0.05f,
                        isUpload = false,
                    ),
                )
            }
            try {
                val savedPath = api.downloadToDevice(file) { pct ->
                    _state.update { s -> s.copy(transfer = s.transfer?.copy(progress = pct)) }
                }
                _state.update { it.copy(transfer = null) }
                emitMessage("Saved to $savedPath")
            } catch (e: Exception) {
                _state.update { it.copy(transfer = null) }
                emitMessage(e.message ?: "Download failed")
            }
        }
    }
}
