package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.network.api.GoogleDriveApi
import com.alfifi.tvtracker.core.network.model.DriveFile
import com.alfifi.tvtracker.core.network.model.DriveFileMetadata
import com.alfifi.tvtracker.core.network.model.DrivePermission
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** The two app-created My Drive folders and the newest backup file they contain. */
data class DriveFolders(
    val backupsFolderId: String,
    val sharesFolderId: String,
    val latestFileId: String?,
    val latestBackupAt: Long? = null,
)

/** Drive operations against files created by this app under `drive.file`. */
interface GoogleDriveGateway {

    suspend fun discover(): CloudResult<DriveFolders>

    suspend fun latestBackup(folderId: String): CloudResult<DriveFile?>

    suspend fun listBackupFiles(folderId: String): CloudResult<List<DriveFile>>

    suspend fun uploadBackup(folderId: String, name: String, bytes: ByteArray): CloudResult<DriveFile>

    suspend fun verifyBackupFile(fileId: String, expectedBytes: Int): CloudResult<Unit>

    suspend fun downloadBackup(fileId: String, maxBytes: Int = MAX_BACKUP_BYTES): CloudResult<String>

    suspend fun deleteFile(fileId: String): CloudResult<Unit>

    suspend fun createShareFile(folderId: String, name: String, bytes: ByteArray): CloudResult<String>

    suspend fun updateShareFile(fileId: String, bytes: ByteArray): CloudResult<Unit>

    /** Deletes only the files/folders created by the app, identified by their appProperties. */
    suspend fun deleteAppData(backupsFolderId: String, sharesFolderId: String): CloudResult<Unit>

    suspend fun publicDownload(fileId: String, maxBytes: Int = MAX_SHARE_BYTES): CloudResult<String>

    companion object {
        const val MAX_BACKUP_BYTES: Int = 32 * 1024 * 1024
        const val MAX_SHARE_BYTES: Int = 8 * 1024 * 1024
    }
}

