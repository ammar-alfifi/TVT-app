package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * Wire hygiene of the uploaded backup envelope: the Telegram document is ciphertext, contains no
 * password verifier, and expired share tokens are trimmed before sealing so only live grants become
 * public snapshots. Split from [CloudSyncTest] when it crossed detekt's LargeClass threshold.
 */
class CloudSyncWireHygieneTest {

    @Test
    fun `the uploaded document is an encrypted envelope carrying no password hash`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        val session = fixture.storage.current()!!
        val raw = fixture.api.documents.values.last { it.caption != "CLOUD_INDEX" }.body
        assertThat(CloudBackupCrypto.isEnvelope(raw)).isTrue()
        assertThat(raw).doesNotContain("ammar")
        assertThat(raw).doesNotContain("passwordHash")
        assertThat(CloudBackupCrypto.decodeKey(session.encryptionKey)).isNotNull()

        val backup = fixture.lastDocumentPayload()
        assertThat(backup).doesNotContain("\"cloud_password_hash\"")
        assertThat(backup).doesNotContain("\"passwordHash\"")
    }

    @Test
    fun `a legacy pending duplicate is stripped from the next upload`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.storage.savePendingPayload(
            """{"_profile":{"username":"ammar"},"cloud_password_hash":"legacy-dup"}""",
        )

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).doesNotContain("cloud_password_hash")
        assertThat(backup).doesNotContain("legacy-dup")
    }

    @Test
    fun `expired profile tokens are trimmed before upload, valid and foreign ones kept`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.storage.savePendingPayload(
            buildJsonObject {
                put("_profile", buildJsonObject { put("username", "ammar") })
                put(
                    "_shareTokens",
                    buildJsonObject {
                        put(
                            "expired-token",
                            buildJsonObject {
                                put("type", "profile")
                                put("nolists", false)
                                put("expiresAt", "2020-01-01T00:00:00Z")
                            },
                        )
                        put(
                            "valid-token",
                            buildJsonObject {
                                put("type", "profile")
                                put("nolists", false)
                                put("expiresAt", "2999-01-01T00:00:00Z")
                            },
                        )
                        // A non-profile entry is not ours to judge: preserved untouched.
                        put("list-token", buildJsonObject { put("nolists", false) })
                    },
                )
            }.toString(),
        )

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).doesNotContain("expired-token")
        assertThat(backup).contains("valid-token")
        assertThat(backup).contains("list-token")
    }

    @Test
    fun `when every token is expired the upload emits an empty share map`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.storage.savePendingPayload(
            buildJsonObject {
                put("_profile", buildJsonObject { put("username", "ammar") })
                put(
                    "_shareTokens",
                    buildJsonObject {
                        put(
                            "expired-token",
                            buildJsonObject {
                                put("type", "profile")
                                put("expiresAt", "2020-01-01T00:00:00Z")
                            },
                        )
                    },
                )
            }.toString(),
        )

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        val shares = Json.parseToJsonElement(backup).jsonObject.getValue("_shareTokens").jsonObject
        assertThat(shares).isEmpty()
    }

    private class Fixture(
        val api: FakeTelegramApi = FakeTelegramApi(),
        val storage: FakeSessionStorage = FakeSessionStorage(),
        val export: FakeWebExport = FakeWebExport(PAYLOAD),
        val import: FakeWebImport = FakeWebImport(),
        val settings: SyncSettingsSource = FakeSyncSettings(),
    ) {
        val gateway = TelegramGateway(api, api)
        val index = CloudIndex(gateway)
        val documents = CloudDocuments(gateway)
        val backups = CloudBackupRepositoryImpl(
            sessions = storage,
            gateway = gateway,
            index = index,
            documents = documents,
            exportRepository = export,
            importRepository = import,
            settings = settings,
        )
        val accounts = CloudAccountRepositoryImpl(
            sessions = storage,
            gateway = gateway,
            index = index,
            documents = documents,
            backups = backups,
        )

        suspend fun lastDocumentPayload(): String {
            val stored = api.documents.values.last { it.caption != "CLOUD_INDEX" }
            val session = storage.current()
            val key = session?.let { CloudBackupCrypto.decodeKey(it.encryptionKey) }
            return if (session != null && key != null) {
                CloudBackupCrypto.open(stored.body, key, session.username) ?: stored.body
            } else {
                stored.body
            }
        }
    }

    private class FakeSyncSettings : SyncSettingsSource {
        override suspend fun snapshot(): SyncSettings = SyncSettings(
            theme = "dark",
            titleLanguage = "ar",
            posterLanguage = "en",
        )
    }

    private companion object {
        val PAYLOAD: String = buildJsonObject {
            put(
                "customTabs",
                """[{"id":"l1","type":"list","tabName":"قائمتي","viewType":"cards","createdAt":1}]""",
            )
            put("customTabItems_l1", """["movie:603"]""")
            put("personalRating_l1_movie_603", """{"rating":9}""")
            put("theme", "dark")
            put("animationsEnabled", "true")
            put("personalRatingScale", "10")
            put("titleLanguage", "ar")
            put("notification_history", "[]")
        }.toString()
    }
}
