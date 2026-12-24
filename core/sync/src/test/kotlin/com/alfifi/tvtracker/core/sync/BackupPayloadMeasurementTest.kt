package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * Recorded measurement of one upload: a heavy library is sealed compressed once and uploaded once,
 * staying well under the 32MB backup cap. The assertion guards the measurement path, not a size.
 */
class BackupPayloadMeasurementTest {

    @Test
    fun `a two thousand title library uploads one encrypted document`() = runTest {
        val payload = syntheticLibrary(titles = 2_000, lists = 300)
        val storage = FakeSessionStorage()
        storage.save(testCloudSession())
        val gateway = FakeDriveGateway()
        val backups = CloudBackupRepositoryImpl(
            sessions = storage,
            settings = FixedSyncSettings(),
            gateway = gateway,
            profiles = FakeProfileHeaderStore(),
            exportRepository = FakeWebExport(payload),
            importRepository = FakeWebImport(),
        )

        val started = System.nanoTime()
        val result = backups.backupNow()
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val receipt = (result as CloudResult.Success).value
        val expectedBytes = payload.toByteArray(Charsets.UTF_8).size
        println(
            "PROBE payload bytes=$expectedBytes wireBytes=${receipt.byteSize} receipt=$receipt " +
                "build+upload(fake)=${elapsedMillis}ms",
        )
        assertThat(receipt.byteSize).isGreaterThan(0)
        assertThat(receipt.byteSize).isLessThan(8 * 1024 * 1024)
        assertThat(gateway.metadata.values.count { it.appProperties?.get("tvtRole") == "backup" }).isEqualTo(1)
    }

    private fun syntheticLibrary(titles: Int, lists: Int): String = buildJsonObject {
        put(
            "customTabs",
            (1..lists).joinToString(prefix = "[", postfix = "]") { id ->
                """{"id":"l$id","type":"list","tabName":"قائمة $id","viewType":"cards","createdAt":$id}"""
            },
        )
        (1..lists).forEach { listId ->
            put(
                "customTabItems_l$listId",
                (1..7).joinToString(prefix = "[", postfix = "]") { "movie:${listId * 10 + it}" },
            )
        }
        (1..titles).forEach { id ->
            put(
                "personalRating_movie:$id",
                """{"rating":${id % 10},"reviewed":false,"liked":false,"watchedAt":1700000000000}""",
            )
        }
        put("theme", "dark")
        put("titleLanguage", "ar")
        put("personalRatingScale", "10")
        put("animationsEnabled", "true")
    }.toString()

    private class FixedSyncSettings : SyncSettingsSource {
        override suspend fun snapshot(): SyncSettings = SyncSettings(
            theme = "dark",
            titleLanguage = "ar",
            posterLanguage = "en",
        )
    }
}
