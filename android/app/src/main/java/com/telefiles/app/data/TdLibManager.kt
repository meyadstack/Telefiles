package com.telefiles.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.telefiles.app.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface TdAuthState {
    data object Idle : TdAuthState
    data object Initializing : TdAuthState
    data object WaitPhoneNumber : TdAuthState
    data class WaitCode(val phoneHint: String = "") : TdAuthState
    data class WaitPassword(val passwordHint: String? = null) : TdAuthState
    data class WaitOtherDeviceQr(val link: String) : TdAuthState
    data object Ready : TdAuthState
}

class TdLibException(override val message: String, val code: Int = 0) : Exception(message)

sealed interface DeviceDeleteOutcome {
    data class DeletedDirectly(val count: Int) : DeviceDeleteOutcome
    data class NeedsSystemConfirmation(val intentSender: IntentSender, val count: Int) : DeviceDeleteOutcome
    data object NothingOnDevice : DeviceDeleteOutcome
}

class TdLibManager private constructor(private val appContext: Context) {

    companion object {
        private const val PREFS_NAME = "telefiles_tdlib_prefs"
        private const val LOCAL_URIS_PREFS = "telefiles_local_file_uris"
        private const val KEY_API_ID = "tg_api_id"
        private const val KEY_API_HASH = "tg_api_hash"
        private const val KEY_CHANNEL_ID = "tg_storage_channel_id"
        private const val KEY_INDEX_MSG_ID = "tg_index_tdlib_msg_id"
        private const val STORAGE_CHANNEL_TITLE = "Telefiles Cloud"
        private const val INDEX_FILENAME = "telefiles-index.json"
        private const val INDEX_CAPTION = "#telefiles_index_v2"
        private const val MANIFEST_CACHE_FILE = "telefiles_manifest_cache.json"
        private const val THUMBS_DIR_NAME = "thumbs_v2"

        @Volatile
        private var INSTANCE: TdLibManager? = null

        fun getInstance(context: Context): TdLibManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: TdLibManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val localUriPrefs = appContext.getSharedPreferences(LOCAL_URIS_PREFS, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val indexMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @Volatile
    private var client: Client? = null

    private val _authState = MutableStateFlow<TdAuthState>(TdAuthState.Idle)
    val authState: StateFlow<TdAuthState> = _authState.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _manifest = MutableStateFlow(loadLocalCachedManifest())
    val manifest: StateFlow<CloudIndexManifest> = _manifest.asStateFlow()

    private val _indexLoaded = MutableStateFlow(false)
    val indexLoaded: StateFlow<Boolean> = _indexLoaded.asStateFlow()

    @Volatile
    private var storageChatId: Long = prefs.getLong(KEY_CHANNEL_ID, 0L)

    @Volatile
    private var indexTdlibMessageId: Long = prefs.getLong(KEY_INDEX_MSG_ID, 0L)

    private val pendingSendCompletions = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private val pendingFileDownloads = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val fileProgressListeners = ConcurrentHashMap<Int, (Float) -> Unit>()
    private val localThumbCache = ConcurrentHashMap<Long, String>()

    init {
        // Purge legacy v1 unrotated thumbnail cache once so upright EXIF thumbnails regenerate cleanly
        runCatching {
            val legacyThumbs = File(appContext.cacheDir, "thumbs")
            if (legacyThumbs.exists()) legacyThumbs.deleteRecursively()
        }
    }

    private fun manifestCacheFile(): File = File(appContext.filesDir, MANIFEST_CACHE_FILE)

    private fun loadLocalCachedManifest(): CloudIndexManifest {
        return runCatching {
            val f = manifestCacheFile()
            if (f.exists()) json.decodeFromString<CloudIndexManifest>(f.readText(Charsets.UTF_8))
            else CloudIndexManifest()
        }.getOrDefault(CloudIndexManifest())
    }

    private fun persistLocalCachedManifest(m: CloudIndexManifest) {
        runCatching {
            manifestCacheFile().writeText(json.encodeToString(m), Charsets.UTF_8)
        }
    }

    fun getSavedCredentials(): TelegramApiCreds? {
        val apiId = prefs.getInt(KEY_API_ID, 0)
        val apiHash = prefs.getString(KEY_API_HASH, null)?.trim().orEmpty()
        return if (apiId > 0 && apiHash.length >= 16) TelegramApiCreds(apiId, apiHash) else null
    }

    fun saveCredentials(apiId: Int, apiHash: String): TelegramApiCreds {
        val cleanHash = apiHash.trim()
        if (apiId <= 0) throw TdLibException("Telegram API ID must be a positive number.")
        if (cleanHash.length < 16) throw TdLibException("Telegram API Hash must be valid from my.telegram.org/apps.")
        prefs.edit().putInt(KEY_API_ID, apiId).putString(KEY_API_HASH, cleanHash).apply()
        return TelegramApiCreds(apiId, cleanHash)
    }

    fun startIfConfigured() {
        val creds = getSavedCredentials() ?: return
        ensureClientStarted(creds)
    }

    @Synchronized
    fun ensureClientStarted(creds: TelegramApiCreds) {
        if (client != null) return
        _authState.value = TdAuthState.Initializing
        runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
        client = Client.create(
            { obj -> handleUpdate(obj, creds) },
            null,
            null,
        )
    }

    private fun handleUpdate(obj: TdApi.Object, creds: TelegramApiCreds) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> handleAuthUpdate(obj.authorizationState, creds)

            is TdApi.UpdateMessageSendSucceeded -> {
                pendingSendCompletions.remove(obj.oldMessageId)?.complete(obj.message)
            }

            is TdApi.UpdateMessageSendFailed -> {
                pendingSendCompletions.remove(obj.oldMessageId)?.completeExceptionally(
                    TdLibException(obj.error?.message ?: "Failed to send file to Telegram", obj.error?.code ?: 0),
                )
            }

            is TdApi.UpdateFile -> {
                val file = obj.file
                val listener = fileProgressListeners[file.id]
                val total = if (file.expectedSize > 0) file.expectedSize else file.size
                if (listener != null && total > 0) {
                    val progress = when {
                        file.remote.isUploadingActive -> file.remote.uploadedSize.toFloat() / total.toFloat()
                        file.local.isDownloadingActive -> file.local.downloadedSize.toFloat() / total.toFloat()
                        file.local.isDownloadingCompleted || file.remote.isUploadingCompleted -> 1f
                        else -> 0f
                    }
                    listener(progress.coerceIn(0f, 1f))
                }
                if (file.local.isDownloadingCompleted && file.local.path.isNotBlank()) {
                    pendingFileDownloads.remove(file.id)?.complete(file.local.path)
                }
            }
        }
    }

