package com.telefiles.app.data

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DeviceStorageBreakdown(
    val measured: Boolean = false,
    val deviceTotalBytes: Long = 0L,
    val deviceFreeBytes: Long = 0L,
    val telefilesTotalBytes: Long = 0L,
    val telefilesMediaCacheBytes: Long = 0L,
    val telefilesAppAndDbBytes: Long = 0L,
    val telegramInstalled: Boolean = false,
    val telegramLabel: String = "Telegram",
    val telegramUsageAccessGranted: Boolean = false,
    val telegramTotalBytes: Long = 0L,
    val telegramAppAndDataBytes: Long = 0L,
    val telegramCacheBytes: Long = 0L,
) {
    val deviceUsedBytes: Long
        get() = (deviceTotalBytes - deviceFreeBytes).coerceAtLeast(0L)

    val combinedAppsBytes: Long
        get() = telefilesTotalBytes + if (telegramInstalled && telegramUsageAccessGranted) telegramTotalBytes else 0L
}

object DeviceStorageAnalyzer {

    private val TELEGRAM_PACKAGES = listOf(
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X",
        "org.telegram.plus" to "Plus Messenger",
    )

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    suspend fun measure(context: Context): DeviceStorageBreakdown = withContext(Dispatchers.IO) {
        // 1. Device /data partition totals
        val statFs = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val deviceTotal = statFs?.totalBytes ?: 0L
        val deviceFree = statFs?.availableBytes ?: 0L

        val storageStatsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
        val userHandle = Process.myUserHandle()
        val pm = context.packageManager

        // 2. Telefiles own footprint (clearable cache & downloaded media vs app + session DB)
        val tdlibFilesDir = File(context.filesDir, "tdlib_files")
        val tdlibFilesBytes = directorySizeBytes(tdlibFilesDir)
        val internalCacheBytes = directorySizeBytes(context.cacheDir)
        val externalCacheBytes = context.externalCacheDir?.let { directorySizeBytes(it) } ?: 0L
        val telefilesMediaCacheBytes = tdlibFilesBytes + internalCacheBytes + externalCacheBytes

        val ownStatsTotal = runCatching {
            val s = storageStatsManager?.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                context.packageName,
                userHandle,
            )
            // Note: Android StorageStats.dataBytes already includes cacheBytes
            if (s != null) s.appBytes + s.dataBytes else 0L
        }.getOrDefault(0L)

        val fallbackApkBytes = runCatching {
            val appInfo = pm.getApplicationInfo(context.packageName, 0)
            File(appInfo.sourceDir).length()
        }.getOrDefault(0L)
        val fallbackTotal = fallbackApkBytes + directorySizeBytes(context.filesDir) + internalCacheBytes + externalCacheBytes

        val telefilesTotalBytes = maxOf(ownStatsTotal, fallbackTotal, telefilesMediaCacheBytes)
        val telefilesAppAndDbBytes = (telefilesTotalBytes - telefilesMediaCacheBytes).coerceAtLeast(0L)

        // 3. Official Telegram client(s) detection & storage measurement
        val installedTelegram = TELEGRAM_PACKAGES.mapNotNull { (pkg, label) ->
            val exists = runCatching {
                pm.getApplicationInfo(pkg, 0)
                true
            }.getOrDefault(false)
            if (exists) pkg to label else null
        }

        val telegramInstalled = installedTelegram.isNotEmpty()
        val telegramLabel = when {
            installedTelegram.isEmpty() -> "Telegram"
            installedTelegram.size == 1 -> installedTelegram.first().second
            else -> "Telegram"
        }

        var usageGranted = hasUsageStatsPermission(context)
        var telegramTotalBytes = 0L
        var telegramAppAndDataBytes = 0L
        var telegramCacheBytes = 0L

        if (telegramInstalled && usageGranted && storageStatsManager != null) {
            var anyReadSucceeded = false
            for ((pkg, _) in installedTelegram) {
                try {
                    val s = storageStatsManager.queryStatsForPackage(
                        StorageManager.UUID_DEFAULT,
                        pkg,
                        userHandle,
                    )
                    // StorageStats.dataBytes includes cacheBytes on Android
                    val pkgTotal = s.appBytes + s.dataBytes
                    val pkgCache = s.cacheBytes.coerceAtMost(s.dataBytes).coerceAtLeast(0L)
                    val pkgAppAndData = (pkgTotal - pkgCache).coerceAtLeast(0L)
                    telegramTotalBytes += pkgTotal
                    telegramCacheBytes += pkgCache
                    telegramAppAndDataBytes += pkgAppAndData
                    anyReadSucceeded = true
                } catch (_: SecurityException) {
                    usageGranted = false
                    break
                } catch (_: Exception) {
                    // Skip unreadable package
                }
            }
            if (!anyReadSucceeded) {
                usageGranted = false
            }
        }

        DeviceStorageBreakdown(
            measured = true,
            deviceTotalBytes = deviceTotal,
            deviceFreeBytes = deviceFree,
            telefilesTotalBytes = telefilesTotalBytes,
            telefilesMediaCacheBytes = telefilesMediaCacheBytes,
            telefilesAppAndDbBytes = telefilesAppAndDbBytes,
            telegramInstalled = telegramInstalled,
            telegramLabel = telegramLabel,
            telegramUsageAccessGranted = usageGranted,
            telegramTotalBytes = telegramTotalBytes,
            telegramAppAndDataBytes = telegramAppAndDataBytes,
            telegramCacheBytes = telegramCacheBytes,
        )
    }

    private fun directorySizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.add(child)
                } else {
                    total += child.length()
                }
            }
        }
        return total
    }
}
