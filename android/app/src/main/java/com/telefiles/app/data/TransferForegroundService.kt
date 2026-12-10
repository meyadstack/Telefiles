package com.telefiles.app.data

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentLinkedQueue

data class ActiveTransferSnapshot(
    val label: String,
    val fileName: String,
    val progress: Float,
    val isUpload: Boolean,
)

sealed interface TransferTask {
    data class BackupDeviceFolders(val onlyBucketId: String?) : TransferTask
    data class UploadFiles(val uris: List<Uri>, val targetFolderId: String?) : TransferTask
    data class UploadFolderTree(val treeUri: Uri, val baseFolderId: String?) : TransferTask
    data class DownloadFiles(val files: List<FileItem>) : TransferTask
}

/**
 * Process-scoped coordinator shared between the UI ViewModel and [TransferForegroundService].
 * Keeps transfer state & progress alive across Activity switches, screen lock, and Activity recreation.
 */
object TransferCoordinator {
    private val pendingQueue = ConcurrentLinkedQueue<TransferTask>()

    private val _activeTransfer = MutableStateFlow<ActiveTransferSnapshot?>(null)
    val activeTransfer: StateFlow<ActiveTransferSnapshot?> = _activeTransfer.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 24)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _backupProgressTick = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val backupProgressTick: SharedFlow<Unit> = _backupProgressTick.asSharedFlow()

    val isTransferRunning: Boolean
        get() = _activeTransfer.value != null || pendingQueue.isNotEmpty()

    fun enqueue(context: Context, task: TransferTask) {
        val appCtx = context.applicationContext
        pendingQueue.offer(task)
        val intent = Intent(appCtx, TransferForegroundService::class.java).apply {
            action = TransferForegroundService.ACTION_START
        }
        runCatching {
            ContextCompat.startForegroundService(appCtx, intent)
        }.onFailure {
            // Fallback to normal startService if OS already considers app foreground
            runCatching { appCtx.startService(intent) }
        }
    }

    fun cancelAll(context: Context) {
        pendingQueue.clear()
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, TransferForegroundService::class.java).apply {
            action = TransferForegroundService.ACTION_CANCEL
        }
        runCatching { appCtx.startService(intent) }
    }

    internal fun pollNextTask(): TransferTask? = pendingQueue.poll()

    internal fun clearPending() {
        pendingQueue.clear()
    }

    internal fun updateTransfer(snapshot: ActiveTransferSnapshot?) {
        _activeTransfer.value = snapshot
    }

    internal fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    internal fun emitBackupTick() {
        _backupProgressTick.tryEmit(Unit)
    }
}

/**
 * Dedicated Android `dataSync` Foreground Service that keeps Telegram backups, uploads, and downloads
 * running smoothly at full speed even when the user switches apps or locks their phone.
 */
class TransferForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.telefiles.app.action.START_TRANSFER"
        const val ACTION_CANCEL = "com.telefiles.app.action.CANCEL_TRANSFER"
        private const val WAKE_LOCK_TIMEOUT_MS = 15 * 60 * 1000L // refreshed per file
        private const val INDEX_FLUSH_INTERVAL = 10
    }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private var workerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TransferNotificationHelper.ensureChannels(this)

        if (intent?.action == ACTION_CANCEL) {
            TransferCoordinator.clearPending()
            val running = workerJob
            if (running?.isActive == true) {
                TransferCoordinator.emitMessage("Stopping transfer and saving progress...")
                running.cancel()
            } else {
                TransferCoordinator.updateTransfer(null)
                releaseLocks()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        // Always satisfy Android's startForegroundService() contract immediately
        val existing = TransferCoordinator.activeTransfer.value
        val notif = TransferNotificationHelper.buildProgressNotification(
            context = this,
            title = existing?.label ?: "Telefiles transfer",
            subtitle = existing?.fileName ?: "Preparing background transfer...",
            progress = existing?.progress ?: 0f,
            isUpload = existing?.isUpload ?: true,
            cancelPendingIntent = cancelPendingIntent(),
        )
        startInForeground(notif)

        if (workerJob?.isActive != true) {
            workerJob = serviceScope.launch {
                try {
                    acquireLocks()
                    processQueue()
                } finally {
                    TransferCoordinator.updateTransfer(null)
                    releaseLocks()
                    ServiceCompat.stopForeground(this@TransferForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS time limit safety net: flush uploaded index cleanly and stop
        TransferCoordinator.clearPending()
        workerJob?.cancel()
        serviceScope.launch {
            runCatching { TdLibManager.getInstance(applicationContext).flushCloudIndex() }
            TransferCoordinator.updateTransfer(null)
            TransferCoordinator.emitMessage("Background transfer paused by system limit · progress saved")
            releaseLocks()
            ServiceCompat.stopForeground(this@TransferForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        TransferCoordinator.updateTransfer(null)
        releaseLocks()
        serviceJob.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(notification: android.app.Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            TransferNotificationHelper.NOTIF_FOREGROUND_ID,
            notification,
            fgsType,
        )
    }

    private fun cancelPendingIntent(): PendingIntent {
        val intent = Intent(this, TransferForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        return PendingIntent.getService(
            this,
            3001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (wakeLock == null && pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Telefiles:BackgroundTransfer").apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiLock == null && wm != null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "Telefiles:BackgroundWifi").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun refreshWakeLock() {
        runCatching { wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS) }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
    }

    private fun postProgress(
        title: String,
        subtitle: String,
        progress: Float,
        isUpload: Boolean,
        force: Boolean = false,
    ) {
        TransferCoordinator.updateTransfer(ActiveTransferSnapshot(title, subtitle, progress, isUpload))
        TransferNotificationHelper.showProgress(
            context = this,
            notificationId = TransferNotificationHelper.NOTIF_FOREGROUND_ID,
            title = title,
            subtitle = subtitle,
            progress = progress,
            isUpload = isUpload,
            force = force,
            cancelPendingIntent = cancelPendingIntent(),
        )
    }

    private suspend fun ensureTdLibReady(tdlib: TdLibManager): Boolean {
        tdlib.startIfConfigured()
        return withTimeoutOrNull(25_000L) {
            while (tdlib.userProfile.value == null || !tdlib.indexLoaded.value) {
                delay(200)
            }
            true
        } ?: false
    }

    private suspend fun processQueue() {
        val tdlib = TdLibManager.getInstance(applicationContext)
        val autoUploadPrefs = AutoUploadPrefs(applicationContext)

        while (serviceScope.isActive) {
            val task = TransferCoordinator.pollNextTask() ?: break
            refreshWakeLock()

            if (!ensureTdLibReady(tdlib)) {
                TransferCoordinator.emitMessage("Waiting for Telegram connection — please try again")
                continue
            }

            when (task) {
                is TransferTask.BackupDeviceFolders -> runBackupDeviceFolders(tdlib, autoUploadPrefs, task.onlyBucketId)
                is TransferTask.UploadFiles -> runUploadFiles(tdlib, task.uris, task.targetFolderId)
                is TransferTask.UploadFolderTree -> runUploadFolderTree(tdlib, task.treeUri, task.baseFolderId)
                is TransferTask.DownloadFiles -> runDownloadFiles(tdlib, task.files)
            }
        }
    }

    private suspend fun runBackupDeviceFolders(
        tdlib: TdLibManager,
        autoUploadPrefs: AutoUploadPrefs,
        onlyBucketId: String?,
    ) {
        if (!BackupNetworkPolicy.canRunBackupNow(applicationContext, autoUploadPrefs.isMobileDataAllowed())) {
            if (autoUploadPrefs.hasActiveBackup()) {
                AutoUploadScheduler.triggerImmediateSync(applicationContext)
            }
            TransferCoordinator.emitMessage(
                "Wi-Fi required · backup will start on Wi-Fi (or enable Mobile data backup)",
            )
            return
        }

        val maxBytes = tdlib.userProfile.value?.maxFileSizeBytes ?: TelegramLimits.STANDARD_MAX_BYTES
        val freshFolders = DeviceBackupScanner.scanPictureFolders(
            context = applicationContext,
            manifest = tdlib.manifest.value,
            prefs = autoUploadPrefs,
            maxFileSizeBytes = maxBytes,
        )
        val targetFolders = freshFolders.filter { folder ->
            folder.unbackedUpPhotos > 0 &&
                if (onlyBucketId != null) folder.bucketId == onlyBucketId else folder.approved
        }
        if (targetFolders.isEmpty()) {
            TransferCoordinator.emitMessage("All approved folders are already backed up")
            TransferCoordinator.emitBackupTick()
            return
        }

        val queue = targetFolders.flatMap { folder ->
            folder.pendingItems.map { item -> folder.folderName to item }
        }

        var uploaded = 0
        var uploadedPhotos = 0
        var uploadedVideos = 0
        var lastFlushed = 0
        var pausedForWifi = false
        try {
            for ((idx, pair) in queue.withIndex()) {
                if (!BackupNetworkPolicy.canRunBackupNow(applicationContext, autoUploadPrefs.isMobileDataAllowed())) {
                    pausedForWifi = true
                    break
                }
                refreshWakeLock()
                val (exactFolderName, item) = pair
                val title = "Backing up $exactFolderName (${idx + 1}/${queue.size})"
                postProgress(title, item.displayName, 0.04f, isUpload = true, force = true)
                try {
                    val destFolderId = tdlib.ensureFolderPath(null, listOf(exactFolderName))
                    tdlib.uploadUri(
                        uri = item.uri,
                        folderId = destFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            postProgress(title, item.displayName, pct, isUpload = true)
                        },
                    )
                    autoUploadPrefs.markUploaded(item.mediaId)
                    uploaded++
                    if (item.mimeType.startsWith("video/", ignoreCase = true)) uploadedVideos++ else uploadedPhotos++
                    if (uploaded - lastFlushed >= INDEX_FLUSH_INTERVAL) {
                        runCatching { tdlib.flushCloudIndex() }
                        lastFlushed = uploaded
                        TransferCoordinator.emitBackupTick()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    TransferCoordinator.emitMessage(e.message ?: "Failed to back up ${item.displayName}")
                }
            }
        } finally {
            if (uploaded > lastFlushed) {
                withContext(NonCancellable) {
                    runCatching { tdlib.flushCloudIndex() }
                }
            }
            TransferCoordinator.emitBackupTick()
        }

        if (pausedForWifi) {
            if (autoUploadPrefs.hasActiveBackup()) {
                AutoUploadScheduler.triggerImmediateSync(applicationContext)
            }
            val pauseMsg = if (uploaded > 0) {
                "Paused on mobile data ($uploaded saved) · will resume on Wi-Fi"
            } else {
                "Waiting for Wi-Fi · backup will resume automatically"
            }
            TransferCoordinator.emitMessage(pauseMsg)
            TransferNotificationHelper.showComplete(
                context = this,
                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_DONE_ID,
                title = "Backup paused · waiting for Wi-Fi",
                message = pauseMsg,
                isUpload = true,
            )
            return
        }

        if (uploaded > 0) {
            val folderSummary = if (targetFolders.size == 1) "\"${targetFolders.first().folderName}\"" else "${targetFolders.size} folders"
            val itemSummary = when {
                uploadedPhotos > 0 && uploadedVideos > 0 ->
                    "${formatCount(uploadedPhotos, "photo")} & ${formatCount(uploadedVideos, "video")}"
                uploadedVideos > 0 -> formatCount(uploadedVideos, "video")
                else -> formatCount(uploadedPhotos, "photo")
            }
            val doneMsg = "Backed up $itemSummary to $folderSummary"
            TransferCoordinator.emitMessage(doneMsg)
            TransferNotificationHelper.showComplete(
                context = this,
                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_DONE_ID,
                title = "Folder backup complete",
                message = doneMsg,
                isUpload = true,
            )
        }
    }

    private suspend fun runUploadFiles(
        tdlib: TdLibManager,
        uris: List<Uri>,
        targetFolderId: String?,
    ) {
        if (uris.isEmpty()) return
        var uploaded = 0
        var lastFlushed = 0
        try {
            for ((idx, uri) in uris.withIndex()) {
                refreshWakeLock()
                val meta = tdlib.queryUriMeta(uri)
                val title = "Uploading ${idx + 1} of ${uris.size}"
                postProgress(title, meta.name, 0.04f, isUpload = true, force = true)
                try {
                    tdlib.uploadUri(
                        uri = uri,
                        folderId = targetFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            postProgress(title, meta.name, pct, isUpload = true)
                        },
                    )
                    uploaded++
                    if (uploaded - lastFlushed >= INDEX_FLUSH_INTERVAL) {
                        runCatching { tdlib.flushCloudIndex() }
                        lastFlushed = uploaded
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    TransferCoordinator.emitMessage(e.message ?: "Upload failed for ${meta.name}")
                }
            }
        } finally {
            if (uploaded > lastFlushed) {
                withContext(NonCancellable) {
                    runCatching { tdlib.flushCloudIndex() }
                }
            }
        }

        if (uploaded > 0) {
            val doneMsg = if (uploaded == 1) "Uploaded 1 file to Telegram Cloud" else "Uploaded $uploaded files to Telegram Cloud"
            TransferCoordinator.emitMessage(doneMsg)
            TransferNotificationHelper.showComplete(
                context = this,
                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_DONE_ID,
                title = "Upload complete",
                message = doneMsg,
                isUpload = true,
            )
        }
    }

    private suspend fun runUploadFolderTree(
        tdlib: TdLibManager,
        treeUri: Uri,
        baseFolderId: String?,
    ) {
        val rootDoc = DocumentFile.fromTreeUri(applicationContext, treeUri)
        if (rootDoc == null || !rootDoc.exists()) {
            TransferCoordinator.emitMessage("Could not access selected folder")
            return
        }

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
            TransferCoordinator.emitMessage("Created empty folder \"$topName\"")
            return
        }

        var uploaded = 0
        var lastFlushed = 0
        try {
            for ((idx, pair) in collected.withIndex()) {
                refreshWakeLock()
                val (relFolders, docFile) = pair
                val fileName = docFile.name ?: "file_${idx + 1}"
                val title = "Uploading folder (${idx + 1}/${collected.size})"
                val subtitle = "${relFolders.joinToString("/")}/$fileName"
                postProgress(title, subtitle, 0.04f, isUpload = true, force = true)
                try {
                    val destFolderId = tdlib.ensureFolderPath(baseFolderId, relFolders)
                    tdlib.uploadUri(
                        uri = docFile.uri,
                        folderId = destFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            postProgress(title, subtitle, pct, isUpload = true)
                        },
                    )
                    uploaded++
                    if (uploaded - lastFlushed >= INDEX_FLUSH_INTERVAL) {
                        runCatching { tdlib.flushCloudIndex() }
                        lastFlushed = uploaded
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    TransferCoordinator.emitMessage(e.message ?: "Failed to upload $fileName")
                }
            }
        } finally {
            if (uploaded > lastFlushed) {
                withContext(NonCancellable) {
                    runCatching { tdlib.flushCloudIndex() }
                }
            }
        }

        if (uploaded > 0) {
            val doneMsg = "Uploaded \"$topName\" ($uploaded files)"
            TransferCoordinator.emitMessage(doneMsg)
            TransferNotificationHelper.showComplete(
                context = this,
                notificationId = TransferNotificationHelper.NOTIF_UPLOAD_DONE_ID,
                title = "Folder upload complete",
                message = doneMsg,
                isUpload = true,
            )
        }
    }

    private suspend fun runDownloadFiles(
        tdlib: TdLibManager,
        files: List<FileItem>,
    ) {
        if (files.isEmpty()) return
        var savedCount = 0
        var lastSavedPath = "Downloads/Telefiles"

        for ((idx, file) in files.withIndex()) {
            refreshWakeLock()
            val title = if (files.size == 1) "Downloading from Telegram" else "Downloading ${idx + 1} of ${files.size}"
            postProgress(title, file.name, 0.04f, isUpload = false, force = true)
            try {
                lastSavedPath = tdlib.saveToDeviceDownloads(file) { pct ->
                    postProgress(title, file.name, pct, isUpload = false)
                }
                savedCount++
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val errMsg = e.message ?: "Download failed for ${file.name}"
                TransferCoordinator.emitMessage(errMsg)
                if (files.size == 1) {
                    TransferNotificationHelper.showComplete(
                        context = this,
                        notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_DONE_ID,
                        title = "Download failed",
                        message = errMsg,
                        isUpload = false,
                        isError = true,
                    )
                }
            }
        }

        if (savedCount > 0) {
            val msg = if (files.size == 1) {
                "Saved to $lastSavedPath"
            } else {
                "Saved $savedCount file${if (savedCount == 1) "" else "s"} to Downloads/Telefiles"
            }
            TransferCoordinator.emitMessage(msg)
            TransferNotificationHelper.showComplete(
                context = this,
                notificationId = TransferNotificationHelper.NOTIF_DOWNLOAD_DONE_ID,
                title = "Download complete",
                message = if (files.size == 1) "Saved ${files.first().name} to $lastSavedPath" else msg,
                isUpload = false,
            )
        }
    }
}
