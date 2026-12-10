package com.telefiles.app.data

import android.content.ContentUris
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

data class AutoUploadSettings(
    val enabled: Boolean = false,
    val targetFolderId: String? = null,
    val targetFolderName: String = "Camera Uploads",
    val uploadedCount: Int = 0,
    val sinceEpochSec: Long = 0L,
    val approvedBuckets: Set<String> = emptySet(),
    val allowMobileData: Boolean = false,
)

object BackupNetworkPolicy {
    /**
     * Returns true when the active network is Wi-Fi / Ethernet (non-cellular) with internet capability.
     * Returns false when on mobile/cellular data (including VPN over cellular) or offline.
     */
    fun isWifiConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        if (isCellular) return false
        val isWifiOrEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        return isWifiOrEthernet || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun isAnyInternetConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun canRunBackupNow(context: Context, allowMobileData: Boolean): Boolean {
        return if (allowMobileData) isAnyInternetConnected(context) else isWifiConnected(context)
    }

    fun requiredWorkManagerNetworkType(allowMobileData: Boolean): NetworkType {
        return if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED
    }
}

class AutoUploadPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("telefiles_auto_upload", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_FOLDER_ID = "folder_id"
        private const val KEY_FOLDER_NAME = "folder_name"
        private const val KEY_SINCE_SEC = "since_sec"
        private const val KEY_UPLOADED_IDS = "uploaded_media_ids"
        private const val KEY_UPLOADED_COUNT = "uploaded_count"
        private const val KEY_APPROVED_BUCKETS = "approved_bucket_ids"
        private const val KEY_ALLOW_MOBILE_DATA = "allow_mobile_data"
        const val WORK_NAME = "telefiles_auto_upload_photos"
    }

    fun getSettings(): AutoUploadSettings = AutoUploadSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        targetFolderId = prefs.getString(KEY_FOLDER_ID, null),
        targetFolderName = prefs.getString(KEY_FOLDER_NAME, "Camera Uploads") ?: "Camera Uploads",
        uploadedCount = prefs.getInt(KEY_UPLOADED_COUNT, 0),
        sinceEpochSec = prefs.getLong(KEY_SINCE_SEC, 0L),
        approvedBuckets = getApprovedBuckets(),
        allowMobileData = isMobileDataAllowed(),
    )

    fun isMobileDataAllowed(): Boolean = prefs.getBoolean(KEY_ALLOW_MOBILE_DATA, false)

    fun setMobileDataAllowed(allowed: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_MOBILE_DATA, allowed).apply()
    }

    fun hasActiveBackup(): Boolean = prefs.getBoolean(KEY_ENABLED, false) || getApprovedBuckets().isNotEmpty()

    fun getApprovedBuckets(): Set<String> {
        return prefs.getStringSet(KEY_APPROVED_BUCKETS, emptySet())?.toSet() ?: emptySet()
    }

    fun setBucketApproved(bucketId: String, approved: Boolean) {
        val next = getApprovedBuckets().toMutableSet()
        if (approved) next.add(bucketId) else next.remove(bucketId)
        prefs.edit().putStringSet(KEY_APPROVED_BUCKETS, next).apply()
    }

    fun setEnabled(enabled: Boolean, folderId: String?, folderName: String) {
        val currentSince = prefs.getLong(KEY_SINCE_SEC, 0L)
        val since = if (enabled && currentSince == 0L) System.currentTimeMillis() / 1000L else currentSince
        prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_FOLDER_ID, folderId)
            .putString(KEY_FOLDER_NAME, folderName)
            .putLong(KEY_SINCE_SEC, if (enabled) since else 0L)
            .apply()
    }

    fun setTargetFolder(folderId: String?, folderName: String) {
        prefs.edit()
            .putString(KEY_FOLDER_ID, folderId)
            .putString(KEY_FOLDER_NAME, folderName)
            .apply()
    }

    fun isAlreadyUploaded(mediaId: Long): Boolean {
        val set = prefs.getStringSet(KEY_UPLOADED_IDS, emptySet()) ?: emptySet()
        return mediaId.toString() in set
    }

    fun markUploaded(mediaId: Long) {
        val existing = prefs.getStringSet(KEY_UPLOADED_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (existing.add(mediaId.toString())) {
            val trimmed = if (existing.size > 5000) {
                existing.mapNotNull { it.toLongOrNull() }.sortedDescending().take(5000).map { it.toString() }.toSet()
            } else {
                existing
            }
            val nextCount = prefs.getInt(KEY_UPLOADED_COUNT, 0) + 1
            prefs.edit()
                .putStringSet(KEY_UPLOADED_IDS, trimmed)
                .putInt(KEY_UPLOADED_COUNT, nextCount)
                .apply()
        }
    }
}

