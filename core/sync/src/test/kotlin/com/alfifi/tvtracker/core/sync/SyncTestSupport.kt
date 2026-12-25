@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.PreparedProfileImage
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.network.model.DriveFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/** Fixed synthetic key/salt/binding for tests that exercise the repository without OAuth. */
internal val TEST_KEY: ByteArray = ByteArray(32) { 7 }
internal val TEST_SALT: ByteArray = ByteArray(16) { 3 }
internal const val TEST_BINDING = "binding-aaaa"
internal const val TEST_BACKUP_ID = "backup-id-1"
internal const val TEST_PASSWORD = "Secret123"
internal const val TEST_REFRESH = "refresh-token-1"

internal fun testCloudSession(
    accountLabel: String = "ammar@example.com",
    accountBinding: String = TEST_BINDING,
    displayName: String = "أمّار",
    profileImage: String? = null,
    profileImageSet: Boolean = profileImage != null,
    configured: Boolean = true,
    latestFileId: String? = null,
    needsReconnect: Boolean = false,
): CloudSession = CloudSession(
    accountLabel = accountLabel,
    accountBinding = accountBinding,
    displayName = displayName,
    encryptionKey = if (configured) CloudBackupCrypto.encode(TEST_KEY) else "",
    keySalt = if (configured) CloudBackupCrypto.encode(TEST_SALT) else "",
    iterations = if (configured) CloudBackupCrypto.ITERATIONS else 0,
    backupId = if (configured) TEST_BACKUP_ID else "",
    refreshToken = TEST_REFRESH,
    backupsFolderId = "folder-backups",
    sharesFolderId = "folder-shares",
    latestFileId = latestFileId,
    profileImage = profileImage,
    profileImageSet = profileImageSet,
    needsReconnect = needsReconnect,
)

internal class FakeProfileHeaderStore(
    initialName: String = "أمّار",
    initialImage: String? = null,
) : ProfileHeaderStore {
    val state = MutableStateFlow(UserProfile(displayName = initialName, imageUrl = initialImage))
    override val profile: Flow<UserProfile> = state

    override suspend fun setProfile(imageUrl: String?) {
        state.update { it.copy(imageUrl = imageUrl) }
    }

    override suspend fun setDisplayName(displayName: String) {
        state.update { it.copy(displayName = displayName) }
    }

    override suspend fun syncCloud(imageUrl: String?) {
        state.update { it.copy(imageUrl = imageUrl) }
    }

    var preparedRemote: PreparedProfileImage? = PreparedProfileImage(
        localImage = "file:///avatar.jpg",
        cloudImage = "data:image/png;base64,AA",
    )
    val preparedRemoteSources = mutableListOf<String?>()

    override suspend fun prepareProfileImage(source: String?): PreparedProfileImage? {
        preparedRemoteSources += source
        val value = source?.trim().orEmpty()
        return if (value.startsWith("https://") || value.startsWith("file://")) preparedRemote else null
    }

    override suspend fun clear() {
        state.value = UserProfile(displayName = DEFAULT_PROFILE_NAME)
    }
}

internal class FakeOAuthClient : GoogleOAuthClient {
    var authUrl: CloudResult<String> = CloudResult.Success("https://accounts.google.com/o/oauth2/v2/auth?state=s1")
    var exchangeResult: CloudResult<GoogleIdentity> = CloudResult.Success(
        GoogleIdentity(
            accessToken = "access-1",
            refreshToken = TEST_REFRESH,
            accountLabel = "ammar@example.com",
            accountBinding = TEST_BINDING,
        ),
    )
    var tokenResult: CloudResult<String> = CloudResult.Success("access-1")
    var revoked: String? = null
    var accessCalls = 0
    var forcedRefreshCalls = 0
    var cleared = false
    var remembered: String? = null

    override fun authorizationUrl(): CloudResult<String> = authUrl
    override suspend fun exchange(callbackUri: String): CloudResult<GoogleIdentity> = exchangeResult
    override suspend fun accessToken(forceRefresh: Boolean): CloudResult<String> {
        accessCalls++
        if (forceRefresh) forcedRefreshCalls++
        return tokenResult
    }
    override fun rememberAccessToken(token: String) {
        remembered = token
    }
    override fun clearAccessToken() {
        cleared = true
    }
    override suspend fun revoke(refreshToken: String): CloudResult<Unit> {
        revoked = refreshToken
        return CloudResult.Success(Unit)
    }
}

internal class FakeDriveGateway : GoogleDriveGateway {
    val files = mutableMapOf<String, ByteArray>()
    val metadata = mutableMapOf<String, DriveFile>()
    val deletedIds = mutableListOf<String>()
    val updatedShareIds = mutableListOf<String>()
    var discoverResult: CloudResult<DriveFolders>? = null
    var uploadFailure: CloudResult.Failure? = null
    var downloadFailure: CloudResult.Failure? = null
    var verifyFailure: CloudResult.Failure? = null
    var shareFailure: CloudResult.Failure? = null
    var updateShareFailure: CloudResult.Failure? = null
    var deleteFailure: CloudResult.Failure? = null
    var deleteAppDataFailure: CloudResult.Failure? = null
    var latestOverride: DriveFile? = null
    var latestInclude = true
    private var sequence = 0

    fun addBackup(fileId: String, bytes: ByteArray, folderId: String = "folder-backups", time: String = "2026-01-01T00:00:00Z"): DriveFile {
        files[fileId] = bytes
        val file = DriveFile(
            id = fileId,
            name = "tvt-backup-$fileId.tvt",
            mimeType = "application/octet-stream",
            createdTime = time,
            appProperties = mapOf("tvtRole" to "backup", "tvtSchema" to "1"),
            size = bytes.size.toString(),
            parents = listOf(folderId),
        )
        metadata[fileId] = file
        return file
    }

