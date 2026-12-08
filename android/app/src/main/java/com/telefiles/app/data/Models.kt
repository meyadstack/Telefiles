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

@Serializable
data class UserProfile(
    val id: String,
    val phone: String,
    val firstName: String,
    val lastName: String? = null,
    val username: String? = null,
    val telegramUserId: String,
    val isPremium: Boolean = false,
    val maxFileSizeBytes: Long = TelegramLimits.STANDARD_MAX_BYTES,
    val storageMode: String = "telegram",
    val storageChannelTitle: String? = null,
    val storageChannelId: String? = null,
    val createdAt: String = "",
)

@Serializable
data class StorageStats(
    val totalFiles: Int = 0,
    val totalFolders: Int = 0,
    val totalBytes: Long = 0L,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
)

@Serializable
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

@Serializable
data class BreadcrumbItem(
    val id: String? = null,
    val name: String,
)

@Serializable
data class FileItem(
    val id: String,
    val folderId: String? = null,
    val name: String,
    val mimeType: String,
    val size: Long,
    val mediaKind: String,
    val width: Int? = null,
    val height: Int? = null,
    val hasThumbnail: Boolean = false,
    val storageMode: String = "telegram",
    val telegramMessageId: Long? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class GalleryFolderSummary(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val fileCount: Int = 0,
    val subfolderCount: Int = 0,
    val mediaCount: Int = 0,
    val totalBytes: Long = 0L,
    val previewFiles: List<FileItem> = emptyList(),
)

@Serializable
data class AuthConfigResponse(
    val telegramConfigured: Boolean = false,
    val apiIdPreview: String? = null,
    val sandboxAvailable: Boolean = true,
    val maxFileSizeStandardBytes: Long = TelegramLimits.STANDARD_MAX_BYTES,
    val maxFileSizePremiumBytes: Long = TelegramLimits.PREMIUM_MAX_BYTES,
)

@Serializable
data class SendCodeResponse(
    val loginToken: String,
    val phoneNumber: String,
    val isCodeViaApp: Boolean = false,
    val mode: String = "telegram",
    val sandboxHint: String? = null,
)

@Serializable
data class VerifyAuthResponse(
    val status: String,
    val passwordHint: String? = null,
    val user: UserProfile? = null,
    val stats: StorageStats? = null,
)

@Serializable
data class MeResponse(
    val user: UserProfile,
    val stats: StorageStats,
)

@Serializable
data class FolderContentsResponse(
    val folder: FolderItem? = null,
    val breadcrumbs: List<BreadcrumbItem> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val files: List<FileItem> = emptyList(),
    val stats: StorageStats = StorageStats(),
)

@Serializable
data class GalleryResponse(
    val folder: FolderItem? = null,
    val breadcrumbs: List<BreadcrumbItem> = emptyList(),
    val subfolders: List<GalleryFolderSummary> = emptyList(),
    val media: List<FileItem> = emptyList(),
    val allFolders: List<FolderItem> = emptyList(),
)

@Serializable
data class FolderTreeResponse(
    val folders: List<FolderItem> = emptyList(),
    val stats: StorageStats = StorageStats(),
)

@Serializable
data class UploadFilesResponse(
    val files: List<FileItem> = emptyList(),
    val stats: StorageStats = StorageStats(),
)

@Serializable
data class ApiErrorBody(
    val error: String? = null,
    val code: String? = null,
    val needsCredentials: Boolean? = null,
)

@Serializable
data class QrStartResponse(
    val qrId: String,
    val qrUrl: String,
    val expiresAt: String = "",
    val mode: String = "telegram",
)

@Serializable
data class QrStatusResponse(
    val status: String,
    val qrUrl: String? = null,
    val expiresAt: String? = null,
    val loginToken: String? = null,
    val passwordHint: String? = null,
    val user: UserProfile? = null,
    val stats: StorageStats? = null,
)

@Serializable
data class ShareLinkItem(
    val id: String,
    val token: String,
    val targetType: String,
    val targetId: String,
    val targetName: String,
    val expiresAt: String? = null,
    val downloadCount: Int = 0,
    val createdAt: String = "",
)

@Serializable
data class ShareResponse(
    val share: ShareLinkItem,
)

@Serializable
data class CreateFolderResponse(
    val folder: FolderItem,
    val stats: StorageStats? = null,
)

