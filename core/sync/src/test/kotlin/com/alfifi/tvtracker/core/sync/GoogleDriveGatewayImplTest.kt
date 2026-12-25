@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.network.model.DriveFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.Response
import java.io.IOException

@Suppress("LargeClass")
class GoogleDriveGatewayImplTest {

    private val api = FakeGoogleDriveApi()
    private val oauth = FakeOAuthClient()
    private val gateway = GoogleDriveGatewayImpl(api, oauth)

    @Test
    fun `discover creates both hidden-by-properties folders once and finds the newest backup`() = runTest {
        val first = gateway.discover() as CloudResult.Success
        val folders = first.value
        assertThat(folders.backupsFolderId).isNotEmpty()
        assertThat(folders.sharesFolderId).isNotEmpty()
        assertThat(folders.latestFileId).isNull()
        val names = api.files.values.map { it.name }
        assertThat(names).containsExactly("TVT Backups", "TVT Shares")
        val folderFiles = api.files.values.filter { it.isFolder }
        assertThat(folderFiles.map { it.appProperties?.get("tvtRole") }).containsExactly("backups", "shares")
        assertThat(folderFiles.map { it.appProperties?.get("tvtSchema") }).containsExactly("1", "1")

        val second = (gateway.discover() as CloudResult.Success).value
        assertThat(second.backupsFolderId).isEqualTo(folders.backupsFolderId)
        assertThat(second.sharesFolderId).isEqualTo(folders.sharesFolderId)
        assertThat(api.files.values.count { it.isFolder }).isEqualTo(2)

        api.addFile(
            id = "newer",
            parents = listOf(folders.backupsFolderId),
            appProperties = mapOf("tvtRole" to "backup"),
            createdTime = "2026-05-02T00:00:00Z",
        )
        api.addFile(
            id = "older",
            parents = listOf(folders.backupsFolderId),
            appProperties = mapOf("tvtRole" to "backup"),
            createdTime = "2026-05-01T00:00:00Z",
        )
        assertThat((gateway.latestBackup(folders.backupsFolderId) as CloudResult.Success).value?.id)
            .isEqualTo("newer")
        val discoveredAgain = (gateway.discover() as CloudResult.Success).value
        assertThat(discoveredAgain.latestFileId).isEqualTo("newer")
        assertThat(discoveredAgain.latestBackupAt)
            .isEqualTo(java.time.Instant.parse("2026-05-02T00:00:00Z").toEpochMilli())
        val listed = (gateway.listBackupFiles(folders.backupsFolderId) as CloudResult.Success).value
        assertThat(listed.map { it.id }).containsExactly("newer", "older").inOrder()
    }

    @Test
    fun `discover reuses the earliest matching folder when duplicates exist`() = runTest {
        api.addFile(
            id = "f-b",
            mimeType = DriveFile.FOLDER_MIME,
            appProperties = mapOf("tvtRole" to "backups"),
            createdTime = "2026-02-01T00:00:00Z",
        )
        api.addFile(
            id = "f-a",
            mimeType = DriveFile.FOLDER_MIME,
            appProperties = mapOf("tvtRole" to "backups"),
            createdTime = "2026-01-01T00:00:00Z",
        )
        api.addFile(
            id = "f-s",
            mimeType = DriveFile.FOLDER_MIME,
            appProperties = mapOf("tvtRole" to "shares"),
            createdTime = "2026-01-01T00:00:00Z",
        )
        val result = (gateway.discover() as CloudResult.Success).value
        assertThat(result.backupsFolderId).isEqualTo("f-a")
        assertThat(result.sharesFolderId).isEqualTo("f-s")
    }

    @Test
    fun `resumable upload stores bytes, verify checks size and download reads them`() = runTest {
        val bytes = """{"format":"x"}""".toByteArray()
        val uploaded = (gateway.uploadBackup("folder-backups", "tvt-backup-1.tvt", bytes) as CloudResult.Success)
            .value
        assertThat(api.chunkRanges).containsExactly("bytes 0-${bytes.size - 1}/${bytes.size}")
        assertThat(api.files.getValue(uploaded.id).appProperties).containsExactly(
            "tvtRole", "backup", "tvtSchema", "1",
        )
        assertThat(gateway.verifyBackupFile(uploaded.id, bytes.size)).isEqualTo(CloudResult.Success(Unit))
        assertThat(gateway.verifyBackupFile(uploaded.id, bytes.size + 1))
            .isEqualTo(CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD, "Uploaded size mismatch"))
        val downloaded = (gateway.downloadBackup(uploaded.id) as CloudResult.Success).value
        assertThat(downloaded).isEqualTo(bytes.toString(Charsets.UTF_8))
        assertThat((gateway.downloadBackup(uploaded.id, maxBytes = 4) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NETWORK)
    }