    fun addShare(fileId: String, bytes: ByteArray, folderId: String = "folder-shares"): DriveFile {
        files[fileId] = bytes
        val file = DriveFile(
            id = fileId,
            name = "tvt-share-$fileId.tvt",
            createdTime = "2026-01-01T00:00:00Z",
            appProperties = mapOf("tvtRole" to "share", "tvtSchema" to "1"),
            size = bytes.size.toString(),
            parents = listOf(folderId),
        )
        metadata[fileId] = file
        return file
    }

    override suspend fun discover(): CloudResult<DriveFolders> = discoverResult
        ?: CloudResult.Success(
            DriveFolders(
                backupsFolderId = "folder-backups",
                sharesFolderId = "folder-shares",
                latestFileId = if (latestInclude) latestBackupFile()?.id else null,
                latestBackupAt = if (latestInclude) {
                    latestBackupFile()?.createdTime?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                } else {
                    null
                },
            ),
        )

    private fun latestBackupFile(): DriveFile? =
        latestOverride ?: metadata.values.filter { it.appProperties?.get("tvtRole") == "backup" }
            .maxByOrNull { it.createdTime ?: "" }

    override suspend fun latestBackup(folderId: String): CloudResult<DriveFile?> =
        if (discoverResult is CloudResult.Failure) discoverResult as CloudResult.Failure
        else CloudResult.Success(latestBackupFile())

    override suspend fun listBackupFiles(folderId: String): CloudResult<List<DriveFile>> =
        CloudResult.Success(
            metadata.values.filter { it.appProperties?.get("tvtRole") == "backup" && folderId in it.parents.orEmpty() }
                .sortedByDescending { it.createdTime.orEmpty() },
        )

    override suspend fun uploadBackup(folderId: String, name: String, bytes: ByteArray): CloudResult<DriveFile> {
        uploadFailure?.let { return it }
        sequence++
        val id = "b-$sequence"
        return CloudResult.Success(
            addBackup(id, bytes, folderId, time = "2026-01-01T00:00:${sequence.toString().padStart(2, '0')}Z"),
        )
    }

    override suspend fun verifyBackupFile(fileId: String, expectedBytes: Int): CloudResult<Unit> {
        verifyFailure?.let { return it }
        val bytes = files[fileId] ?: return CloudResult.Failure(CloudFailure.NOT_FOUND)
        return if (bytes.size == expectedBytes) CloudResult.Success(Unit)
        else CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
    }

    override suspend fun downloadBackup(fileId: String, maxBytes: Int): CloudResult<String> {
        downloadFailure?.let { return it }
        val bytes = files[fileId] ?: return CloudResult.Failure(CloudFailure.NOT_FOUND)
        return CloudResult.Success(bytes.toString(Charsets.UTF_8))
    }

    override suspend fun deleteFile(fileId: String): CloudResult<Unit> {
        deleteFailure?.let { return it }
        deletedIds += fileId
        files.remove(fileId)
        metadata.remove(fileId)
        return CloudResult.Success(Unit)
    }

    override suspend fun createShareFile(folderId: String, name: String, bytes: ByteArray): CloudResult<String> {
        shareFailure?.let { return it }
        sequence++
        val id = "s-$sequence"
        addShare(id, bytes, folderId)
        return CloudResult.Success(id)
    }

    override suspend fun updateShareFile(fileId: String, bytes: ByteArray): CloudResult<Unit> {
        updateShareFailure?.let { return it }
        if (fileId !in files) return CloudResult.Failure(CloudFailure.NOT_FOUND)
        files[fileId] = bytes
        updatedShareIds += fileId
        return CloudResult.Success(Unit)
    }

    override suspend fun deleteAppData(backupsFolderId: String, sharesFolderId: String): CloudResult<Unit> {
        deleteAppDataFailure?.let { return it }
        val ids = metadata.values.filter { file ->
            backupsFolderId in file.parents.orEmpty() || sharesFolderId in file.parents.orEmpty()
        }.map { it.id }.toList() + listOf(backupsFolderId, sharesFolderId).filter { it.isNotBlank() }
        ids.forEach { id ->
            deletedIds += id
            files.remove(id)
            metadata.remove(id)
        }
        return CloudResult.Success(Unit)
    }

    override suspend fun publicDownload(fileId: String, maxBytes: Int): CloudResult<String> {
        val bytes = files[fileId] ?: return CloudResult.Failure(CloudFailure.INVALID_SHARE)
        return CloudResult.Success(bytes.toString(Charsets.UTF_8))
    }
}

internal class FakeSyncSettings : SyncSettingsSource {
    override suspend fun snapshot(): SyncSettings = SyncSettings(
        theme = "dark",
        titleLanguage = "ar",
        posterLanguage = "en",
    )
}

internal val SAMPLE_PAYLOAD: String = buildJsonObject {
    put(
        "customTabs",
        """[{"id":"l1","type":"list","tabName":"قائمتي","viewType":"cards","createdAt":1}]""",
    )
    put("customTabItems_l1", """["movie:603"]""")
    put("personalRating_l1_movie:603", """{"rating":9,"reviewed":false,"liked":true}""")
    put("theme", "dark")
    put("animationsEnabled", "true")
    put("personalRatingScale", "10")
    put("titleLanguage", "ar")
    put("notification_history", "[]")
}.toString()

internal val RESTORED_PAYLOAD: String = buildJsonObject {
    put("customTabs", "[]")
    put("theme", "light")
    put("unlocked_badges", """["first_list"]""")
    put("_profile", buildJsonObject { put("username", "أمّار") })
    put("personalRatingScale", "10")
    put("animationsEnabled", "true")
}.toString()
