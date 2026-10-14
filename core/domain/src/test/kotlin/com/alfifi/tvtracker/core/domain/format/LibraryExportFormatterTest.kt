package com.alfifi.tvtracker.core.domain.format

import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LibraryExportFormatterTest {

    @Test
    fun `json export carries the metadata and every item`() {
        val json = export(itemCount = 50).toJson()

        assertThat(json).contains("\"name\": \"قائمتي\"")
        assertThat(json).contains("\"description\": \"وصف\"")
        assertThat(json).contains("\"count\": 50")
        assertThat(json).contains("\"title\": \"Title 50\"")
        assertThat(Regex("\"type\": \"movie\"").findAll(json).count()).isEqualTo(50)
    }

    @Test
    fun `json export writes a null description and null poster`() {
        val export = CustomListExport(
            listName = "L",
            description = null,
            items = listOf(LibraryItem(1, "movie", "A", null, 0)),
            exportedAt = 7L,
        )

        val json = export.toJson()

        assertThat(json).contains("\"description\": null")
        assertThat(json).contains("\"posterPath\": null")
        assertThat(json).contains("\"exportedAt\": 7")
    }

    @Test
    fun `json export escapes control characters`() {
        val export = CustomListExport(
            listName = "a \"quote\"",
            description = "line\nbreak\ttab",
            items = listOf(LibraryItem(1, "movie", "back\\slash", null, 0)),
            exportedAt = 1L,
        )

        val json = export.toJson()

        assertThat(json).contains("a \\\"quote\\\"")
        assertThat(json).contains("line\\nbreak\\ttab")
        assertThat(json).contains("back\\\\slash")
    }

    @Test
    fun `plain text export numbers the items with tmdb links`() {
        val text = export(itemCount = 3).toPlainText()

        assertThat(text).contains("1. Title 1 — https://www.themoviedb.org/movie/1")
        assertThat(text).contains("3. Title 3 — https://www.themoviedb.org/movie/3")
        assertThat(text).contains("— 3 عنصر")
    }

    @Test
    fun `plain text export uses the tv path for series`() {
        val export = CustomListExport(
            listName = "L",
            description = null,
            items = listOf(LibraryItem(5, "tv", "Show", null, 0)),
            exportedAt = 1L,
        )

        assertThat(export.toPlainText()).contains("https://www.themoviedb.org/tv/5")
    }

    @Test
    fun `a 50 item list exports in both formats`() {
        val export = export(itemCount = 50)

        assertThat(export.toJson()).isNotEmpty()
        assertThat(export.toPlainText().lines().filter { it.isNotBlank() }).hasSize(53)
    }

    private fun export(itemCount: Int) = CustomListExport(
        listName = "قائمتي",
        description = "وصف",
        items = (1..itemCount).map { index ->
            LibraryItem(
                mediaId = index.toLong(),
                mediaType = "movie",
                title = "Title $index",
                posterPath = "/p$index.jpg",
                position = index - 1,
            )
        },
        exportedAt = 1_700_000_000_000L,
    )
}
