@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.network.api.GoogleDriveApi
import com.alfifi.tvtracker.core.network.model.DriveFile
import com.alfifi.tvtracker.core.network.model.DriveFileList
import com.alfifi.tvtracker.core.network.model.DriveFileMetadata
import com.alfifi.tvtracker.core.network.model.DrivePermission
import com.alfifi.tvtracker.core.network.model.GoogleTokenResponse
import com.alfifi.tvtracker.core.network.model.GoogleUserInfo
import okhttp3.Headers.Companion.headersOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** In-memory Google Drive/OAuth API for gateway and OAuth unit tests. */
class FakeGoogleDriveApi : GoogleDriveApi {

    val files = mutableMapOf<String, DriveFile>()
    val contents = mutableMapOf<String, ByteArray>()
    val permissionCalls = mutableListOf<Pair<String, DrivePermission>>()
    val chunkRanges = mutableListOf<String>()
    val tokenRequests = mutableListOf<Map<String, String>>()
    var revokeCalls = 0

    var tokenResponse: GoogleTokenResponse = GoogleTokenResponse(
        accessToken = "access-token",
        refreshToken = "refresh-token",
        expiresIn = 3600,
    )
    var tokenException: Exception? = null
    var userInfo: GoogleUserInfo = GoogleUserInfo(
        sub = "google-sub-1",
        email = "ammar@example.com",
        emailVerified = true,
    )
    var userInfoException: Exception? = null
    var listException: Exception? = null
    var getException: Exception? = null
    var downloadException: Exception? = null
    var createException: Exception? = null
    var permissionException: Exception? = null
    var updateException: Exception? = null
    var deleteResponses = ArrayDeque<Response<Unit>>()
    var initErrorCode: Int? = null
    var initErrorBody: String = ""
    var initMissingLocation = false
    var chunkScript = ArrayDeque<ChunkResult>()
    var chunkException: IOException? = null
    var publicException: Exception? = null
    var listFailuresRemaining = 0
    var listFailureCode = 500
    var userInfoTokenSeen: String? = null
    var nextId = 1
    private var pendingMetadata: DriveFileMetadata? = null
    private var pendingBytes = ByteArray(0)
    private var pendingChunks = mutableListOf<ByteArray>()
    private var pendingId = ""

    sealed interface ChunkResult {
        data object NeedContinue308 : ChunkResult
        data object Success : ChunkResult
        data class Error(val code: Int, val body: String) : ChunkResult
    }

    fun addFile(
        id: String,
        name: String = "file-$id",
        mimeType: String = "application/octet-stream",
        parents: List<String>? = null,
        appProperties: Map<String, String>? = null,
        createdTime: String = "2026-01-01T00:00:00Z",
        bytes: ByteArray? = null,
    ): DriveFile {
        val body = bytes ?: ByteArray(0)
        contents[id] = body
        val file = DriveFile(
            id = id,
            name = name,
            mimeType = mimeType,
            createdTime = createdTime,
            modifiedTime = createdTime,
            appProperties = appProperties,
            size = body.size.toString(),
            parents = parents,
        )
        files[id] = file
        return file
    }

    override suspend fun listFiles(
        authorization: String,
        query: String,
        fields: String,
        pageSize: Int,
        pageToken: String?,
        spaces: String,
    ): DriveFileList {
        if (listFailuresRemaining > 0) {
            listFailuresRemaining--
            throw httpFailure(listFailureCode, """{"error":{"code":$listFailureCode,"message":"boom"}}""")
        }
        listException?.let { throw it }
        val parent = Regex("'([^']+)' in parents").find(query)?.groupValues?.get(1)
        val role = Regex("value='([^']+)'").findAll(query).lastOrNull()?.groupValues?.get(1)
        val folderOnly = query.contains("mimeType = 'application/vnd.google-apps.folder'")
        val matched = files.values.filter { file ->
            val parentOk = parent == null || parent in file.parents.orEmpty()
            val roleOk = role == null || file.appProperties?.get("tvtRole") == role
            val folderOk = !folderOnly || file.isFolder
            parentOk && roleOk && folderOk
        }
        return DriveFileList(files = matched)
    }

    override suspend fun getFile(authorization: String, fileId: String, fields: String): DriveFile {
        getException?.let { throw it }
        return files[fileId] ?: throw httpFailure(404, """{"error":{"code":404,"message":"missing"}}""")
    }

    override suspend fun downloadFile(authorization: String, fileId: String, alt: String): ResponseBody {
        downloadException?.let { throw it }
        val bytes = contents[fileId] ?: throw httpFailure(404, """{"error":{"code":404,"message":"missing"}}""")
        return bytes.toResponseBody("application/octet-stream".toMediaType())
    }