object AutoUploadScheduler {
    fun scheduleMediaObserver(context: Context) {
        val allowMobileData = AutoUploadPrefs(context).isMobileDataAllowed()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(BackupNetworkPolicy.requiredWorkManagerNetworkType(allowMobileData))
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(2, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(10, TimeUnit.SECONDS)
            .build()

        val request = OneTimeWorkRequestBuilder<AutoUploadWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            AutoUploadPrefs.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun triggerImmediateSync(context: Context) {
        val allowMobileData = AutoUploadPrefs(context).isMobileDataAllowed()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(BackupNetworkPolicy.requiredWorkManagerNetworkType(allowMobileData))
            .build()

        val request = OneTimeWorkRequestBuilder<AutoUploadWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "${AutoUploadPrefs.WORK_NAME}_now",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(AutoUploadPrefs.WORK_NAME)
        WorkManager.getInstance(context).cancelUniqueWork("${AutoUploadPrefs.WORK_NAME}_now")
    }
}

class AutoUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private suspend fun promoteToForeground(title: String, subtitle: String, progress: Float) {
        val notif = TransferNotificationHelper.buildProgressNotification(
            context = applicationContext,
            title = title,
            subtitle = subtitle,
            progress = progress,
            isUpload = true,
        )
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                TransferNotificationHelper.NOTIF_AUTO_UPLOAD_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(TransferNotificationHelper.NOTIF_AUTO_UPLOAD_ID, notif)
        }
        runCatching { setForeground(info) }
    }

    override suspend fun doWork(): Result {
        // Avoid duplicating work while a foreground backup/upload is already running
        if (TransferCoordinator.isTransferRunning) return Result.success()

        val prefs = AutoUploadPrefs(applicationContext)
        val settings = prefs.getSettings()
        val approvedBuckets = settings.approvedBuckets
        if (!settings.enabled && approvedBuckets.isEmpty()) return Result.success()

        // Respect Wi-Fi-only backup preference before starting any transfer
        if (!BackupNetworkPolicy.canRunBackupNow(applicationContext, prefs.isMobileDataAllowed())) {
            AutoUploadScheduler.scheduleMediaObserver(applicationContext)
            return Result.retry()
        }

        val tdlib = TdLibManager.getInstance(applicationContext)
        tdlib.startIfConfigured()

        val ready = withTimeoutOrNull(20_000L) {
            while (tdlib.userProfile.value == null || !tdlib.indexLoaded.value) {
                delay(250)
            }
            true
        } ?: false

        val user = tdlib.userProfile.value
        if (!ready || user == null) {
            return Result.success()
        }

        var uploadedCount = 0
        var lastFlushed = 0
        var hasMorePending = false
        var pausedForWifi = false

        // 1. Back up unbacked-up pictures from user-approved device folders using the EXACT folder name!
        if (approvedBuckets.isNotEmpty()) {
            val folders = DeviceBackupScanner.scanPictureFolders(
                context = applicationContext,
                manifest = tdlib.manifest.value,
                prefs = prefs,
                maxFileSizeBytes = user.maxFileSizeBytes,
            ).filter { it.approved && it.pendingItems.isNotEmpty() }

            val allItems = folders.flatMap { folder ->
                folder.pendingItems.map { item -> folder.folderName to item }
            }
            val batch = allItems.take(200)
            if (allItems.size > batch.size) hasMorePending = true

            if (batch.isNotEmpty()) {
                promoteToForeground("Backing up photos & videos", "Starting background backup...", 0.04f)
            }

            for ((idx, pair) in batch.withIndex()) {
                if (!BackupNetworkPolicy.canRunBackupNow(applicationContext, prefs.isMobileDataAllowed())) {
                    pausedForWifi = true
                    break
                }
                val (exactFolderName, photo) = pair
                val title = "Backing up $exactFolderName (${idx + 1}/${batch.size})"
                TransferNotificationHelper.showProgress(
                    context = applicationContext,
                    notificationId = TransferNotificationHelper.NOTIF_AUTO_UPLOAD_ID,
                    title = title,
                    subtitle = photo.displayName,
                    progress = 0.05f,
                    isUpload = true,
                    force = true,
                )
                val ok = runCatching {
                    val destFolderId = tdlib.ensureFolderPath(null, listOf(exactFolderName))
                    tdlib.uploadUri(
                        uri = photo.uri,
                        folderId = destFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            TransferNotificationHelper.showProgress(
                                context = applicationContext,
                                notificationId = TransferNotificationHelper.NOTIF_AUTO_UPLOAD_ID,
                                title = title,
                                subtitle = photo.displayName,
                                progress = pct,
                                isUpload = true,
                            )
                        },
                    )
                }.isSuccess

                if (ok) {
                    prefs.markUploaded(photo.mediaId)
                    uploadedCount++
                    if (uploadedCount - lastFlushed >= 10) {
                        runCatching { tdlib.flushCloudIndex() }
                        lastFlushed = uploadedCount
                    }
                }
            }
        }

