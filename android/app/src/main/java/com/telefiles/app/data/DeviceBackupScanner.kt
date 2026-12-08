package com.telefiles.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object DeviceBackupScanner {

    /**
     * Scans BOTH photos AND videos across device folders and merges them into the exact same folder
     * (`bucketId` / `BUCKET_DISPLAY_NAME`) so photos and videos from the same phone folder back up
     * together into one matching Telegram Cloud folder (never creating separate video folders).
     */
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

        val itemsByBucket = LinkedHashMap<String, MutableList<DevicePhotoItem>>()
        val bucketNames = HashMap<String, String>()
        val seenMediaIds = HashSet<Long>()

        fun scanCollection(collectionUri: Uri, defaultMime: String) {
            val projection = buildList {
                add(MediaStore.MediaColumns._ID)
                add(MediaStore.MediaColumns.DISPLAY_NAME)
                add(MediaStore.MediaColumns.SIZE)
                add(MediaStore.MediaColumns.MIME_TYPE)
                add(MediaStore.MediaColumns.BUCKET_ID)
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.DATE_TAKEN)
                add(MediaStore.MediaColumns.DATE_MODIFIED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.MediaColumns.IS_PENDING)
                }
            }.toTypedArray()

            val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

            runCatching {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    null,
                    null,
                    sortOrder,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                    val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                    val dateTakenCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                    val dateModCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                    } else {
                        -1
                    }

                    while (cursor.moveToNext()) {
                        if (pendingCol >= 0 && !cursor.isNull(pendingCol) && cursor.getInt(pendingCol) != 0) {
                            continue // Skip files still being written/recorded
                        }
                        val id = cursor.getLong(idCol)
                        if (!seenMediaIds.add(id)) continue

                        val size = cursor.getLong(sizeCol)
                        if (size <= 0L || size > maxFileSizeBytes) continue

                        val displayName = cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: continue
                        val mime = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() } ?: defaultMime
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

                        val contentUri = ContentUris.withAppendedId(collectionUri, id)
                        val item = DevicePhotoItem(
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

                        bucketNames.putIfAbsent(bucketId, folderName)
                        itemsByBucket.getOrPut(bucketId) { mutableListOf() }.add(item)
                    }
                }
            }
        }

        // Scan BOTH Images and Videos into the exact same bucketId groups (no separate video folders!)
        scanCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/jpeg")
        scanCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/mp4")

        itemsByBucket.map { (bucketId, list) ->
            val sorted = list.sortedWith(
                compareByDescending<DevicePhotoItem> { it.dateTakenMs }
                    .thenByDescending { it.displayName },
            )
            val pending = sorted.filter { !it.isBackedUp }
            // Prefer an image URI for the crisp folder cover preview if the folder has both photos and videos
            val coverUri = sorted.firstOrNull { it.mimeType.startsWith("image/", ignoreCase = true) }?.uri
                ?: sorted.firstOrNull()?.uri
            DeviceFolderBackupStatus(
                bucketId = bucketId,
                folderName = bucketNames[bucketId] ?: "Pictures",
                totalPhotos = sorted.size,
                backedUpPhotos = sorted.size - pending.size,
                unbackedUpPhotos = pending.size,
                unbackedUpBytes = pending.sumOf { it.size },
                latestThumbUri = coverUri,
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
