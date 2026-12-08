package com.telefiles.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.telefiles.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String,
    val name: String = "",
    val body: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class GitHubAssetDto(
    val id: Long = 0L,
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val url: String = "",
)

class AppUpdater(private val context: Context) {
    private val prefs = context.getSharedPreferences("telefiles_updater_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .followRedirects(true)
        .build()

    companion object {
        const val GITHUB_OWNER = "meyadstack"
        const val GITHUB_REPO = "Telefiles"
        private const val KEY_GH_TOKEN = "github_token"
    }

    fun getSavedToken(): String = prefs.getString(KEY_GH_TOKEN, "").orEmpty()

    fun saveToken(token: String) {
        prefs.edit().putString(KEY_GH_TOKEN, token.trim()).apply()
    }

    suspend fun checkForUpdates(): UpdateReleaseInfo = withContext(Dispatchers.IO) {
        val token = getSavedToken()
        val reqBuilder = Request.Builder()
            .url("https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Telefiles-Android/${BuildConfig.VERSION_NAME}")
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        val response = client.newCall(reqBuilder.build()).execute()
        response.use { res ->
            if (res.code == 404 || res.code == 401 || res.code == 403) {
                throw TdLibException(
                    "Could not read releases from $GITHUB_OWNER/$GITHUB_REPO (HTTP ${res.code}). " +
                        "If the repo is private, enter a GitHub token below or make the repository public.",
                    res.code,
                )
            }
            if (!res.isSuccessful) {
                throw TdLibException("Update check failed (HTTP ${res.code}).", res.code)
            }
            val body = res.body?.string().orEmpty()
            val release = json.decodeFromString<GitHubReleaseDto>(body)
            val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                ?: throw TdLibException("No APK file found in release ${release.tagName}.")

            // Private repos require downloading via asset API URL with Accept: application/octet-stream
            val downloadUrl = if (token.isNotBlank() && apkAsset.url.isNotBlank()) {
                apkAsset.url
            } else {
                apkAsset.browserDownloadUrl
            }

            UpdateReleaseInfo(
                versionTag = release.tagName,
                title = release.name.ifBlank { release.tagName },
                notes = release.body.trim(),
                apkDownloadUrl = downloadUrl,
                apkName = apkAsset.name,
                apkSizeBytes = apkAsset.size,
                isNewer = isRemoteVersionNewer(release.tagName, BuildConfig.VERSION_NAME),
            )
        }
    }

    suspend fun downloadApk(
        info: UpdateReleaseInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val token = getSavedToken()
        val reqBuilder = Request.Builder()
            .url(info.apkDownloadUrl)
            .header("User-Agent", "Telefiles-Android/${BuildConfig.VERSION_NAME}")
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
            reqBuilder.header("Accept", "application/octet-stream")
        }

        val response = client.newCall(reqBuilder.build()).execute()
        response.use { res ->
            if (!res.isSuccessful) {
                throw TdLibException("APK download failed (HTTP ${res.code}).", res.code)
            }
            val body = res.body ?: throw TdLibException("Empty APK response.")
            val total = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes

            val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updateDir, "Telefiles-update.apk")
            FileOutputStream(apkFile).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                        copied += read
                        if (total > 0L) {
                            onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            onProgress(1f)
            apkFile
        }
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(permIntent)
            return false
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun isRemoteVersionNewer(remoteTag: String, currentVersion: String): Boolean {
        val remoteParts = remoteTag.trimStart('v', 'V').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val localParts = currentVersion.trimStart('v', 'V').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