        // 2. Also handle general new-photo & new-video Auto-Upload into the EXACT SAME destination folder
        if (settings.enabled && !pausedForWifi) {
            val targetFolderId = ensureTargetFolder(tdlib, prefs, settings)
            val sinceSec = settings.sinceEpochSec

            val cloudNameSizeKeys = tdlib.manifest.value.files.map {
                "${it.name.trim().lowercase()}|${it.size}"
            }.toHashSet()

            val pendingMedia = mutableListOf<Triple<Long, Uri, Long>>() // (mediaId, contentUri, dateAdded)
            val seenIds = HashSet<Long>()

            fun collectNewMedia(collectionUri: Uri) {
                val projection = buildList {
                    add(MediaStore.MediaColumns._ID)
                    add(MediaStore.MediaColumns.DISPLAY_NAME)
                    add(MediaStore.MediaColumns.DATE_ADDED)
                    add(MediaStore.MediaColumns.SIZE)
                    add(MediaStore.MediaColumns.BUCKET_ID)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        add(MediaStore.MediaColumns.IS_PENDING)
                    }
                }.toTypedArray()
                val selection = "${MediaStore.MediaColumns.DATE_ADDED} >= ?"
                val selectionArgs = arrayOf(sinceSec.toString())
                val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} ASC"

