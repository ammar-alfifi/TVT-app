package com.alfifi.tvtracker.core.sync

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * The structural reason G1 cannot happen again: **every table whose write triggers an upload must
 * have a route into the payload**.
 *
 * A table in [BackupTriggerPolicy.WATCHED_TABLES] that no export code reads is worse than a missing
 * table — a definition saved, an exception hidden or a folder renamed would upload a document that
 * does not contain it, and the change would be lost on the next restore without an error anywhere.
 *
 * The map below is the contract, one line per watched table: the payload keys its rows become. A new
 * watched table fails this test until someone writes where its data goes — and a key is only
 * accepted when the export code actually mentions it, which is the half that catches a correct map
 * with a forgotten writer.
 */
class BackupPayloadCoverageTest {

    @Test
    fun `every watched table has a route into the payload`() {
        assertWithMessage(
            "BackupTriggerPolicy.WATCHED_TABLES and this contract disagree: state where a new " +
                "table's rows are exported, or why the table is not exported.",
        )
            .that(ROUTES.keys)
            .containsExactlyElementsIn(BackupTriggerPolicy.WATCHED_TABLES.toList())
    }

    @Test
    fun `every routed payload key is written by the export code`() {
        val sources = webimportSources()
        val missing = ROUTES.flatMap { (table, keys) ->
            keys.filterNot { key -> sources.any { source -> source.contains(key) } }
                .map { key -> "$table → $key is routed but no export code writes it" }
        }

        assertWithMessage("payload keys routed but never written:\n${missing.joinToString("\n")}")
            .that(missing)
            .isEmpty()
    }

    /** The export/encode code, whose text is where a payload key has to appear to be written. */
    private fun webimportSources(): List<String> =
        File(repoRoot(), "core/data/src/main/kotlin/com/alfifi/tvtracker/core/data/webimport")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.readText() }
            .toList()

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    private companion object {
        /** `table → the payload keys its data lands in`. */
        val ROUTES: Map<String, List<String>> = mapOf(
            // Lists and folders become `customTabs` plus one `customTabItems_<id>` array per list.
            "custom_lists" to listOf("KEY_TABS"),
            "list_folders" to listOf("KEY_TABS"),
            "custom_list_items" to listOf("KEY_ITEMS_PREFIX"),
            // The app-owned definition block: the definition itself and its exceptions.
            "smart_list_definitions" to listOf("KEY_SMART_LISTS"),
            "smart_list_exclusions" to listOf("KEY_SMART_LISTS"),
            // The personal library: the details pages' flat keys and the two watchlist arrays.
            "user_media" to listOf("KEY_PERSONAL_PREFIX"),
            // Per-episode progress has no web equivalent, so it travels in the app's own block.
            "episodes" to listOf("KEY_EPISODE_PROGRESS"),
            "favorite_people" to listOf("KEY_FAVORITE_PEOPLE"),
            "notification_follows" to listOf("KEY_SUBSCRIPTIONS"),
            // The seal's count becomes each episode row's `st` (season total).
            "season_numbering" to listOf("KEY_EPISODE_PROGRESS"),
        )
    }
}
