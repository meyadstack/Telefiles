package com.telefiles.app.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object DeviceBackupScanner {

    suspend fun scanPictureFolders(
        context: Context,
        manifest: CloudIndexManifest,
        prefs: AutoUploadPrefs,
        maxFileSizeBytes: Long = TelegramLimits.STANDARD_MAX_BYTES,
    ): List<DeviceFolderBackupStatus> = withContext(Dispatchers.IO) {
        val approvedBuckets = prefs.getApprovedBuckets()

        // Build fast lookup sets of files already stored in Telegram Cloud
        val cloudNameSizeKeys = HashSet<String>(manifest.files.size * 2)
        val cloudFolderAndNameKeys = HashSet<String>(manifest.files.size * 2)
        val folderNameById = manifest.folders.associate { it.id to it.name.trim().lowercase() }

        for (rec in manifest.files) {
            val lowerName = rec.name.trim().lowercase()
            cloudNameSizeKeys.add("$lowerName|${rec.size}")
            val parentFolderName = rec.folderId?.let { folderNameById[it] }
            if (!parentFolderName.isNullOrBlank()) {
                cloudFolderAndNameKeys.add("$parentFolderName|$lowerName")
            }
        }

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        val itemsByBucket = LinkedHashMap<String, MutableList<DevicePhotoItem>>()
        val bucketNames = HashMap<String, String>()

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val dateTakenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val dateModCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L || size > maxFileSizeBytes) continue

                    val displayName = cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: continue
                    val mime = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() } ?: "image/jpeg"
                    val bucketId = cursor.getString(bucketIdCol)?.takeIf { it.isNotBlank() } ?: "root"
                    val folderName = cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: "Pictures"

                    val rawTaken = if (dateTakenCol >= 0 && !cursor.isNull(dateTakenCol)) cursor.getLong(dateTakenCol) else 0L
                    val rawMod = if (dateModCol >= 0 && !cursor.isNull(dateModCol)) cursor.getLong(dateModCol) * 1000L else 0L
                    val dateMs = when {
                        rawTaken > 0L -> rawTaken
                        rawMod > 0L -> rawMod
                        else -> parseFilenameTimestampMs(displayName) ?: 0L
                    }

                    val lowerName = displayName.trim().lowercase()
                    val lowerFolder = folderName.trim().lowercase()
                    val isBackedUp = prefs.isAlreadyUploaded(id) ||
                        "$lowerName|$size" in cloudNameSizeKeys ||
                        "$lowerFolder|$lowerName" in cloudFolderAndNameKeys

                    val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    val photo = DevicePhotoItem(
                        mediaId = id,
                        uri = contentUri,
                        displayName = displayName,
                        size = size,
                        mimeType = mime,
                        bucketId = bucketId,
                        folderName = folderName,
                        dateTakenMs = dateMs,
                        isBackedUp = isBackedUp,
                    )

                    bucketNames[bucketId] = folderName
                    itemsByBucket.getOrPut(bucketId) { mutableListOf() }.add(photo)
                }
            }
        }

        itemsByBucket.map { (bucketId, list) ->
            val sorted = list.sortedWith(
                compareByDescending<DevicePhotoItem> { it.dateTakenMs }
                    .thenByDescending { it.displayName },
            )
            val pending = sorted.filter { !it.isBackedUp }
            DeviceFolderBackupStatus(
                bucketId = bucketId,
                folderName = bucketNames[bucketId] ?: "Pictures",
                totalPhotos = sorted.size,
                backedUpPhotos = sorted.size - pending.size,
                unbackedUpPhotos = pending.size,
                unbackedUpBytes = pending.sumOf { it.size },
                latestThumbUri = sorted.firstOrNull()?.uri,
                approved = bucketId in approvedBuckets,
                pendingItems = pending,
            )
        }.sortedWith(
            compareByDescending<DeviceFolderBackupStatus> { it.unbackedUpPhotos > 0 }
                .thenByDescending { it.approved }
                .thenByDescending { it.unbackedUpPhotos }
                .thenBy { it.folderName.lowercase() },
        )
    }
}
