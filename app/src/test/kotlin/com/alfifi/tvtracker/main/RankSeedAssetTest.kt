package com.alfifi.tvtracker.main

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/**
 * Guards the bundled bootstrap ranking (`scripts/gen-rank-seed.mjs` output): both kinds carry a
 * dense rank order by IMDb votes, so "الأكثر رواجاً"/"الأعلى تقييماً" can order the very first run
 * from the seed alone.
 */
class RankSeedAssetTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `the seed carries a dense vote ranking for both kinds`() {
        val root = json.parseToJsonElement(seedText()).jsonObject
        val items = root.getValue("items").jsonArray.map { it.jsonObject }

        assertThat(items.size).isAtLeast(350)

        listOf("movie", "tv").forEach { kind ->
            val rows = items.filter { it.getValue("kind").jsonPrimitive.content == kind }
            assertThat(rows.size).isAtLeast(190)
            // Dense 1..N rank order.
            assertThat(rows.map { it.getValue("rank").jsonPrimitive.content.toInt() })
                .isEqualTo((1..rows.size).toList())
            // Sorted by votes desc (unknown votes last).
            val votes = rows.map {
                it["votes"]?.jsonPrimitive?.content?.toIntOrNull() ?: Int.MIN_VALUE
            }
            assertThat(votes).isEqualTo(votes.sortedDescending())
            // Every row is linkable and displayable.
            rows.forEach { row ->
                assertThat(row.getValue("imdbId").jsonPrimitive.content).startsWith("tt")
                assertThat(row.getValue("title").jsonPrimitive.content).isNotEmpty()
            }
        }
    }

    private fun seedText(): String =
        File("src/main/assets/rank-seed.json").takeIf { it.exists() }?.readText()
            ?: File("app/src/main/assets/rank-seed.json").readText()
}
