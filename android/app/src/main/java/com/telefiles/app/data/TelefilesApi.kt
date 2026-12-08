package com.telefiles.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(
    override val message: String,
    val statusCode: Int = 0,
    val needsCredentials: Boolean = false,
) : Exception(message)

class TelefilesApi(private val context: Context) {
    val cookieJar = PersistentCookieJar(context)

    // Fast client for control/JSON requests so unreachable servers fail quickly instead of hanging
    private val apiClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    // Long-timeout client for streaming large file uploads/downloads and Coil thumbnails
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.MINUTES)
        .writeTimeout(30, TimeUnit.MINUTES)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val baseUrl: String
        get() = cookieJar.getServerUrl()

    fun setServerUrl(url: String) = cookieJar.setServerUrl(url)

    fun thumbnailUrl(fileId: String): String = "$baseUrl/api/files/$fileId/thumbnail"
    fun streamUrl(fileId: String): String = "$baseUrl/api/files/$fileId/stream"
    fun downloadUrl(fileId: String): String = "$baseUrl/api/files/$fileId/download"

    private fun buildRequest(path: String): Request.Builder {
        val fullUrl = "$baseUrl$path"
        return try {
            Request.Builder().url(fullUrl)
        } catch (e: IllegalArgumentException) {
            throw ApiException("Invalid server URL: $baseUrl")
        }
    }

    private suspend inline fun <reified T> executeJson(request: Request, useTransferClient: Boolean = false): T =
        withContext(Dispatchers.IO) {
            val client = if (useTransferClient) httpClient else apiClient
            val response = try {
                client.newCall(request).execute()
            } catch (e: IOException) {
                throw ApiException("Cannot reach server at $baseUrl (${e.localizedMessage ?: "network error"})")
            }

            response.use { res ->
                val bodyStr = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val parsed = runCatching { json.decodeFromString<ApiErrorBody>(bodyStr) }.getOrNull()
                    throw ApiException(
                        message = parsed?.error ?: "Request failed (${res.code})",
                        statusCode = res.code,
                        needsCredentials = parsed?.needsCredentials == true,
                    )
                }
                json.decodeFromString(bodyStr)
            }
        }

    private suspend fun executeEmpty(request: Request) = withContext(Dispatchers.IO) {
        val response = try {
            apiClient.newCall(request).execute()
        } catch (e: IOException) {
            throw ApiException("Cannot reach server at $baseUrl (${e.localizedMessage ?: "network error"})")
        }

        response.use { res ->
            if (!res.isSuccessful) {
                val bodyStr = res.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<ApiErrorBody>(bodyStr) }.getOrNull()
                throw ApiException(parsed?.error ?: "Request failed (${res.code})", res.code)
            }
        }
    }

    suspend fun getAuthConfig(): AuthConfigResponse {
        val req = buildRequest("/api/auth/config").get().build()
        return executeJson(req)
    }

    suspend fun saveTelegramCredentials(apiId: Int, apiHash: String) {
        val payload = buildJsonObject {
            put("apiId", apiId)
            put("apiHash", apiHash.trim())
        }.toString()
        val req = buildRequest("/api/auth/setup-credentials")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        executeEmpty(req)
    }

    suspend fun sendCode(phoneNumber: String, mode: String): SendCodeResponse {
        val payload = buildJsonObject {
            put("phoneNumber", phoneNumber.trim())
            put("mode", mode)
        }.toString()
        val req = buildRequest("/api/auth/send-code")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson(req)
    }

    suspend fun verifyCode(loginToken: String, code: String): VerifyAuthResponse {
        val payload = buildJsonObject {
            put("loginToken", loginToken)
            put("code", code.trim())
        }.toString()
        val req = buildRequest("/api/auth/verify-code")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson(req)
    }

    suspend fun verifyPassword(loginToken: String, password: String): VerifyAuthResponse {
        val payload = buildJsonObject {
            put("loginToken", loginToken)
            put("password", password)
        }.toString()
        val req = buildRequest("/api/auth/verify-password")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson(req)
    }

    suspend fun me(): MeResponse {
        val req = buildRequest("/api/auth/me").get().build()
        return executeJson(req)
    }

    suspend fun logout() {
        val req = Request.Builder()
            .url("$baseUrl/api/auth/logout")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        runCatching { executeEmpty(req) }
        cookieJar.clearSession()
    }

    suspend fun startQrLogin(mode: String): QrStartResponse {
        val payload = buildJsonObject { put("mode", mode) }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/auth/qr/start")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson(req)
    }

    suspend fun pollQrStatus(qrId: String): QrStatusResponse {
        val req = Request.Builder()
            .url("$baseUrl/api/auth/qr/status/${URLEncoder.encode(qrId, "UTF-8")}")
            .get()
            .build()
        return executeJson(req)
    }

    suspend fun approveSandboxQr(qrId: String) {
        val req = Request.Builder()
            .url("$baseUrl/api/auth/qr/sandbox-approve/${URLEncoder.encode(qrId, "UTF-8")}")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        executeEmpty(req)
    }

    suspend fun createShareLink(targetType: String, targetId: String, expiresInHours: Int? = null): ShareLinkItem {
        val payload = buildJsonObject {
            put("targetType", targetType)
            put("targetId", targetId)
            if (expiresInHours != null) put("expiresInHours", expiresInHours)
        }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/shares")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson<ShareResponse>(req).share
    }

    fun publicShareUrl(token: String): String = "$baseUrl/s/$token"

    suspend fun getFolderTree(): FolderTreeResponse {
        val req = Request.Builder().url("$baseUrl/api/folders/tree").get().build()
        return executeJson(req)
    }

    suspend fun getFolderContents(folderId: String?, search: String = ""): FolderContentsResponse {
        val params = buildList {
            if (!folderId.isNullOrBlank()) add("folderId=${URLEncoder.encode(folderId, "UTF-8")}")
            if (search.isNotBlank()) add("search=${URLEncoder.encode(search.trim(), "UTF-8")}")
        }
        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        val req = Request.Builder().url("$baseUrl/api/folders/contents$query").get().build()
        return executeJson(req)
    }

    suspend fun getGallery(folderId: String?): GalleryResponse {
        val query = if (folderId.isNullOrBlank()) "" else "?folderId=${URLEncoder.encode(folderId, "UTF-8")}"
        val req = Request.Builder().url("$baseUrl/api/folders/gallery$query").get().build()
        return executeJson(req)
    }

    suspend fun createFolder(name: String, parentId: String?): FolderItem {
        val payload = buildJsonObject {
            put("name", name.trim())
            if (parentId != null) put("parentId", parentId)
        }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/folders")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson<CreateFolderResponse>(req).folder
    }

    suspend fun renameFolder(folderId: String, newName: String) {
        val payload = buildJsonObject { put("name", newName.trim()) }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/folders/$folderId")
            .patch(payload.toRequestBody(jsonMediaType))
            .build()
        executeEmpty(req)
    }

    suspend fun moveFolder(folderId: String, targetParentId: String?) {
        val payload = buildJsonObject {
            if (targetParentId == null) put("parentId", null as String?)
            else put("parentId", targetParentId)
        }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/folders/$folderId")
            .patch(payload.toRequestBody(jsonMediaType))
            .build()
        executeEmpty(req)
    }

    suspend fun deleteFolder(folderId: String) {
        val req = Request.Builder().url("$baseUrl/api/folders/$folderId").delete().build()
        executeEmpty(req)
    }

    suspend fun renameFile(fileId: String, newName: String) {
        val payload = buildJsonObject { put("name", newName.trim()) }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/files/$fileId")
            .patch(payload.toRequestBody(jsonMediaType))
            .build()
        executeEmpty(req)
    }

    suspend fun moveFile(fileId: String, targetFolderId: String?) {
        val payload = buildJsonObject {
            if (targetFolderId == null) put("folderId", null as String?)
            else put("folderId", targetFolderId)
        }.toString()
        val req = Request.Builder()
            .url("$baseUrl/api/files/$fileId")
            .patch(payload.toRequestBody(jsonMediaType))
            .build()
        executeEmpty(req)
    }

    suspend fun deleteFile(fileId: String) {
        val req = Request.Builder().url("$baseUrl/api/files/$fileId").delete().build()
        executeEmpty(req)
    }

    data class UriFileMeta(val name: String, val size: Long, val mimeType: String)

    fun queryUriMeta(uri: Uri): UriFileMeta {
        var name = "file_${System.currentTimeMillis()}"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return UriFileMeta(name = name, size = size, mimeType = mime)
    }

    suspend fun uploadUri(
        uri: Uri,
        folderId: String?,
        maxFileSizeBytes: Long,
        isPremium: Boolean,
        onProgress: (Float) -> Unit,
    ): UploadFilesResponse = withContext(Dispatchers.IO) {
        val meta = queryUriMeta(uri)

        if (meta.size > maxFileSizeBytes) {
            val limitLabel = TelegramLimits.formatLimitLabel(maxFileSizeBytes)
            val upgradeHint = if (isPremium) "" else " (Telegram Premium supports up to 4 GB)"
            throw ApiException(
                "\"${meta.name}\" (${formatBytes(meta.size)}) exceeds Telegram's $limitLabel per-file limit$upgradeHint.",
                statusCode = 413,
            )
        }

        val streamingBody = object : RequestBody() {
            override fun contentType(): MediaType? = meta.mimeType.toMediaTypeOrNull()
            override fun contentLength(): Long = meta.size

            override fun writeTo(sink: BufferedSink) {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open selected file")
                inputStream.use { stream ->
                    val source = stream.source()
                    val buffer = okio.Buffer()
                    var uploaded = 0L
                    while (true) {
                        val read = source.read(buffer, 64L * 1024L)
                        if (read == -1L) break
                        sink.write(buffer, read)
                        uploaded += read
                        if (meta.size > 0L) {
                            onProgress((uploaded.toFloat() / meta.size.toFloat()).coerceIn(0f, 0.99f))
                        }
                    }
                }
            }
        }

        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
        if (!folderId.isNullOrBlank()) {
            multipart.addFormDataPart("folderId", folderId)
        }
        multipart.addFormDataPart("files", meta.name, streamingBody)

        val requestBuilder = Request.Builder()
            .url("$baseUrl/api/files/upload")
            .post(multipart.build())
        if (meta.size > 0L) {
            requestBuilder.header("X-File-Size", meta.size.toString())
        }

        val result = executeJson<UploadFilesResponse>(requestBuilder.build(), useTransferClient = true)
        onProgress(1f)
        result
    }

    suspend fun downloadToDevice(
        file: FileItem,
        onProgress: (Float) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(downloadUrl(file.id)).get().build()
        val response = try {
            httpClient.newCall(req).execute()
        } catch (e: IOException) {
            throw ApiException("Download failed: ${e.localizedMessage ?: "network error"}")
        }

        response.use { res ->
            if (!res.isSuccessful) {
                throw ApiException("Download failed (${res.code})", res.code)
            }
            val body = res.body ?: throw ApiException("Empty download response")
            val total = body.contentLength().takeIf { it > 0L } ?: file.size

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, file.mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Telefiles")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw ApiException("Could not create file in Downloads")

                try {
                    resolver.openOutputStream(destUri)?.use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            var copied = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                out.write(buf, 0, read)
                                copied += read
                                if (total > 0L) onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    } ?: throw ApiException("Could not write to Downloads")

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
                val outFile = File(dir, file.name)
                FileOutputStream(outFile).use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            out.write(buf, 0, read)
                            copied += read
                            if (total > 0L) onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                outFile.absolutePath
            }
        }
    }
}