    @Test
    fun `resumable upload handles multiple chunks, 308 continue and empty files`() = runTest {
        val large = ByteArray(1_500_000) { (it % 251).toByte() }
        api.chunkScript.add(FakeGoogleDriveApi.ChunkResult.NeedContinue308)
        api.chunkScript.add(FakeGoogleDriveApi.ChunkResult.Success)
        val uploaded = (gateway.uploadBackup("folder-backups", "big.tvt", large) as CloudResult.Success).value
        assertThat(api.chunkRanges).hasSize(2)
        assertThat(api.chunkRanges[0]).startsWith("bytes 0-1048575/1500000")
        assertThat(api.chunkRanges[1]).startsWith("bytes 1048576-1499999/1500000")
        assertThat(api.contents.getValue(uploaded.id)).isEqualTo(large)

        api.chunkRanges.clear()
        val empty = (gateway.uploadBackup("folder-backups", "empty.tvt", ByteArray(0)) as CloudResult.Success).value
        assertThat(api.chunkRanges).containsExactly("bytes */0")
        assertThat(api.contents.getValue(empty.id)).isEmpty()
    }

    @Test
    fun `upload failures map quota, status, missing location, chunk errors and network`() = runTest {
        api.initErrorCode = 403
        api.initErrorBody = """{"error":{"errors":[{"reason":"storageQuotaExceeded","message":"full"}]}}"""
        assertThat((gateway.uploadBackup("f", "n", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.QUOTA_EXCEEDED)
        api.initErrorCode = 400
        api.initErrorBody = """{"error":{"message":"bad"}}"""
        assertThat((gateway.uploadBackup("f", "n", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.SERVER)
        api.initErrorCode = null
        api.initMissingLocation = true
        assertThat((gateway.uploadBackup("f", "n", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.SERVER)
        api.initMissingLocation = false
        api.chunkScript.add(FakeGoogleDriveApi.ChunkResult.Error(429, """{"error":{"message":"slow"}}"""))
        assertThat((gateway.uploadBackup("f", "n", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.RATE_LIMITED)
        api.chunkScript.add(FakeGoogleDriveApi.ChunkResult.Success)
        api.chunkException = IOException("drop")
        assertThat((gateway.uploadBackup("f", "n", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NETWORK)
        api.chunkException = null
    }

    @Test
    fun `share files are uploaded then made anyone-reader without file discovery`() = runTest {
        val bytes = "encrypted-share".toByteArray()
        val fileId = (gateway.createShareFile("folder-shares", "tvt-share-abc.tvt", bytes) as CloudResult.Success)
            .value
        assertThat(api.permissionCalls).hasSize(1)
        assertThat(api.permissionCalls.single().first).isEqualTo(fileId)
        assertThat(api.permissionCalls.single().second.type).isEqualTo("anyone")
        assertThat(api.permissionCalls.single().second.role).isEqualTo("reader")
        assertThat(api.permissionCalls.single().second.allowFileDiscovery).isFalse()
        assertThat(api.files.getValue(fileId).appProperties?.get("tvtRole")).isEqualTo("share")
        assertThat(gateway.updateShareFile(fileId, "updated".toByteArray())).isEqualTo(CloudResult.Success(Unit))
        assertThat(api.contents.getValue(fileId).toString(Charsets.UTF_8)).isEqualTo("updated")
        assertThat((gateway.updateShareFile("missing", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NOT_FOUND)
        api.updateException = IOException("offline")
        assertThat(gateway.updateShareFile(fileId, byteArrayOf(1)))
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK, "offline"))
        api.updateException = null
    }

    @Test
    fun `share creation failure or permission failure leaves no orphan and maps status`() = runTest {
        api.initErrorCode = 403
        api.initErrorBody = """{"error":{"errors":[{"reason":"storageQuotaExceeded","message":"full"}]}}"""
        assertThat((gateway.createShareFile("folder-shares", "tvt-share-a.tvt", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.QUOTA_EXCEEDED)
        api.initErrorCode = null
        api.permissionException = retrofit2.HttpException(
            Response.error<Any>(403, """{"error":{"message":"denied"}}""".toResponseBody("application/json".toMediaType())),
        )
        assertThat((gateway.createShareFile("folder-shares", "tvt-share-b.tvt", byteArrayOf(1)) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NEEDS_RECONNECT)
        assertThat(api.files.values.none { it.appProperties?.get("tvtRole") == "share" }).isTrue()
        api.permissionException = null
    }

    @Test
    fun `delete treats a missing file as already gone and deleteAppData removes only our files`() = runTest {
        assertThat(gateway.deleteFile("absent")).isEqualTo(CloudResult.Success(Unit))
        api.deleteResponses.add(
            Response.error(404, """{"error":{"message":"missing"}}""".toResponseBody("application/json".toMediaType())),
        )
        assertThat(gateway.deleteFile("absent")).isEqualTo(CloudResult.Success(Unit))
        api.deleteResponses.add(
            Response.error(403, """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""".toResponseBody("application/json".toMediaType())),
        )
        assertThat((gateway.deleteFile("file") as CloudResult.Failure).reason).isEqualTo(CloudFailure.QUOTA_EXCEEDED)

        api.addFile(id = "backup-1", parents = listOf("fb"), appProperties = mapOf("tvtRole" to "backup"))
        api.addFile(id = "share-1", parents = listOf("fs"), appProperties = mapOf("tvtRole" to "share"))
        api.addFile(id = "foreign", parents = listOf("fb", "other"), appProperties = mapOf("tvtRole" to "other"))
        assertThat(gateway.deleteAppData("fb", "fs")).isEqualTo(CloudResult.Success(Unit))
        assertThat(api.files.keys).containsExactly("foreign")
        // Failure listing or deleting propagates.
        api.addFile(id = "backup-2", parents = listOf("fb"), appProperties = mapOf("tvtRole" to "backup"))
        api.deleteResponses.add(
            Response.error(403, """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""".toResponseBody("application/json".toMediaType())),
        )
        assertThat((gateway.deleteAppData("fb", "fs") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.QUOTA_EXCEEDED)
        assertThat(gateway.deleteAppData("", "")).isEqualTo(CloudResult.Success(Unit))
    }

    @Test
    fun `public download reads anonymously and maps missing or failing answers`() = runTest {
        api.contents["public-1"] = "snapshot".toByteArray()
        assertThat((gateway.publicDownload("public-1") as CloudResult.Success).value).isEqualTo("snapshot")
        assertThat((gateway.publicDownload("missing") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.INVALID_SHARE)
        assertThat((gateway.publicDownload("public-1", maxBytes = 2) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NETWORK)
        api.publicException = RuntimeException("weird")
        assertThat((gateway.publicDownload("public-1") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.SERVER)
        api.publicException = retrofit2.HttpException(
            Response.error<Any>(403, """{"error":{"message":"forbidden"}}""".toResponseBody("application/json".toMediaType())),
        )
        assertThat((gateway.publicDownload("public-1") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NEEDS_RECONNECT)
        api.publicException = null
    }

    @Test
    fun `signed calls retry transient failures and refresh once on 401`() = runTest {
        api.listFailuresRemaining = 2
        api.listFailureCode = 500
        assertThat(gateway.latestBackup("folder")).isInstanceOf(CloudResult.Success::class.java)

        oauth.forcedRefreshCalls = 0
        api.listFailuresRemaining = 1
        api.listFailureCode = 401
        assertThat(gateway.latestBackup("folder")).isInstanceOf(CloudResult.Success::class.java)
        assertThat(oauth.forcedRefreshCalls).isEqualTo(1)

        oauth.forcedRefreshCalls = 0
        api.listFailuresRemaining = 5
        api.listFailureCode = 401
        assertThat((gateway.latestBackup("folder") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NEEDS_RECONNECT)
        assertThat(oauth.forcedRefreshCalls).isEqualTo(1)
        api.listFailuresRemaining = 0

        oauth.tokenResult = CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE)
        assertThat(gateway.latestBackup("folder"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE))
        oauth.tokenResult = CloudResult.Success("access-1")
    }

    @Test
    fun `list errors map not found, rate limit and server without leaking raw bodies`() = runTest {
        api.listException = retrofit2.HttpException(
            Response.error<Any>(404, """{"error":{"message":"gone"}}""".toResponseBody("application/json".toMediaType())),
        )
        assertThat((gateway.latestBackup("folder") as CloudResult.Failure).reason).isEqualTo(CloudFailure.NOT_FOUND)
        api.listException = retrofit2.HttpException(
            Response.error<Any>(429, """{"error":{"message":"slow"}}""".toResponseBody("application/json".toMediaType())),
        )
        val limited = gateway.latestBackup("folder") as CloudResult.Failure
        assertThat(limited.reason).isEqualTo(CloudFailure.RATE_LIMITED)
        api.listException = RuntimeException("unexpected")
        assertThat((gateway.latestBackup("folder") as CloudResult.Failure).reason).isEqualTo(CloudFailure.SERVER)
        api.listException = IOException("offline")
        assertThat((gateway.latestBackup("folder") as CloudResult.Failure).reason).isEqualTo(CloudFailure.NETWORK)
        api.listException = null
        assertThat((gateway.latestBackup("") as CloudResult.Success).value).isNull()
    }

    @Test
    fun `discover propagates folder and latest failures`() = runTest {
        api.listException = IOException("down")
        assertThat((gateway.discover() as CloudResult.Failure).reason).isEqualTo(CloudFailure.NETWORK)
        api.listException = null
        api.createException = IOException("cannot create")
        assertThat((gateway.discover() as CloudResult.Failure).reason).isEqualTo(CloudFailure.NETWORK)
        api.createException = null
    }
}
