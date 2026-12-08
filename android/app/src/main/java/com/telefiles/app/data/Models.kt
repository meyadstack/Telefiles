package com.telefiles.app.data

import kotlinx.serialization.Serializable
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
        String.format("%.1f %s", value, units[exp])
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

@Serializable
data class StoredFolderRecord(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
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
    val telegramMessageId: Long, // Canonical unshifted Telegram server message ID (shared with Web GramJS)
    val createdAt: String = "",
    val updatedAt: String = "",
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