    private fun handleAuthUpdate(state: TdApi.AuthorizationState, creds: TelegramApiCreds) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                // Stable paths in filesDir guarantee app updates preserve the Telegram session & all cached data
                val dbDir = File(appContext.filesDir, "tdlib_db").apply { mkdirs() }
                val filesDir = File(appContext.filesDir, "tdlib_files").apply { mkdirs() }
                val params = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = dbDir.absolutePath
                    filesDirectory = filesDir.absolutePath
                    databaseEncryptionKey = ByteArray(0)
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = false
                    apiId = creds.apiId
                    apiHash = creds.apiHash
                    systemLanguageCode = "en"
                    deviceModel = Build.MODEL ?: "Android"
                    systemVersion = Build.VERSION.RELEASE ?: "14"
                    applicationVersion = BuildConfig.VERSION_NAME
                }
                client?.send(params) {}
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _authState.value = TdAuthState.WaitPhoneNumber
            }

            is TdApi.AuthorizationStateWaitCode -> {
                _authState.value = TdAuthState.WaitCode(state.codeInfo?.phoneNumber.orEmpty())
            }

            is TdApi.AuthorizationStateWaitPassword -> {
                _authState.value = TdAuthState.WaitPassword(state.passwordHint?.takeIf { it.isNotBlank() })
            }

            is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> {
                _authState.value = TdAuthState.WaitOtherDeviceQr(state.link)
            }

            is TdApi.AuthorizationStateReady -> {
                _authState.value = TdAuthState.Ready
                scope.launch {
                    runCatching { initializeReadySession() }
                }
            }

            is TdApi.AuthorizationStateClosed -> {
                client = null
                _userProfile.value = null
                _indexLoaded.value = false
                _authState.value = TdAuthState.Idle
                getSavedCredentials()?.let { ensureClientStarted(it) }
            }
        }
    }

    private suspend fun <T : TdApi.Object> sendSuspend(function: TdApi.Function<T>): T {
        val c = client ?: throw TdLibException("Telegram client not initialized.")
        return suspendCancellableCoroutine { cont ->
            c.send(function) { result ->
                if (!cont.isActive) return@send
                when (result) {
                    is TdApi.Error -> cont.resumeWithException(TdLibException(result.message, result.code))
                    else -> {
                        @Suppress("UNCHECKED_CAST")
                        cont.resume(result as T)
                    }
                }
            }
        }
    }

    suspend fun waitUntilReadyForPhone(creds: TelegramApiCreds) {
        ensureClientStarted(creds)
        withTimeout(15_000L) {
            while (_authState.value is TdAuthState.Idle || _authState.value is TdAuthState.Initializing) {
                kotlinx.coroutines.delay(100)
            }
        }
    }

    suspend fun sendPhoneNumber(rawPhone: String) {
        val clean = rawPhone.trim().replace(Regex("[\\s\\-().]"), "")
        val formatted = if (clean.startsWith("+")) clean else "+$clean"
        val req = TdApi.SetAuthenticationPhoneNumber().apply {
            phoneNumber = formatted
            settings = null
        }
        sendSuspend(req)
    }

    suspend fun submitAuthCode(code: String) {
        sendSuspend(TdApi.CheckAuthenticationCode(code.trim()))
    }

    suspend fun submitAuthPassword(password: String) {
        sendSuspend(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun logout() {
        prefs.edit().remove(KEY_CHANNEL_ID).remove(KEY_INDEX_MSG_ID).apply()
        localThumbCache.clear()
        runCatching { manifestCacheFile().delete() }
        storageChatId = 0L
        indexTdlibMessageId = 0L
        _manifest.value = CloudIndexManifest()
        runCatching { sendSuspend(TdApi.LogOut()) }
    }

    private suspend fun initializeReadySession() {
        val me = sendSuspend(TdApi.GetMe())
        val chatId = ensureStorageChannel()
        val maxBytes = if (me.isPremium) TelegramLimits.PREMIUM_MAX_BYTES else TelegramLimits.STANDARD_MAX_BYTES
        val phone = if (me.phoneNumber.startsWith("+")) me.phoneNumber else "+${me.phoneNumber}"

        _userProfile.value = UserProfile(
            id = me.id.toString(),
            phone = phone,
            firstName = me.firstName.ifBlank { "Telegram User" },
            lastName = me.lastName.takeIf { it.isNotBlank() },
            username = null,
            telegramUserId = me.id.toString(),
            isPremium = me.isPremium,
            maxFileSizeBytes = maxBytes,
            storageChannelTitle = STORAGE_CHANNEL_TITLE,
            storageChannelId = chatId,
        )

        loadCloudIndex()
    }

    private suspend fun ensureStorageChannel(): Long {
        if (storageChatId != 0L) {
            val verified = runCatching { sendSuspend(TdApi.GetChat(storageChatId)) }.getOrNull()
            if (verified != null && verified.title == STORAGE_CHANNEL_TITLE) {
                return storageChatId
            }
        }

        val chats = runCatching { sendSuspend(TdApi.GetChats(null, 100)) }.getOrNull()
        if (chats != null) {
            for (chatId in chats.chatIds) {
                val chat = runCatching { sendSuspend(TdApi.GetChat(chatId)) }.getOrNull() ?: continue
                val type = chat.type
                if (type is TdApi.ChatTypeSupergroup && type.isChannel && chat.title == STORAGE_CHANNEL_TITLE) {
                    storageChatId = chat.id
                    prefs.edit().putLong(KEY_CHANNEL_ID, chat.id).apply()
                    return chat.id
                }
            }
        }

        val createReq = TdApi.CreateNewSupergroupChat().apply {
            title = STORAGE_CHANNEL_TITLE
            isForum = false
            isChannel = true
            description = "Private cloud storage managed by Telefiles. Keep this channel to preserve your uploaded files."
            location = null
            messageAutoDeleteTime = 0
            forImport = false
        }
        val created = sendSuspend(createReq)
        storageChatId = created.id
        prefs.edit().putLong(KEY_CHANNEL_ID, created.id).apply()
        return created.id
    }

    suspend fun loadCloudIndex() = indexMutex.withLock {
        val chatId = if (storageChatId != 0L) storageChatId else ensureStorageChannel()

        // 1. Try persisted index message ID first, then pinned message, then recent history
        var indexMsg: TdApi.Message? = null
        if (indexTdlibMessageId != 0L) {
            indexMsg = runCatching { sendSuspend(TdApi.GetMessage(chatId, indexTdlibMessageId)) }
                .getOrNull()
                ?.takeIf { isIndexMessage(it) }
        }

        if (indexMsg == null) {
            indexMsg = runCatching { sendSuspend(TdApi.GetChatPinnedMessage(chatId)) }
                .getOrNull()
                ?.takeIf { isIndexMessage(it) }
        }

        if (indexMsg == null) {
            val histReq = TdApi.GetChatHistory().apply {
                this.chatId = chatId
                fromMessageId = 0L
                offset = 0
                limit = 50
                onlyLocal = false
            }
            val history = runCatching { sendSuspend(histReq) }.getOrNull()
            indexMsg = history?.messages?.firstOrNull { isIndexMessage(it) }
        }

        if (indexMsg != null) {
            val docContent = indexMsg.content as? TdApi.MessageDocument
            val tdFile = docContent?.document?.document
            if (tdFile != null) {
                val localPath = runCatching { downloadTdFile(tdFile, null) }.getOrNull()
                if (!localPath.isNullOrBlank()) {
                    val parsed = runCatching {
                        val raw = File(localPath).readText(Charsets.UTF_8)
                        json.decodeFromString<CloudIndexManifest>(raw)
                    }.getOrNull()
                    if (parsed != null) {
                        indexTdlibMessageId = indexMsg.id
                        prefs.edit().putLong(KEY_INDEX_MSG_ID, indexMsg.id).apply()
                        _manifest.value = parsed
                        persistLocalCachedManifest(parsed)
                        _indexLoaded.value = true
                        return@withLock
                    }
                }
            }
        }

        // Preserve any locally cached manifest across app updates / transient offline starts — never wipe!
        _indexLoaded.value = true
    }

    private fun isIndexMessage(msg: TdApi.Message): Boolean {
        val doc = msg.content as? TdApi.MessageDocument ?: return false
        if (doc.caption?.text?.contains(INDEX_CAPTION) == true) return true
        return doc.document.fileName == INDEX_FILENAME
    }

    private suspend fun saveCloudIndexLocked(updated: CloudIndexManifest) {
        val chatId = if (storageChatId != 0L) storageChatId else ensureStorageChannel()
        val withTime = updated.copy(version = 2, updatedAt = Instant.now().toString())
        _manifest.value = withTime
        persistLocalCachedManifest(withTime)

        val tmpDir = File(appContext.cacheDir, "index").apply { mkdirs() }
        val tmpFile = File(tmpDir, INDEX_FILENAME)
        tmpFile.writeText(json.encodeToString(withTime), Charsets.UTF_8)

        val oldIndexId = indexTdlibMessageId
        val sentMsg = sendDocumentMessage(chatId, tmpFile, INDEX_CAPTION, null)
        indexTdlibMessageId = sentMsg.id
        prefs.edit().putLong(KEY_INDEX_MSG_ID, sentMsg.id).apply()

        runCatching { sendSuspend(TdApi.PinChatMessage(chatId, sentMsg.id, true, false)) }
        if (oldIndexId != 0L && oldIndexId != sentMsg.id) {
            runCatching { sendSuspend(TdApi.DeleteMessages(chatId, longArrayOf(oldIndexId), true)) }
        }
    }

    private suspend fun sendDocumentMessage(
        chatId: Long,
        localFile: File,
        captionText: String,
        onProgress: ((Float) -> Unit)?,
    ): TdApi.Message {
        val sendReq = TdApi.SendMessage().apply {
            this.chatId = chatId
            topicId = null
            replyTo = null
            options = null
            replyMarkup = null
            inputMessageContent = TdApi.InputMessageDocument(
                TdApi.InputFileLocal(localFile.absolutePath),
                null,
                true,
                TdApi.FormattedText(captionText, emptyArray()),
            )
        }

        val tempMsg = sendSuspend(sendReq)
        val docFileId = (tempMsg.content as? TdApi.MessageDocument)?.document?.document?.id
        if (docFileId != null && onProgress != null) {
            fileProgressListeners[docFileId] = onProgress
        }

        val deferred = CompletableDeferred<TdApi.Message>()
        pendingSendCompletions[tempMsg.id] = deferred

        return try {
            withTimeout(30 * 60 * 1000L) { deferred.await() }
        } finally {
            pendingSendCompletions.remove(tempMsg.id)
            if (docFileId != null) fileProgressListeners.remove(docFileId)
        }
    }

    // --- Folder & File CRUD ---
    suspend fun createFolder(name: String, parentId: String?): FolderItem = indexMutex.withLock {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) throw TdLibException("Folder name cannot be empty.")
        val current = _manifest.value
        if (current.folders.any { it.parentId == parentId && it.name.equals(trimmed, ignoreCase = true) }) {
            throw TdLibException("A folder named \"$trimmed\" already exists here.")
        }
        val now = Instant.now().toString()
        val rec = StoredFolderRecord(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            parentId = parentId,
            createdAt = now,
            updatedAt = now,
        )
        val next = current.copy(folders = current.folders + rec)
        saveCloudIndexLocked(next)
        enrichFolder(rec, next)
    }

    suspend fun ensureFolderPath(baseFolderId: String?, segments: List<String>): String? = indexMutex.withLock {
        var parentId = baseFolderId
        val folders = _manifest.value.folders.toMutableList()
        var changed = false
        val now = Instant.now().toString()

        for (seg in segments) {
            val trimmed = seg.trim()
            if (trimmed.isEmpty()) continue
            val existing = folders.firstOrNull {
                it.parentId == parentId && it.name.equals(trimmed, ignoreCase = true)
            }
            if (existing != null) {
                parentId = existing.id
            } else {
                val rec = StoredFolderRecord(
                    id = UUID.randomUUID().toString(),
                    name = trimmed,
                    parentId = parentId,
                    createdAt = now,
                    updatedAt = now,
                )
                folders.add(rec)
                parentId = rec.id
                changed = true
            }
        }
        if (changed) {
            val next = _manifest.value.copy(folders = folders)
            _manifest.value = next
            persistLocalCachedManifest(next)
        }
        parentId
    }

    suspend fun flushCloudIndex() = indexMutex.withLock {
        saveCloudIndexLocked(_manifest.value)
    }

    suspend fun renameFolder(folderId: String, newName: String) = indexMutex.withLock {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) throw TdLibException("Folder name cannot be empty.")
        val current = _manifest.value
        val target = current.folders.firstOrNull { it.id == folderId } ?: throw TdLibException("Folder not found.")
        if (current.folders.any { it.id != folderId && it.parentId == target.parentId && it.name.equals(trimmed, ignoreCase = true) }) {
            throw TdLibException("A folder named \"$trimmed\" already exists here.")
        }
        val now = Instant.now().toString()
        val updated = current.copy(
            folders = current.folders.map { if (it.id == folderId) it.copy(name = trimmed, updatedAt = now) else it },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun moveFolder(folderId: String, targetParentId: String?) = indexMutex.withLock {
        val current = _manifest.value
        if (targetParentId == folderId) throw TdLibException("Cannot move a folder into itself.")
        val descendants = getDescendantFolderIds(folderId, current.folders)
        if (targetParentId != null && targetParentId in descendants) {
            throw TdLibException("Cannot move a folder into its own subfolder.")
        }
        val now = Instant.now().toString()
        val updated = current.copy(
            folders = current.folders.map { if (it.id == folderId) it.copy(parentId = targetParentId, updatedAt = now) else it },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun deleteFolder(folderId: String) = indexMutex.withLock {
        val current = _manifest.value
        val subIds = getDescendantFolderIds(folderId, current.folders)
        val filesToDelete = current.files.filter { it.folderId != null && it.folderId in subIds }
        val tdMsgIds = filesToDelete.map { it.telegramMessageId shl 20 }.toLongArray()
        if (tdMsgIds.isNotEmpty() && storageChatId != 0L) {
            runCatching { sendSuspend(TdApi.DeleteMessages(storageChatId, tdMsgIds, true)) }
        }
        val updated = current.copy(
            folders = current.folders.filterNot { it.id in subIds },
            files = current.files.filterNot { it.folderId != null && it.folderId in subIds },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun renameFile(fileId: String, newName: String) = indexMutex.withLock {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) throw TdLibException("File name cannot be empty.")
        val current = _manifest.value
        val now = Instant.now().toString()
        val updated = current.copy(
            files = current.files.map { if (it.id == fileId) it.copy(name = trimmed, updatedAt = now) else it },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun moveFile(fileId: String, targetFolderId: String?) = indexMutex.withLock {
        val current = _manifest.value
        val now = Instant.now().toString()
        val updated = current.copy(
            files = current.files.map { if (it.id == fileId) it.copy(folderId = targetFolderId, updatedAt = now) else it },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun deleteFileFromCloud(fileId: String) = indexMutex.withLock {
        val current = _manifest.value
        val target = current.files.firstOrNull { it.id == fileId } ?: return@withLock
        if (storageChatId != 0L) {
            runCatching {
                sendSuspend(TdApi.DeleteMessages(storageChatId, longArrayOf(target.telegramMessageId shl 20), true))
            }
        }
        // Clean local thumbnail cache
        localThumbCache.remove(target.telegramMessageId)?.let { runCatching { File(it).delete() } }
        val updated = current.copy(files = current.files.filterNot { it.id == fileId })
        saveCloudIndexLocked(updated)
    }

    // --- Hidden Folders & Multi-Select Batch Operations ---
    suspend fun setFoldersHidden(folderIds: Set<String>, hidden: Boolean) = indexMutex.withLock {
        if (folderIds.isEmpty()) return@withLock
        val current = _manifest.value
        val now = Instant.now().toString()
        val updated = current.copy(
            folders = current.folders.map { folder ->
                if (folder.id in folderIds) folder.copy(isHidden = hidden, updatedAt = now) else folder
            },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun moveItemsBatch(
        folderIds: Set<String>,
        fileIds: Set<String>,
        targetParentId: String?,
    ) = indexMutex.withLock {
        if (folderIds.isEmpty() && fileIds.isEmpty()) return@withLock
        val current = _manifest.value
        val forbiddenTargets = mutableSetOf<String>()
        for (fid in folderIds) {
            forbiddenTargets.addAll(getDescendantFolderIds(fid, current.folders))
        }
        if (targetParentId != null && targetParentId in forbiddenTargets) {
            throw TdLibException("Cannot move a folder into itself or one of its subfolders.")
        }
        val now = Instant.now().toString()
        val updated = current.copy(
            folders = current.folders.map { folder ->
                if (folder.id in folderIds) folder.copy(parentId = targetParentId, updatedAt = now) else folder
            },
            files = current.files.map { file ->
                if (file.id in fileIds) file.copy(folderId = targetParentId, updatedAt = now) else file
            },
        )
        saveCloudIndexLocked(updated)
    }

    suspend fun deleteItemsBatch(
        folderIds: Set<String>,
        fileIds: Set<String>,
    ): List<StoredFileRecord> = indexMutex.withLock {
        if (folderIds.isEmpty() && fileIds.isEmpty()) return@withLock emptyList()
        val current = _manifest.value
        val allFolderIdsToDelete = mutableSetOf<String>()
        for (fid in folderIds) {
            allFolderIdsToDelete.addAll(getDescendantFolderIds(fid, current.folders))
        }

        val filesToDelete = current.files.filter { file ->
            file.id in fileIds || (file.folderId != null && file.folderId in allFolderIdsToDelete)
        }
        val fileIdsToDelete = filesToDelete.map { it.id }.toSet()

        val tdMsgIds = filesToDelete.map { it.telegramMessageId shl 20 }.distinct().toLongArray()
        if (tdMsgIds.isNotEmpty() && storageChatId != 0L) {
            for (chunk in tdMsgIds.toList().chunked(100)) {
                runCatching { sendSuspend(TdApi.DeleteMessages(storageChatId, chunk.toLongArray(), true)) }
            }
        }
        for (file in filesToDelete) {
            localThumbCache.remove(file.telegramMessageId)?.let { runCatching { File(it).delete() } }
        }

        val updated = current.copy(
            folders = current.folders.filterNot { it.id in allFolderIdsToDelete },
            files = current.files.filterNot { it.id in fileIdsToDelete },
        )
        saveCloudIndexLocked(updated)
        filesToDelete
    }

    suspend fun deleteDeviceCopiesForFiles(files: List<FileItem>): DeviceDeleteOutcome = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext DeviceDeleteOutcome.NothingOnDevice
        if (files.size == 1) return@withContext deleteDeviceCopyForFile(files.first())

        var deletedDirectCount = 0
        val candidateUris = linkedSetOf<Uri>()
        val collections = buildList {
            add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            }
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.SIZE} = ?"

        for (file in files) {
            @Suppress("DEPRECATION")
            val legacyDownload = File(
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Telefiles"),
                file.name,
            )
            if (legacyDownload.exists() && legacyDownload.delete()) deletedDirectCount++

            localUriPrefs.getString(file.id, null)?.let { raw ->
                val parsed = Uri.parse(raw)
                if (parsed.scheme == "content" && parsed.authority == MediaStore.AUTHORITY) {
                    candidateUris.add(parsed)
                } else {
                    val ok = runCatching { appContext.contentResolver.delete(parsed, null, null) > 0 }.getOrDefault(false)
                    if (ok) deletedDirectCount++
                }
            }
            localUriPrefs.edit().remove(file.id).apply()

            val args = arrayOf(file.name, file.size.toString())
            for (collection in collections) {
                runCatching {
                    appContext.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                        while (cursor.moveToNext()) {
                            candidateUris.add(ContentUris.withAppendedId(collection, cursor.getLong(idCol)))
                        }
                    }
                }
            }
        }

        val existingUris = candidateUris.filter { uri ->
            runCatching {
                appContext.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use {
                    it.moveToFirst()
                } ?: false
            }.getOrDefault(false)
        }

        if (existingUris.isEmpty()) {
            return@withContext if (deletedDirectCount > 0) DeviceDeleteOutcome.DeletedDirectly(deletedDirectCount)
            else DeviceDeleteOutcome.NothingOnDevice
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val remaining = mutableListOf<Uri>()
            for (uri in existingUris) {
                val deleted = runCatching { appContext.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
                if (deleted) deletedDirectCount++ else remaining.add(uri)
            }
            if (remaining.isNotEmpty()) {
                val pendingIntent = MediaStore.createDeleteRequest(appContext.contentResolver, remaining)
                return@withContext DeviceDeleteOutcome.NeedsSystemConfirmation(pendingIntent.intentSender, remaining.size)
            }
            return@withContext DeviceDeleteOutcome.DeletedDirectly(deletedDirectCount)
        } else {
            for (uri in existingUris) {
                if (runCatching { appContext.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)) {
                    deletedDirectCount++
                }
            }
            return@withContext if (deletedDirectCount > 0) DeviceDeleteOutcome.DeletedDirectly(deletedDirectCount)
            else DeviceDeleteOutcome.NothingOnDevice
        }
    }

    // --- Device Copy Removal Support (Delete from Device option) ---
    fun recordDeviceUri(fileId: String, uri: Uri) {
        localUriPrefs.edit().putString(fileId, uri.toString()).apply()
    }

    suspend fun deleteDeviceCopyForFile(file: FileItem): DeviceDeleteOutcome = withContext(Dispatchers.IO) {
        var deletedDirectCount = 0

        // 1. Delete any downloaded copy in Downloads/Telefiles/
        @Suppress("DEPRECATION")
        val legacyDownload = File(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Telefiles"),
            file.name,
        )
        if (legacyDownload.exists() && legacyDownload.delete()) {
            deletedDirectCount++
        }

        // 2. Collect MediaStore URIs (recorded source URI + MediaStore match by displayName & size)
        val candidateUris = linkedSetOf<Uri>()
        localUriPrefs.getString(file.id, null)?.let { raw ->
            val parsed = Uri.parse(raw)
            if (parsed.scheme == "content" && parsed.authority == MediaStore.AUTHORITY) {
                candidateUris.add(parsed)
            } else {
                // Non-MediaStore document URI: attempt direct delete via DocumentsContract/ContentResolver
                val ok = runCatching { appContext.contentResolver.delete(parsed, null, null) > 0 }.getOrDefault(false)
                if (ok) deletedDirectCount++
            }
        }
        localUriPrefs.edit().remove(file.id).apply()

        // Search MediaStore Images, Video, and Downloads for matching name + size
        val collections = buildList {
            add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            }
        }

        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.SIZE} = ?"
        val args = arrayOf(file.name, file.size.toString())

        for (collection in collections) {
            runCatching {
                appContext.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        candidateUris.add(ContentUris.withAppendedId(collection, id))
                    }
                }
            }
        }

        // Filter URIs that still exist
        val existingUris = candidateUris.filter { uri ->
            runCatching {
                appContext.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use {
                    it.moveToFirst()
                } ?: false
            }.getOrDefault(false)
        }

        if (existingUris.isEmpty()) {
            return@withContext if (deletedDirectCount > 0) {
                DeviceDeleteOutcome.DeletedDirectly(deletedDirectCount)
            } else {
                DeviceDeleteOutcome.NothingOnDevice
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Try direct delete first (works for files our app created in Downloads/Telefiles), fall back to system confirmation
            val remaining = mutableListOf<Uri>()
            for (uri in existingUris) {
                val deleted = runCatching { appContext.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
                if (deleted) deletedDirectCount++ else remaining.add(uri)
            }
            if (remaining.isNotEmpty()) {
                val pendingIntent = MediaStore.createDeleteRequest(appContext.contentResolver, remaining)
                return@withContext DeviceDeleteOutcome.NeedsSystemConfirmation(pendingIntent.intentSender, remaining.size)
            }
            return@withContext DeviceDeleteOutcome.DeletedDirectly(deletedDirectCount)
        } else {
            for (uri in existingUris) {
                val deleted = runCatching { appContext.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
                if (deleted) deletedDirectCount++
            }
            return@withContext if (deletedDirectCount > 0) {
                DeviceDeleteOutcome.DeletedDirectly(deletedDirectCount)
            } else {
                DeviceDeleteOutcome.NothingOnDevice
            }
        }
    }

    // --- Direct Telegram Upload ---
    data class UriMeta(val name: String, val size: Long, val mimeType: String, val dateTakenMs: Long? = null)

    fun queryUriMeta(uri: Uri): UriMeta {
        var name = "file_${System.currentTimeMillis()}"
        var size = -1L
        var dateTakenMs: Long? = null
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0) cursor.getString(nIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)

                val dtIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                if (dtIdx >= 0 && !cursor.isNull(dtIdx)) {
                    val v = cursor.getLong(dtIdx)
                    if (v > 0L) dateTakenMs = v
                }
                if (dateTakenMs == null) {
                    val dmIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    if (dmIdx >= 0 && !cursor.isNull(dmIdx)) {
                        val sec = cursor.getLong(dmIdx)
                        if (sec > 0L) dateTakenMs = sec * 1000L
                    }
                }
            }
        }
        val mime = appContext.contentResolver.getType(uri) ?: "application/octet-stream"
        return UriMeta(name, size, mime, dateTakenMs)
    }

    private fun readExifCaptureEpochMs(file: File): Long? {
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                ?: return null
            val fmt = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
            val ldt = LocalDateTime.parse(raw.trim(), fmt)
            val offsetRaw = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME)
            val zone = if (!offsetRaw.isNullOrBlank()) {
                runCatching { ZoneOffset.of(offsetRaw.trim()) }.getOrDefault(ZoneId.systemDefault())
            } else {
                ZoneId.systemDefault()
            }
            ldt.atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    suspend fun uploadUri(
        uri: Uri,
        folderId: String?,
        saveIndexImmediately: Boolean = true,
        onProgress: (Float) -> Unit,
    ): StoredFileRecord = withContext(Dispatchers.IO) {
        val user = _userProfile.value ?: throw TdLibException("Not signed in to Telegram.")
        val chatId = if (storageChatId != 0L) storageChatId else ensureStorageChannel()
        val meta = queryUriMeta(uri)

        if (meta.size > user.maxFileSizeBytes) {
            val limitLabel = TelegramLimits.formatLimitLabel(user.maxFileSizeBytes)
            val upgradeHint = if (user.isPremium) "" else " (Telegram Premium supports up to 4 GB)"
            throw TdLibException("\"${meta.name}\" (${formatBytes(meta.size)}) exceeds Telegram's $limitLabel per-file limit$upgradeHint.")
        }

        val uploadDir = File(appContext.cacheDir, "uploads/${UUID.randomUUID()}").apply { mkdirs() }
        val safeName = meta.name.replace(Regex("[/\\\\]"), "_")
        val tempFile = File(uploadDir, safeName)

        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        copied += read
                        if (copied > user.maxFileSizeBytes) {
                            val limitLabel = TelegramLimits.formatLimitLabel(user.maxFileSizeBytes)
                            throw TdLibException("\"${meta.name}\" exceeds Telegram's $limitLabel per-file limit.")
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: throw TdLibException("Could not read selected file.")

            val actualSize = tempFile.length()
            val mediaKind = classifyMediaKind(meta.mimeType, meta.name)
            var width: Int? = null
            var height: Int? = null
            if (mediaKind == "image") {
                val (w, h) = readOrientedImageDimensions(tempFile)
                width = w
                height = h
            }

            val folderLabel = buildBreadcrumbs(folderId, _manifest.value.folders).joinToString(" / ") { it.name }
            val sentMsg = sendDocumentMessage(
                chatId = chatId,
                localFile = tempFile,
                captionText = "Folder: $folderLabel\nFile: ${meta.name}",
                onProgress = onProgress,
            )

            val serverMsgId = sentMsg.id shr 20

            // Generate upright EXIF-corrected image thumbnail or video frame thumbnail immediately
            if (mediaKind == "image") {
                createLocalCachedThumbnail(tempFile, serverMsgId)
            } else if (mediaKind == "video") {
                createLocalVideoThumbnail(tempFile, serverMsgId)
            }

            val now = Instant.now().toString()
            val capturedMs = (if (mediaKind == "image") readExifCaptureEpochMs(tempFile) else null)
                ?: meta.dateTakenMs
                ?: parseFilenameTimestampMs(meta.name)
            val takenAtIso = capturedMs?.let { Instant.ofEpochMilli(it).toString() }

            val fileId = UUID.randomUUID().toString()
            val record = StoredFileRecord(
                id = fileId,
                folderId = folderId,
                name = meta.name,
                mimeType = meta.mimeType,
                size = actualSize,
                mediaKind = mediaKind,
                width = width,
                height = height,
                telegramMessageId = serverMsgId,
                createdAt = now,
                updatedAt = now,
                takenAt = takenAtIso,
            )
            recordDeviceUri(fileId, uri)

            indexMutex.withLock {
                val next = _manifest.value.copy(files = listOf(record) + _manifest.value.files)
                if (saveIndexImmediately) {
                    saveCloudIndexLocked(next)
                } else {
                    _manifest.value = next
                    persistLocalCachedManifest(next)
                }
            }

            onProgress(1f)
            record
        } finally {
            uploadDir.deleteRecursively()
        }
    }

    // --- EXIF-Correct Upright Thumbnail & Dimension Helpers ---
    private fun readExifOrientation(file: File): Int {
        return runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun readOrientedImageDimensions(file: File): Pair<Int?, Int?> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null to null
        val orientation = readExifOrientation(file)
        val rotated90 = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        return if (rotated90) opts.outHeight to opts.outWidth else opts.outWidth to opts.outHeight
    }

    private fun applyExifTransform(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return runCatching {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed !== bitmap) bitmap.recycle()
            transformed
        }.getOrDefault(bitmap)
    }

    private fun createLocalCachedThumbnail(sourceFile: File, serverMsgId: Long) {
        runCatching {
            val thumbDir = File(appContext.cacheDir, THUMBS_DIR_NAME).apply { mkdirs() }
            val thumbFile = File(thumbDir, "$serverMsgId.jpg")
            val orientation = readExifOrientation(sourceFile)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / (sample * 2) >= 480) {
                sample *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val rawBmp = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return
            val uprightBmp = applyExifTransform(rawBmp, orientation)

            FileOutputStream(thumbFile).use { out ->
                uprightBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            uprightBmp.recycle()
            localThumbCache[serverMsgId] = thumbFile.absolutePath
        }
    }

    private fun createLocalVideoThumbnail(videoFile: File, serverMsgId: Long) {
        runCatching {
            val thumbDir = File(appContext.cacheDir, THUMBS_DIR_NAME).apply { mkdirs() }
            val thumbFile = File(thumbDir, "$serverMsgId.jpg")
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(videoFile.absolutePath)
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        1_000_000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        480,
                        480,
                    ) ?: retriever.getScaledFrameAtTime(
                        0L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        480,
                        480,
                    )
                } else {
                    retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } ?: return
                FileOutputStream(thumbFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                bmp.recycle()
                localThumbCache[serverMsgId] = thumbFile.absolutePath
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    /**
     * Safely clears Telefiles' local media & thumbnail cache (`tdlib_files` + `cacheDir`)
     * without signing out of Telegram or deleting any cloud files.
     * Returns approximate bytes freed on disk.
     */
    suspend fun clearLocalMediaCache(): Long = withContext(Dispatchers.IO) {
        val tdFilesDir = File(appContext.filesDir, "tdlib_files")
        val beforeBytes = dirSizeBytes(tdFilesDir) + dirSizeBytes(appContext.cacheDir)

        // Ask TDLib cleanly to purge cached media files (keeps login session & database intact)
        runCatching {
            sendSuspend(
                TdApi.OptimizeStorage(
                    0L,
                    0,
                    0,
                    0,
                    null,
                    longArrayOf(),
                    longArrayOf(),
                    true,
                    0,
                ),
            )
        }

        // Remove any leftover files in tdlib_files subdirectories (documents, photos, videos, thumbnails, temp)
        runCatching {
            tdFilesDir.listFiles()?.forEach { child ->
                if (child.isDirectory) {
                    child.deleteRecursively()
                    child.mkdirs()
                } else {
                    child.delete()
                }
            }
        }

        // Clear Telefiles' own cache directories (thumbs_v2, uploads, shared, Coil image_cache)
        localThumbCache.clear()
        runCatching {
            appContext.cacheDir.listFiles()?.forEach { child ->
                if (child.name != "index") {
                    child.deleteRecursively()
                }
            }
        }

        val afterBytes = dirSizeBytes(tdFilesDir) + dirSizeBytes(appContext.cacheDir)
        (beforeBytes - afterBytes).coerceAtLeast(0L)
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) dirSizeBytes(child) else child.length()
        }
        return total
    }

    // --- Direct Telegram Download & Thumbnails ---
    private suspend fun downloadTdFile(tdFile: TdApi.File, onProgress: ((Float) -> Unit)?): String {
        if (tdFile.local.isDownloadingCompleted && tdFile.local.path.isNotBlank() && File(tdFile.local.path).exists()) {
            onProgress?.invoke(1f)
            return tdFile.local.path
        }

        val deferred = pendingFileDownloads.getOrPut(tdFile.id) { CompletableDeferred() }
        if (onProgress != null) fileProgressListeners[tdFile.id] = onProgress

        val req = TdApi.DownloadFile().apply {
            fileId = tdFile.id
            priority = 32
            offset = 0L
            limit = 0L
            synchronous = false
        }
        val result = sendSuspend(req)
        if (result.local.isDownloadingCompleted && result.local.path.isNotBlank()) {
            pendingFileDownloads.remove(tdFile.id)
            fileProgressListeners.remove(tdFile.id)
            onProgress?.invoke(1f)
            return result.local.path
        }

        return try {
            withTimeout(15 * 60 * 1000L) { deferred.await() }
        } finally {
            pendingFileDownloads.remove(tdFile.id)
            fileProgressListeners.remove(tdFile.id)
        }
    }

    suspend fun getThumbnailPath(file: FileItem): String? = withContext(Dispatchers.IO) {
        if (file.mediaKind != "image" && file.mediaKind != "video") return@withContext null
        localThumbCache[file.telegramMessageId]?.takeIf { File(it).exists() }?.let { return@withContext it }

        val diskThumb = File(appContext.cacheDir, "$THUMBS_DIR_NAME/${file.telegramMessageId}.jpg")
        if (diskThumb.exists()) {
            localThumbCache[file.telegramMessageId] = diskThumb.absolutePath
            return@withContext diskThumb.absolutePath
        }

        val chatId = if (storageChatId != 0L) storageChatId else return@withContext null
        val msg = runCatching { sendSuspend(TdApi.GetMessage(chatId, file.telegramMessageId shl 20)) }.getOrNull()
            ?: return@withContext null

        if (file.mediaKind == "video") {
            val content = msg.content
            val localVideoPath = when (content) {
                is TdApi.MessageDocument -> content.document.document.local.takeIf { it.isDownloadingCompleted }?.path
                is TdApi.MessageVideo -> content.video.video.local.takeIf { it.isDownloadingCompleted }?.path
                else -> null
            }
            if (!localVideoPath.isNullOrBlank() && File(localVideoPath).exists()) {
                createLocalVideoThumbnail(File(localVideoPath), file.telegramMessageId)
                localThumbCache[file.telegramMessageId]?.let { return@withContext it }
            }
            val thumbTdFile = when (content) {
                is TdApi.MessageDocument -> content.document.thumbnail?.file
                is TdApi.MessageVideo -> content.video.thumbnail?.file
                else -> null
            }
            if (thumbTdFile != null) {
                val path = runCatching { downloadTdFile(thumbTdFile, null) }.getOrNull()
                if (!path.isNullOrBlank()) {
                    localThumbCache[file.telegramMessageId] = path
                    return@withContext path
                }
            }
            return@withContext null
        }

        val doc = (msg.content as? TdApi.MessageDocument)?.document ?: return@withContext null

        // For standard photos <= 16 MB, download the actual image once so our thumbnail has 100% accurate EXIF upright rotation!
        if (file.size <= 16 * 1024 * 1024L) {
            val fullPath = runCatching { downloadTdFile(doc.document, null) }.getOrNull()
            if (!fullPath.isNullOrBlank()) {
                createLocalCachedThumbnail(File(fullPath), file.telegramMessageId)
                return@withContext localThumbCache[file.telegramMessageId] ?: fullPath
            }
        }

        val thumbTdFile = doc.thumbnail?.file
        if (thumbTdFile != null) {
            val path = runCatching { downloadTdFile(thumbTdFile, null) }.getOrNull()
            if (!path.isNullOrBlank()) {
                localThumbCache[file.telegramMessageId] = path
                return@withContext path
            }
        }
        null
    }

    suspend fun downloadFileToLocalCache(file: FileItem, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val chatId = if (storageChatId != 0L) storageChatId else ensureStorageChannel()
        val msg = sendSuspend(TdApi.GetMessage(chatId, file.telegramMessageId shl 20))
        val tdFile = when (val c = msg.content) {
            is TdApi.MessageDocument -> c.document.document
            is TdApi.MessageVideo -> c.video.video
            is TdApi.MessagePhoto -> c.photo.sizes.lastOrNull()?.photo
            else -> null
        } ?: throw TdLibException("Media not found in Telegram message.")

        val path = downloadTdFile(tdFile, onProgress)
        val resultFile = File(path)
        if (file.mediaKind == "video" && localThumbCache[file.telegramMessageId] == null) {
            createLocalVideoThumbnail(resultFile, file.telegramMessageId)
        }
        resultFile
    }

    suspend fun saveToDeviceDownloads(file: FileItem, onProgress: (Float) -> Unit): String = withContext(Dispatchers.IO) {
        val cached = downloadFileToLocalCache(file, onProgress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, file.mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Telefiles")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw TdLibException("Could not save to Downloads.")
            try {
                resolver.openOutputStream(destUri)?.use { out ->
                    FileInputStream(cached).use { it.copyTo(out) }
                } ?: throw TdLibException("Could not write to Downloads.")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(destUri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(destUri, null, null)
                throw e
            }
            "Downloads/Telefiles/${file.name}"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Telefiles",
            ).apply { mkdirs() }
            val dest = File(dir, file.name)
            cached.copyTo(dest, overwrite = true)
            dest.absolutePath
        }
    }

    suspend fun prepareShareUri(file: FileItem, onProgress: (Float) -> Unit): Uri = withContext(Dispatchers.IO) {
        val cached = downloadFileToLocalCache(file, onProgress)
        val shareDir = File(appContext.cacheDir, "shared").apply { mkdirs() }
        val safeName = file.name.replace(Regex("[/\\\\]"), "_")
        val shareFile = File(shareDir, safeName)
        cached.copyTo(shareFile, overwrite = true)
        FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", shareFile)
    }

    fun getDescendantFolderIds(rootId: String, folders: List<StoredFolderRecord>): Set<String> {
        val set = mutableSetOf(rootId)
        var added = true
        while (added) {
            added = false
            for (f in folders) {
                if (f.parentId != null && f.parentId in set && f.id !in set) {
                    set.add(f.id)
                    added = true
                }
            }
        }
        return set
    }

    fun getHiddenFolderSubtreeIds(folders: List<StoredFolderRecord>): Set<String> {
        val hiddenIds = mutableSetOf<String>()
        for (f in folders) {
            if (f.isHidden) hiddenIds.addAll(getDescendantFolderIds(f.id, folders))
        }
        return hiddenIds
    }

    fun enrichFolder(rec: StoredFolderRecord, m: CloudIndexManifest): FolderItem {
        val subIds = getDescendantFolderIds(rec.id, m.folders)
        var fileCount = 0
        var mediaCount = 0
        var totalBytes = 0L
        for (f in m.files) {
            if (f.folderId != null && f.folderId in subIds) {
                fileCount++
                totalBytes += f.size
                if (f.mediaKind == "image" || f.mediaKind == "video") mediaCount++
            }
        }
        val subfolderCount = m.folders.count { it.parentId == rec.id }
        return FolderItem(
            id = rec.id,
            name = rec.name,
            parentId = rec.parentId,
            createdAt = rec.createdAt,
            updatedAt = rec.updatedAt,
            fileCount = fileCount,
            subfolderCount = subfolderCount,
            mediaCount = mediaCount,
            totalBytes = totalBytes,
            isHidden = rec.isHidden,
        )
    }

    fun buildBreadcrumbs(folderId: String?, folders: List<StoredFolderRecord>): List<BreadcrumbItem> {
        val trail = mutableListOf<BreadcrumbItem>()
        var cursor = folderId
        val seen = mutableSetOf<String>()
        while (cursor != null && cursor !in seen) {
            seen.add(cursor)
            val found = folders.firstOrNull { it.id == cursor } ?: break
            trail.add(0, BreadcrumbItem(found.id, found.name))
            cursor = found.parentId
        }
        trail.add(0, BreadcrumbItem(null, "My Drive"))
        return trail
    }
}