@Singleton
@Suppress(
    "TooManyFunctions",
    "ReturnCount",
    "ThrowsCount",
    "CyclomaticComplexMethod",
    "LongMethod",
    "TooGenericExceptionCaught",
)
class GoogleDriveGatewayImpl @Inject constructor(
    private val api: GoogleDriveApi,
    private val oauth: GoogleOAuthClient,
) : GoogleDriveGateway {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun discover(): CloudResult<DriveFolders> {
        val backups = when (val folder = ensureFolder(ROLE_BACKUPS, FOLDER_BACKUPS)) {
            is CloudResult.Failure -> return folder
            is CloudResult.Success -> folder.value
        }
        val shares = when (val folder = ensureFolder(ROLE_SHARES, FOLDER_SHARES)) {
            is CloudResult.Failure -> return folder
            is CloudResult.Success -> folder.value
        }
        val newest = when (val latest = latestBackup(backups)) {
            is CloudResult.Failure -> return latest
            is CloudResult.Success -> latest.value
        }
        val latestAt = (newest?.createdTime ?: newest?.modifiedTime)?.let { stamp ->
            runCatching { Instant.parse(stamp).toEpochMilli() }.getOrNull()
        }
        return CloudResult.Success(DriveFolders(backups, shares, newest?.id, latestAt))
    }

    override suspend fun latestBackup(folderId: String): CloudResult<DriveFile?> =
        when (val listed = listBackupFiles(folderId)) {
            is CloudResult.Failure -> listed
            is CloudResult.Success -> CloudResult.Success(listed.value.firstOrNull())
        }

    override suspend fun listBackupFiles(folderId: String): CloudResult<List<DriveFile>> =
        call {
            val result = api.listFiles(
                authorization = it,
                query = "'${escapeQuery(folderId)}' in parents and trashed = false " +
                    "and appProperties has { key='tvtRole' and value='$ROLE_BACKUP' }",
                fields = FILE_FIELDS + ",nextPageToken",
            )
            CloudResult.Success(
                result.files.sortedWith(
                    compareByDescending<DriveFile> { it.createdTime.orEmpty() }
                        .thenByDescending { it.id },
                ),
            )
        }

    override suspend fun uploadBackup(folderId: String, name: String, bytes: ByteArray): CloudResult<DriveFile> =
        call(attempts = 1, retryNetwork = false) { auth ->
            val metadata = DriveFileMetadata(
                name = name,
                parents = listOf(folderId),
                appProperties = mapOf("tvtRole" to ROLE_BACKUP, "tvtSchema" to SCHEMA),
            )
            CloudResult.Success(resumableUpload(auth, metadata, bytes))
        }

    override suspend fun verifyBackupFile(fileId: String, expectedBytes: Int): CloudResult<Unit> =
        call {
            val file = api.getFile(it, fileId)
            val size = file.size?.toLongOrNull()
            if (size != null && size != expectedBytes.toLong()) {
                CloudResult.Failure(
                    com.alfifi.tvtracker.core.domain.model.CloudFailure.CORRUPT_PAYLOAD,
                    "Uploaded size mismatch",
                )
            } else {
                CloudResult.Success(Unit)
            }
        }

    override suspend fun downloadBackup(fileId: String, maxBytes: Int): CloudResult<String> =
        call {
            val body = api.downloadFile(it, fileId)
            CloudResult.Success(body.use { response -> readLimited(response.byteStream(), maxBytes) })
        }

    override suspend fun deleteFile(fileId: String): CloudResult<Unit> {
        val result = call {
            val response = api.deleteFile(it, fileId)
            if (response.isSuccessful) {
                CloudResult.Success(Unit)
            } else {
                failureFor(
                    response.code(),
                    response.errorBody()?.string(),
                    response.headers()["Retry-After"],
                )
            }
        }
        return when (result) {
            is CloudResult.Failure ->
                if (result.reason == com.alfifi.tvtracker.core.domain.model.CloudFailure.NOT_FOUND) {
                    CloudResult.Success(Unit)
                } else {
                    result
                }
            is CloudResult.Success -> result
        }
    }

    override suspend fun createShareFile(folderId: String, name: String, bytes: ByteArray): CloudResult<String> {
        val uploaded = call(attempts = 1, retryNetwork = false) { auth ->
            val metadata = DriveFileMetadata(
                name = name,
                parents = listOf(folderId),
                appProperties = mapOf("tvtRole" to ROLE_SHARE, "tvtSchema" to SCHEMA),
            )
            CloudResult.Success(resumableUpload(auth, metadata, bytes))
        }
        val result = when (uploaded) {
            is CloudResult.Failure -> uploaded
            is CloudResult.Success -> {
                val fileId = uploaded.value.id
                when (
                    val permission = call {
                        api.createPermission(
                            it,
                            fileId = fileId,
                            permission = DrivePermission(
                                type = "anyone",
                                role = "reader",
                                allowFileDiscovery = false,
                            ),
                        )
                        CloudResult.Success(Unit)
                    }
                ) {
                    is CloudResult.Success -> CloudResult.Success(fileId)
                    is CloudResult.Failure -> {
                        runCatching { deleteFile(fileId) }
                        permission
                    }
                }
            }
        }
        return result
    }

    override suspend fun updateShareFile(fileId: String, bytes: ByteArray): CloudResult<Unit> =
        call {
            api.updateMedia(it, fileId, bytes = bytes.toRequestBody(OCTET_STREAM))
            CloudResult.Success(Unit)
        }

    override suspend fun deleteAppData(backupsFolderId: String, sharesFolderId: String): CloudResult<Unit> {
        val folders = listOf(
            backupsFolderId to ROLE_BACKUP,
            sharesFolderId to ROLE_SHARE,
        )
        for ((folderId, role) in folders) {
            if (folderId.isBlank()) continue
            val listed = call {
                val result = api.listFiles(
                    authorization = it,
                    query = "'${escapeQuery(folderId)}' in parents and trashed = false " +
                        "and appProperties has { key='tvtRole' and value='$role' }",
                    fields = FILE_FIELDS,
                )
                CloudResult.Success(result.files)
            }
            val files = when (listed) {
                is CloudResult.Failure -> return listed
                is CloudResult.Success -> listed.value
            }
            files.forEach { file ->
                val deleted = deleteFile(file.id)
                if (deleted is CloudResult.Failure) return deleted
            }
        }
        for (folderId in listOf(backupsFolderId, sharesFolderId)) {
            if (folderId.isBlank()) continue
            val deleted = deleteFile(folderId)
            if (deleted is CloudResult.Failure) return deleted
        }
        return CloudResult.Success(Unit)
    }

    override suspend fun publicDownload(fileId: String, maxBytes: Int): CloudResult<String> = try {
        val body = api.publicDownload(fileId = fileId)
        CloudResult.Success(body.use { response -> readLimited(response.byteStream(), maxBytes) })
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: HttpException) {
        val failure = failureFor(error.code(), error.response()?.errorBody()?.string(), null)
        if (failure.reason == com.alfifi.tvtracker.core.domain.model.CloudFailure.NOT_FOUND) {
            CloudResult.Failure(com.alfifi.tvtracker.core.domain.model.CloudFailure.INVALID_SHARE)
        } else {
            failure
        }
    } catch (error: IOException) {
        CloudResult.Failure(com.alfifi.tvtracker.core.domain.model.CloudFailure.NETWORK, error.message)
    } catch (error: Exception) {
        CloudResult.Failure(com.alfifi.tvtracker.core.domain.model.CloudFailure.SERVER, error.message)
    }

    private suspend fun ensureFolder(role: String, name: String): CloudResult<String> = call {
        val found = api.listFiles(
            authorization = it,
            query = "mimeType = '${DriveFile.FOLDER_MIME}' and trashed = false " +
                "and appProperties has { key='tvtRole' and value='$role' }",
            fields = FILE_FIELDS,
        ).files
        val existing = found.sortedWith(
            compareBy<DriveFile> { it.createdTime.orEmpty() }.thenBy { it.id },
        ).firstOrNull()
        if (existing != null) {
            CloudResult.Success(existing.id)
        } else {
            val created = api.createFile(
                it,
                metadata = DriveFileMetadata(
                    name = name,
                    mimeType = DriveFile.FOLDER_MIME,
                    appProperties = mapOf("tvtRole" to role, "tvtSchema" to SCHEMA),
                ),
            )
            CloudResult.Success(created.id)
        }
    }

    /** Runs a signed call with one forced token refresh on 401 and bounded retries on 429/5xx/network. */
    @Suppress("TooGenericExceptionCaught", "CyclomaticComplexMethod")
    private suspend fun <T> call(
        attempts: Int = GoogleErrors.MAX_ATTEMPTS,
        retryNetwork: Boolean = true,
        block: suspend (authorization: String) -> CloudResult<T>,
    ): CloudResult<T> {
        var refreshed = false
        var last: CloudResult.Failure = CloudResult.Failure(
            com.alfifi.tvtracker.core.domain.model.CloudFailure.NETWORK,
        )
        repeat(attempts) { attempt ->
            val token = when (val result = oauth.accessToken(forceRefresh = refreshed)) {
                is CloudResult.Failure -> return result
                is CloudResult.Success -> result.value
            }
            try {
                when (val result = block("Bearer $token")) {
                    is CloudResult.Success -> return result
                    is CloudResult.Failure -> {
                        if (result.reason == com.alfifi.tvtracker.core.domain.model.CloudFailure.NEEDS_RECONNECT) {
                            if (refreshed) return result
                            refreshed = true
                            return@repeat
                        }
                        if (result.reason !in RETRYABLE) return result
                        last = result
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: HttpException) {
                val failure = failureFor(
                    error.code(),
                    error.response()?.errorBody()?.string(),
                    error.response()?.headers()?.get("Retry-After"),
                )
                if (failure.reason == com.alfifi.tvtracker.core.domain.model.CloudFailure.NEEDS_RECONNECT) {
                    if (refreshed) return failure
                    refreshed = true
                    return@repeat
                }
                if (failure.reason !in RETRYABLE) return failure
                last = failure
            } catch (error: ApiStatusException) {
                val failure = failureFor(error.code, error.body, error.retryAfter)
                if (failure.reason == com.alfifi.tvtracker.core.domain.model.CloudFailure.NEEDS_RECONNECT) {
                    if (refreshed) return failure
                    refreshed = true
                    return@repeat
                }
                if (failure.reason !in RETRYABLE) return failure
                last = failure
            } catch (error: IOException) {
                last = CloudResult.Failure(
                    com.alfifi.tvtracker.core.domain.model.CloudFailure.NETWORK,
                    error.message,
                )
                if (!retryNetwork) return last
            } catch (error: Exception) {
                return CloudResult.Failure(
                    com.alfifi.tvtracker.core.domain.model.CloudFailure.SERVER,
                    error.message,
                )
            }
            if (attempt < attempts - 1) delay(GoogleErrors.waitMillis(last, attempt))
        }
        return last
    }

    private suspend fun resumableUpload(
        auth: String,
        metadata: DriveFileMetadata,
        bytes: ByteArray,
    ): DriveFile {
        val metadataBody = json.encodeToString(DriveFileMetadata.serializer(), metadata)
            .toRequestBody(JSON_MEDIA)
        val init = api.initResumableUpload(
            authorization = auth,
            contentLength = bytes.size.toString(),
            metadata = metadataBody,
        )
        if (!init.isSuccessful) {
            throw ApiStatusException(
                init.code(),
                init.errorBody()?.string(),
                init.headers()["Retry-After"],
            )
        }
        val location = init.headers()["Location"]
            ?: throw ApiStatusException(init.code(), "missing resumable upload location", null)
        if (bytes.isEmpty()) {
            return json.decodeFromString(
                DriveFile.serializer(),
                api.uploadChunk(location, auth, "bytes */0", chunk = EMPTY_BODY).bodyOrThrow(),
            )
        }
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + CHUNK_SIZE, bytes.size) - 1
            val chunk = bytes.copyOfRange(offset, end + 1).toRequestBody(OCTET_STREAM)
            val response = retryChunk {
                api.uploadChunk(
                    location,
                    auth,
                    "bytes $offset-$end/${bytes.size}",
                    chunk = chunk,
                )
            }
            if (response.isSuccessful) {
                return json.decodeFromString(DriveFile.serializer(), response.bodyOrThrow())
            }
            if (response.code() == 308) {
                offset = end + 1
                continue
            }
            throw ApiStatusException(
                response.code(),
                response.errorBody()?.string(),
                response.headers()["Retry-After"],
            )
        }
        throw ApiStatusException(500, "resumable upload ended without a response", null)
    }

    private suspend fun retryChunk(
        block: suspend () -> retrofit2.Response<okhttp3.ResponseBody>,
    ): retrofit2.Response<okhttp3.ResponseBody> {
        var lastError: IOException? = null
        repeat(CHUNK_ATTEMPTS) { attempt ->
            try {
                return block()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                lastError = error
                if (attempt < CHUNK_ATTEMPTS - 1) delay((attempt + 1) * CHUNK_BACKOFF_MILLIS)
            }
        }
        throw lastError ?: IOException("resumable chunk failed")
    }

    private fun retrofit2.Response<okhttp3.ResponseBody>.bodyOrThrow(): String {
        val body = body()?.string().orEmpty()
        if (!isSuccessful) {
            throw ApiStatusException(code(), body, headers()["Retry-After"])
        }
        return body
    }

    private fun failureFor(code: Int, body: String?, retryAfter: String?): CloudResult.Failure =
        GoogleErrors.failureFromResponse(code, body, retryAfter)

    private class ApiStatusException(
        val code: Int,
        val body: String?,
        val retryAfter: String?,
    ) : IOException(GoogleErrors.parse(body).message ?: "HTTP $code")

    private fun readLimited(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        stream.use {
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("Payload exceeds $maxBytes bytes")
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun escapeQuery(value: String): String = value.replace("'", "\\'")

    private companion object {
        const val SCHEMA = "1"
        const val ROLE_BACKUPS = "backups"
        const val ROLE_SHARES = "shares"
        const val ROLE_BACKUP = "backup"
        const val ROLE_SHARE = "share"
        const val FOLDER_BACKUPS = "TVT Backups"
        const val FOLDER_SHARES = "TVT Shares"
        const val CHUNK_SIZE = 1024 * 1024
        const val CHUNK_ATTEMPTS = 3
        const val CHUNK_BACKOFF_MILLIS = 1_000L
        const val FILE_FIELDS =
            "files(id,name,mimeType,createdTime,modifiedTime,appProperties,size,parents)"
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        val OCTET_STREAM = "application/octet-stream".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody(OCTET_STREAM)

        val RETRYABLE = setOf(
            com.alfifi.tvtracker.core.domain.model.CloudFailure.RATE_LIMITED,
            com.alfifi.tvtracker.core.domain.model.CloudFailure.NETWORK,
            com.alfifi.tvtracker.core.domain.model.CloudFailure.SERVER,
        )
    }
}
