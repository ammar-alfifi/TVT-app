package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * Wire hygiene of the uploaded backup document (Phase 8e): no duplicated password-hash key,
 * and expired profile share tokens trimmed before upload. Split from [CloudSyncTest] when it
 * crossed detekt's LargeClass threshold; shares its fakes from this package.
 */
class CloudSyncWireHygieneTest {

    @Test
    fun `the uploaded document carries the password hash once, with no duplicated top-level key`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        val session = fixture.storage.current()!!
        val backup = fixture.api.documents.values.last { it.caption != "CLOUD_INDEX" }.body
        // `_profile.passwordHash` (written by extraKeys from the session) is the single
        // authoritative copy both clients verify against; the duplicated top-level
        // `cloud_password_hash` must not ride along (Phase 8e item 1).
        assertThat(backup).doesNotContain("\"cloud_password_hash\"")
        assertThat(backup.split(session.passwordHash).size).isEqualTo(2)
    }

    @Test
    fun `a legacy pending duplicate is stripped from the next upload`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(CloudSession("ammar", WebPasswordHasher.hash("Secret123"), syncCode = 5))
        fixture.storage.savePendingPayload(
            """{"_profile":{"username":"ammar"},"cloud_password_hash":"legacy-dup"}""",
        )

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.api.documents.values.last { it.caption != "CLOUD_INDEX" }.body
        assertThat(backup).doesNotContain("cloud_password_hash")
        assertThat(backup).doesNotContain("legacy-dup")
    }

    @Test
    fun `expired profile tokens are trimmed before upload, valid and foreign ones kept`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(CloudSession("ammar", WebPasswordHasher.hash("Secret123"), syncCode = 5))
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
        val backup = fixture.api.documents.values.last { it.caption != "CLOUD_INDEX" }.body
        assertThat(backup).doesNotContain("expired-token")
        assertThat(backup).contains("valid-token")
        assertThat(backup).contains("list-token")
    }

    @Test
    fun `when every token is expired the upload emits an empty share map`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(CloudSession("ammar", WebPasswordHasher.hash("Secret123"), syncCode = 5))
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
        val backup = fixture.api.documents.values.last { it.caption != "CLOUD_INDEX" }.body
        // Empty object, not a missing key: tvt-web fetchPublicData takes the object branch
        // for `{}` (database.js:449-456) and the lookup then fails as an invalid link
        // (:457) — the same answer a revoked token gets.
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