    override suspend fun createFile(
        authorization: String,
        fields: String,
        metadata: DriveFileMetadata,
    ): DriveFile {
        createException?.let { throw it }
        val id = if (metadata.mimeType == DriveFile.FOLDER_MIME) "folder-${nextId++}" else "file-${nextId++}"
        return addFile(
            id = id,
            name = metadata.name,
            mimeType = metadata.mimeType ?: "application/octet-stream",
            parents = metadata.parents,
            appProperties = metadata.appProperties,
            bytes = ByteArray(0),
        )
    }

    override suspend fun initResumableUpload(
        authorization: String,
        uploadType: String,
        fields: String,
        contentLength: String,
        contentType: String,
        metadata: RequestBody,
    ): Response<ResponseBody> {
        initErrorCode?.let { code ->
            return Response.error(code, initErrorBody.toResponseBody("application/json".toMediaType()))
        }
        val buffer = Buffer()
        metadata.writeTo(buffer)
        val text = buffer.readUtf8()
        pendingMetadata = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString(DriveFileMetadata.serializer(), text)
        pendingBytes = ByteArray(0)
        pendingChunks = mutableListOf()
        pendingId = "upload-${nextId++}"
        val headers = if (initMissingLocation) headersOf() else headersOf("Location", "https://upload.session/$pendingId")
        return Response.success("".toResponseBody("text/plain".toMediaType()), headers)
    }

    override suspend fun uploadChunk(
        url: String,
        authorization: String,
        contentRange: String,
        contentType: String,
        chunk: RequestBody,
    ): Response<ResponseBody> {
        chunkException?.let { throw it }
        chunkRanges += contentRange
        val buffer = Buffer()
        chunk.writeTo(buffer)
        pendingChunks += buffer.readByteArray()
        val scripted = chunkScript.removeFirstOrNull()
        return when (scripted) {
            is ChunkResult.Error -> Response.error(
                scripted.code,
                scripted.body.toResponseBody("application/json".toMediaType()),
            )
            ChunkResult.NeedContinue308 -> rawResponse(308, url, "".toResponseBody("text/plain".toMediaType()))
            else -> {
                val bytes = pendingChunks.fold(ByteArray(0)) { acc, part -> acc + part }
                val meta = pendingMetadata ?: DriveFileMetadata(name = "unknown")
                val file = addFile(
                    id = pendingId,
                    name = meta.name,
                    mimeType = meta.mimeType ?: "application/octet-stream",
                    parents = meta.parents,
                    appProperties = meta.appProperties,
                    bytes = bytes,
                )
                Response.success(
                    // Body must parse as DriveFile JSON.
                    kotlinx.serialization.json.Json.encodeToString(DriveFile.serializer(), file)
                        .toResponseBody("application/json".toMediaType()),
                )
            }
        }
    }

    override suspend fun updateMedia(
        authorization: String,
        fileId: String,
        uploadType: String,
        fields: String,
        bytes: RequestBody,
    ): DriveFile {
        updateException?.let { throw it }
        val existing = files[fileId] ?: throw httpFailure(404, """{"error":{"code":404,"message":"missing"}}""")
        val buffer = Buffer()
        bytes.writeTo(buffer)
        val body = buffer.readByteArray()
        contents[fileId] = body
        val updated = existing.copy(size = body.size.toString())
        files[fileId] = updated
        return updated
    }

    override suspend fun deleteFile(authorization: String, fileId: String): Response<Unit> {
        if (deleteResponses.isNotEmpty()) return deleteResponses.removeFirst()
        files.remove(fileId)
        contents.remove(fileId)
        return Response.success(Unit)
    }

    override suspend fun createPermission(
        authorization: String,
        fileId: String,
        fields: String,
        permission: DrivePermission,
    ): DrivePermission {
        permissionException?.let { throw it }
        permissionCalls += fileId to permission
        return permission
    }

    override suspend fun token(fields: Map<String, String>): GoogleTokenResponse {
        tokenRequests += fields
        tokenException?.let { throw it }
        return tokenResponse
    }

    override suspend fun revoke(token: String): Response<Unit> {
        revokeCalls++
        return Response.success(Unit)
    }

    override suspend fun userInfo(authorization: String): GoogleUserInfo {
        userInfoTokenSeen = authorization
        userInfoException?.let { throw it }
        return userInfo
    }

    override suspend fun publicDownload(export: String, fileId: String): ResponseBody {
        publicException?.let { throw it }
        val bytes = contents[fileId] ?: throw httpFailure(404, """{"error":{"code":404,"message":"missing"}}""")
        return bytes.toResponseBody("application/octet-stream".toMediaType())
    }

    private fun rawResponse(code: Int, url: String, body: ResponseBody): Response<ResponseBody> {
        val raw = okhttp3.Response.Builder()
            .request(okhttp3.Request.Builder().url(url).build())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(code)
            .message("Resume Incomplete")
            .build()
        val ctor = Response::class.java.getDeclaredConstructor(
            okhttp3.Response::class.java,
            Any::class.java,
            ResponseBody::class.java,
        )
        ctor.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return ctor.newInstance(raw, null, body) as Response<ResponseBody>
    }

    private fun httpFailure(code: Int, body: String): HttpException =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))
}
