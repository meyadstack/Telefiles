package com.telefiles.app.data

import android.net.Uri
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object TelegramLimits {
    const val STANDARD_MAX_BYTES: Long = 2000L * 1024L * 1024L // 2,000 MiB (~2.09 GB)
    const val PREMIUM_MAX_BYTES: Long = 4000L * 1024L * 1024L  // 4,000 MiB (~4.19 GB)

    fun formatLimitLabel(maxBytes: Long): String {
        return if (maxBytes >= PREMIUM_MAX_BYTES) "4 GB" else "2 GB"
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val exp = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    val value = bytes / 1024.0.pow(exp.toDouble())
    return if (value >= 10.0 || exp == 0) {
        "${value.toInt()} ${units[exp]}"
    } else {
        String.format(Locale.US, "%.1f %s", value, units[exp])
    }
}

fun formatCount(count: Int, singular: String, plural: String = "${singular}s"): String {
    return "$count ${if (count == 1) singular else plural}"
}

fun classifyMediaKind(mimeType: String, fileName: String): String {
    val lowerMime = mimeType.lowercase()
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when {
        lowerMime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "bmp", "heic", "heif") -> "image"
        lowerMime.startsWith("video/") || ext in setOf("mp4", "webm", "mov", "mkv", "avi", "m4v", "3gp") -> "video"
        lowerMime.startsWith("audio/") || ext in setOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus") -> "audio"
        ext in setOf("zip", "tar", "gz", "rar", "7z") || lowerMime.contains("zip") || lowerMime.contains("compressed") -> "archive"
        ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json") ||
            lowerMime == "application/pdf" || lowerMime.startsWith("text/") -> "document"
        else -> "other"
    }
}

// --- Smart Photo/File Date & Time Parsing and Formatting ---

private val FULL_DATETIME_REGEX = Regex(
    """(?:^|[^0-9])(20\d{2}|19\d{2})[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\d|3[01])[-_ T.]([01]\d|2[0-3])[-_.:]?([0-5]\d)[-_.:]?([0-5]\d)(?:[^0-9]|$)""",
)

private val WHATSAPP_DATE_REGEX = Regex(
    """(?:IMG|VID)[-_](20\d{2}|19\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])[-_]WA(\d{1,5})""",
    RegexOption.IGNORE_CASE,
)

private val DATE_ONLY_REGEX = Regex(
    """(?:^|[^0-9])(20\d{2}|19\d{2})[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\d|3[01])(?:[^0-9]|$)""",
)

private val DATE_HEADER_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
private val DATETIME_SHORT_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.getDefault())

fun parseIsoEpochMs(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return runCatching { Instant.parse(iso.trim()).toEpochMilli() }.getOrNull()
}