                runCatching {
                    applicationContext.contentResolver.query(
                        collectionUri,
                        projection,
                        selection,
                        selectionArgs,
                        sortOrder,
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                        val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                        val bucketCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
                        val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                        } else {
                            -1
                        }
                        while (cursor.moveToNext()) {
                            if (pendingCol >= 0 && !cursor.isNull(pendingCol) && cursor.getInt(pendingCol) != 0) continue
                            val id = cursor.getLong(idCol)
                            if (!seenIds.add(id)) continue
                            val size = cursor.getLong(sizeCol)
                            val bId = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                            // Skip buckets already handled via exact-folder-name approved backup above
                            if (bId != null && bId in approvedBuckets) continue
                            val name = if (nameCol >= 0) cursor.getString(nameCol)?.trim()?.lowercase() else null
                            val alreadyInCloud = name != null && "$name|$size" in cloudNameSizeKeys
                            if (size > 0L && size <= user.maxFileSizeBytes && !prefs.isAlreadyUploaded(id) && !alreadyInCloud) {
                                val added = cursor.getLong(addedCol)
                                pendingMedia.add(Triple(id, ContentUris.withAppendedId(collectionUri, id), added))
                            }
                        }
                    }
                }
            }

            collectNewMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            collectNewMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            pendingMedia.sortBy { it.third }

            val batch = pendingMedia.take(100)
            if (pendingMedia.size > batch.size) hasMorePending = true
            if (batch.isNotEmpty() && uploadedCount == 0) {
                promoteToForeground("Auto-uploading media", "Starting background backup...", 0.04f)
            }
            for ((idx, triple) in batch.withIndex()) {
                if (!BackupNetworkPolicy.canRunBackupNow(applicationContext, prefs.isMobileDataAllowed())) {
                    pausedForWifi = true
                    break
                }
                val (mediaId, contentUri, _) = triple
                val meta = tdlib.queryUriMeta(contentUri)
                val title = "Auto-uploading media (${idx + 1}/${batch.size})"
                TransferNotificationHelper.showProgress(
                    context = applicationContext,
                    notificationId = TransferNotificationHelper.NOTIF_AUTO_UPLOAD_ID,
                    title = title,
                    subtitle = meta.name,
                    progress = 0.05f,
                    isUpload = true,
                    force = true,
                )
                val ok = runCatching {
                    tdlib.uploadUri(
                        uri = contentUri,
                        folderId = targetFolderId,
                        saveIndexImmediately = false,
                        onProgress = { pct ->
                            TransferNotificationHelper.showProgress(
                                context = applicationContext,
                                notificationId = TransferNotificationHelper.NOTIF_AUTO_UPLOAD_ID,
                                title = title,
                                subtitle = meta.name,
                                progress = pct,
                                isUpload = true,
                            )
                        },
                    )
                }.isSuccess

                if (ok) {
                    prefs.markUploaded(mediaId)
                    uploadedCount++
                    if (uploadedCount - lastFlushed >= 10) {
                        runCatching { tdlib.flushCloudIndex() }
                        lastFlushed = uploadedCount
                    }
                }
            }
        }

        if (uploadedCount > lastFlushed) {
            runCatching { tdlib.flushCloudIndex() }
        }
        if (pausedForWifi) {
            if (uploadedCount > 0) {
                TransferCoordinator.emitBackupTick()
            }
            TransferNotificationHelper.showComplete(
                context = applicationContext,
                notificationId = TransferNotificationHelper.NOTIF_AUTO_UPLOAD_DONE_ID,
                title = "Backup paused · waiting for Wi-Fi",
                message = if (uploadedCount > 0) {
                    "Saved $uploadedCount item${if (uploadedCount == 1) "" else "s"}. Remaining items will resume automatically on Wi-Fi."
                } else {
                    "Backup will resume automatically once Wi-Fi is connected."
                },
                isUpload = true,
            )
            if (prefs.hasActiveBackup()) {
                AutoUploadScheduler.triggerImmediateSync(applicationContext)
                AutoUploadScheduler.scheduleMediaObserver(applicationContext)
            }
            return Result.success()
        }
        if (uploadedCount > 0) {
            TransferCoordinator.emitBackupTick()
            TransferNotificationHelper.showComplete(
                context = applicationContext,
                notificationId = TransferNotificationHelper.NOTIF_AUTO_UPLOAD_DONE_ID,
                title = "Media backup complete",
                message = "Backed up $uploadedCount item${if (uploadedCount == 1) "" else "s"} to Telegram Cloud.",
                isUpload = true,
            )
        }

        if (hasMorePending && prefs.hasActiveBackup()) {
            AutoUploadScheduler.triggerImmediateSync(applicationContext)
        } else if (prefs.hasActiveBackup()) {
            AutoUploadScheduler.scheduleMediaObserver(applicationContext)
        }
        return Result.success()
    }

    private suspend fun ensureTargetFolder(
        tdlib: TdLibManager,
        prefs: AutoUploadPrefs,
        settings: AutoUploadSettings,
    ): String? {
        if (!settings.targetFolderId.isNullOrBlank()) {
            return settings.targetFolderId
        }
        val existing = tdlib.manifest.value.folders.firstOrNull {
            it.parentId == null && it.name.equals("Camera Uploads", ignoreCase = true)
        }
        if (existing != null) {
            prefs.setTargetFolder(existing.id, existing.name)
            return existing.id
        }
        val created = runCatching { tdlib.createFolder("Camera Uploads", null) }.getOrNull()
        if (created != null) {
            prefs.setTargetFolder(created.id, created.name)
            return created.id
        }
        return null
    }
}
