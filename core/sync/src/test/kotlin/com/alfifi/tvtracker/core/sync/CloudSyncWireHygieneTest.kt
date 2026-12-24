@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.time.Instant

/**
 * Wire hygiene: backup ciphertext and Drive metadata never carry the account email, display name,
 * library titles, password verifier or share tokens; expired tokens are trimmed and public files
 * are scoped copies kept apart from the private backup folder.
 */
class CloudSyncWireHygieneTest {

    @Test
    fun `backup ciphertext and drive metadata carry no account, title or password data`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(displayName = "الاسم الخاص"))
        fixture.backups.backupNow()

        val session = fixture.storage.current()!!
        val fileId = session.latestFileId!!
        val raw = fixture.gateway.files.getValue(fileId).toString(Charsets.UTF_8)
        assertThat(CloudBackupCrypto.isEnvelope(raw)).isTrue()
        assertThat(raw).doesNotContain(TEST_BINDING)
        assertThat(raw).doesNotContain("ammar@example.com")
        assertThat(raw).doesNotContain("الاسم الخاص")
        assertThat(raw).doesNotContain("movie:603")
        assertThat(raw).doesNotContain("passwordHash")

        val backup = fixture.lastPayload()
        assertThat(backup).contains("\"accountBinding\":\"$TEST_BINDING\"")
        assertThat(backup).doesNotContain("passwordHash")
        assertThat(backup).doesNotContain("cloud_password_hash")
        assertThat(backup).doesNotContain("cloud_username")

        val meta = fixture.gateway.metadata.getValue(fileId)
        assertThat(meta.name).startsWith("tvt-backup-")
        assertThat(meta.name).doesNotContain("ammar")
        assertThat(meta.name).doesNotContain("الاسم الخاص")
        assertThat(meta.appProperties).containsExactly("tvtRole", "backup", "tvtSchema", "1")
        assertThat(meta.parents).containsExactly("folder-backups")
    }

    @Test
    fun `password verifier duplicates and expired share tokens are stripped before sealing`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.storage.savePendingPayload(
            buildJsonObject {
                put("_profile", buildJsonObject { put("username", "أمّار") })
                put("cloud_password_hash", "legacy-dup")
                put("cloud_username", "old-name")
                put(
                    "_shareTokens",
                    buildJsonObject {
                        put("expired-token", buildJsonObject {
                            put("type", "profile")
                            put("nolists", false)
                            put("expiresAt", "2020-01-01T00:00:00Z")
                        })
                        put("valid-token", buildJsonObject {
                            put("type", "profile")
                            put("nolists", false)
                            put("expiresAt", "2999-01-01T00:00:00Z")
                        })
                        put("unknown", buildJsonObject { put("nolists", false) })
                    },
                )
            }.toString(),
        )

        assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastPayload()
        assertThat(backup).doesNotContain("legacy-dup")
        assertThat(backup).doesNotContain("cloud_password_hash")
        assertThat(backup).doesNotContain("cloud_username")
        assertThat(backup).doesNotContain("expired-token")
        assertThat(backup).contains("valid-token")
        // A non-share entry is not a token and is preserved untouched.
        assertThat(backup).contains("\"unknown\"")
    }

    @Test
    fun `public share files are scoped copies with no secrets in metadata`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(displayName = "الاسم الخاص"))
        fixture.backups.backupNow()
        val full = (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val noLists = (fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS) as CloudResult.Success).value
        val list = (fixture.backups.publishListShare("قائمتي", "l1") as CloudResult.Success).value
        val all = listOf(full, noLists, list)
        all.forEach { link ->
            val fileId = link.substringAfter("file=").substringBefore("&")
            val token = link.substringAfter("token=")
            val meta = fixture.gateway.metadata.getValue(fileId)
            assertThat(meta.name).startsWith("tvt-share-")
            assertThat(meta.name).doesNotContain("الاسم الخاص")
            assertThat(meta.appProperties).containsExactly("tvtRole", "share", "tvtSchema", "1")
            assertThat(meta.parents).containsExactly("folder-shares")
            val text = fixture.gateway.files.getValue(fileId).toString(Charsets.UTF_8)
            assertThat(text).doesNotContain(token)
            assertThat(text).doesNotContain("ammar@example.com")
            assertThat(text).doesNotContain("movie:603")
            val snapshot = CloudBackupCrypto.openShare(text, token, Instant.now())!!
            assertThat(snapshot.text).doesNotContain("accountBinding")
            assertThat(snapshot.text).doesNotContain("_shareTokens")
            assertThat(snapshot.text).doesNotContain("passwordHash")
        }
        val noListsFile = noLists.substringAfter("file=").substringBefore("&")
        val noListsToken = noLists.substringAfter("token=")
        val opened = CloudBackupCrypto.openShare(
            fixture.gateway.files.getValue(noListsFile).toString(Charsets.UTF_8),
            noListsToken,
            Instant.now(),
        )!!
        assertThat(opened.noLists).isTrue()
        assertThat(opened.text).doesNotContain("customTabItems_l1")
        val listFile = list.substringAfter("file=").substringBefore("&")
        val listToken = list.substringAfter("token=")
        val listPhoto = CloudBackupCrypto.openShare(
            fixture.gateway.files.getValue(listFile).toString(Charsets.UTF_8),
            listToken,
            Instant.now(),
        )!!
        assertThat(listPhoto.listName).isEqualTo("قائمتي")
        assertThat(listPhoto.listId).isEqualTo("l1")
        assertThat(listPhoto.text).doesNotContain("notification_history")
    }

    @Test
    fun `a failing live share update never fails the backup itself`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        val link = (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val fileId = link.substringAfter("file=").substringBefore("&")
        fixture.gateway.updateShareFailure = CloudResult.Failure(CloudFailure.QUOTA_EXCEEDED)

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat(fixture.gateway.files).containsKey(fileId)
    }

    @Test
    fun `published share map stores file ids and tokens inside the encrypted backup only`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        val link = (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val token = link.substringAfter("token=")
        val payload = fixture.lastPayload()
        val shares = Json.parseToJsonElement(payload).jsonObject.getValue("_shareTokens").jsonObject
        val entry = shares.getValue(token) as JsonObject
        assertThat(entry.getValue("fileId").jsonPrimitive.content)
            .isEqualTo(link.substringAfter("file=").substringBefore("&"))
    }

    private class Fixture {
        val gateway = FakeDriveGateway()
        val storage = FakeSessionStorage()
        val profiles = FakeProfileHeaderStore()
        val backups = CloudBackupRepositoryImpl(
            sessions = storage,
            settings = FakeSyncSettings(),
            gateway = gateway,
            profiles = profiles,
            exportRepository = FakeWebExport(SAMPLE_PAYLOAD),
            importRepository = FakeWebImport(),
        )

        suspend fun lastPayload(): String {
            val session = storage.current()!!
            val key = CloudBackupCrypto.decodeKey(session.encryptionKey)!!
            val raw = gateway.files.getValue(session.latestFileId!!).toString(Charsets.UTF_8)
            return CloudBackupCrypto.open(raw, key)!!
        }
    }
}