fun parseFilenameTimestampMs(fileName: String): Long? {
    val zone = ZoneId.systemDefault()
    val isPixelUtc = fileName.startsWith("PXL_", ignoreCase = true)

    FULL_DATETIME_REGEX.find(fileName)?.let { m ->
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val hour = m.groupValues[4].toInt()
        val min = m.groupValues[5].toInt()
        val sec = m.groupValues[6].toInt()
        return runCatching {
            val ldt = LocalDateTime.of(year, month, day, hour, min, sec)
            if (isPixelUtc) {
                ldt.atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
            } else {
                ldt.atZone(zone).toInstant().toEpochMilli()
            }
        }.getOrNull()
    }

    WHATSAPP_DATE_REGEX.find(fileName)?.let { m ->
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val seq = m.groupValues[4].toIntOrNull()?.coerceIn(0, 86000) ?: 0
        return runCatching {
            LocalDateTime.of(year, month, day, 0, 0, 0)
                .plusSeconds(seq.toLong())
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    DATE_ONLY_REGEX.find(fileName)?.let { m ->
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        return runCatching {
            LocalDateTime.of(year, month, day, 12, 0, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    return null
}

fun resolveEffectiveTimestampMs(takenAt: String?, fileName: String, createdAt: String?): Long {
    parseIsoEpochMs(takenAt)?.let { return it }
    parseFilenameTimestampMs(fileName)?.let { return it }
    parseIsoEpochMs(createdAt)?.let { return it }
    return 0L
}

fun formatDateHeader(epochMs: Long): String {
    if (epochMs <= 0L) return "Earlier"
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DATE_HEADER_FORMAT)
    }
}

fun formatDateTimeShort(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return Instant.ofEpochMilli(epochMs)
        .atZone(ZoneId.systemDefault())
        .format(DATETIME_SHORT_FORMAT)
}

// --- Domain Models ---

data class UserProfile(
    val id: String,
    val phone: String,
    val firstName: String,
    val lastName: String? = null,
    val username: String? = null,
    val telegramUserId: String,
    val isPremium: Boolean = false,
    val maxFileSizeBytes: Long = TelegramLimits.STANDARD_MAX_BYTES,
    val storageChannelTitle: String = "Telefiles Cloud",
    val storageChannelId: Long = 0L,
)

data class StorageStats(
    val totalFiles: Int = 0,
    val totalFolders: Int = 0,
    val totalBytes: Long = 0L,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
)

enum class FileCategoryFilter(val key: String, val label: String) {
    ALL("all", "All"),
    IMAGE("image", "Photos"),
    VIDEO("video", "Videos"),
    DOCUMENT("document", "Documents"),
    AUDIO("audio", "Audio"),
    ARCHIVE("archive", "Archives"),
    OTHER("other", "Other"),
}

@Serializable
data class StoredFolderRecord(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val isHidden: Boolean = false,
)

@Serializable
data class StoredFileRecord(
    val id: String,
    val folderId: String? = null,
    val name: String,
    val mimeType: String,
    val size: Long,
    val mediaKind: String,
    val width: Int? = null,
    val height: Int? = null,
    val telegramMessageId: Long,
    val createdAt: String = "",
    val updatedAt: String = "",
    val takenAt: String? = null,
)

@Serializable
data class CloudIndexManifest(
    val version: Int = 2,
    val updatedAt: String = "",
    val folders: List<StoredFolderRecord> = emptyList(),
    val files: List<StoredFileRecord> = emptyList(),
)

data class FolderItem(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val fileCount: Int = 0,
    val subfolderCount: Int = 0,
    val mediaCount: Int = 0,
    val totalBytes: Long = 0L,
    val isHidden: Boolean = false,
)

data class BreadcrumbItem(
    val id: String? = null,
    val name: String,
)

data class FileItem(
    val id: String,
    val folderId: String? = null,
    val name: String,
    val mimeType: String,
    val size: Long,
    val mediaKind: String,
    val width: Int? = null,
    val height: Int? = null,
    val telegramMessageId: Long,
    val createdAt: String = "",
    val updatedAt: String = "",
    val takenAt: String? = null,
    val effectiveTimestampMs: Long = resolveEffectiveTimestampMs(takenAt, name, createdAt),
    val folderNameHint: String? = null,
)

data class GalleryFolderSummary(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val fileCount: Int = 0,
    val subfolderCount: Int = 0,
    val mediaCount: Int = 0,
    val totalBytes: Long = 0L,
    val previewFiles: List<FileItem> = emptyList(),
    val isHidden: Boolean = false,
)

data class TelegramApiCreds(
    val apiId: Int,
    val apiHash: String,
)

data class UpdateReleaseInfo(
    val versionTag: String,
    val title: String,
    val notes: String,
    val apkDownloadUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val isNewer: Boolean,
)

data class DevicePhotoItem(
    val mediaId: Long,
    val uri: Uri,
    val displayName: String,
    val size: Long,
    val mimeType: String,
    val bucketId: String,
    val folderName: String,
    val dateTakenMs: Long,
    val isBackedUp: Boolean,
)

data class DeviceFolderBackupStatus(
    val bucketId: String,
    val folderName: String,
    val totalPhotos: Int,
    val backedUpPhotos: Int,
    val unbackedUpPhotos: Int,
    val unbackedUpBytes: Long,
    val latestThumbUri: Uri?,
    val approved: Boolean,
    val pendingItems: List<DevicePhotoItem>,
)
