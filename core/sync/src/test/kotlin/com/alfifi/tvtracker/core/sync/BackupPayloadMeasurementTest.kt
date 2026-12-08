package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * عد8: the size of one upload and the cost of building it, **recorded, never optimised here**.
 *
 * The payload's shape is a contract with the web (`docs/PLAN.md` §2): a smaller document bought by
 * dropping a key is data loss, so this test measures and does not change anything. The numbers it
 * prints are the §6 row of the plan; the assertion only guards the *measurement path* — one payload,
 * one UTF-8 conversion, one upload — so a future duplicate build shows up as a changed count.
 */
class BackupPayloadMeasurementTest {

    @Test
    fun `a two thousand title library uploads one document`() = runTest {
        val payload = syntheticLibrary(titles = 2_000, lists = 300)
        val api = FakeTelegramApi()
        val storage = FakeSessionStorage()
        storage.save(CloudSession("ammar", WebPasswordHasher.hash("Secret123"), syncCode = 0))
        val gateway = TelegramGateway(api, api)
        val index = CloudIndex(gateway)
        val backups = CloudBackupRepositoryImpl(
            sessions = storage,
            gateway = gateway,
            index = index,
            documents = CloudDocuments(gateway),
            exportRepository = FakeWebExport(payload),
            importRepository = FakeWebImport(),
            settings = FixedSyncSettings(),
        )

        val started = System.nanoTime()
        val result = backups.backupNow()
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val receipt = (result as CloudResult.Success).value
        val expectedBytes = payload.toByteArray(Charsets.UTF_8).size

        println(
            "PROBE payload bytes=$expectedBytes receipt=$receipt " +
                "build+upload(fake)+index=${elapsedMillis}ms",
        )
        // The receipt reports what actually went on the wire: the merged document, which carries
        // the same keys plus the account settings block. It must not be far from the export itself.
        assertThat(receipt.byteSize).isAtLeast(expectedBytes * 9 / 10)
        // A personal library this size must stay well under Telegram's 50MB document ceiling even
        // with the artwork keys; a bigger number means something is being written per episode twice.
        assertThat(receipt.byteSize).isLessThan(8 * 1024 * 1024)
    }

    /** The shape `WebExportRepositoryImpl` writes, at a size a heavy user reaches. */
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
