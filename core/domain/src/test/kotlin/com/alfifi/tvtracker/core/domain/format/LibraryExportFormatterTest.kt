package com.alfifi.tvtracker.core.domain.format

import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LibraryExportFormatterTest {

    @Test
    fun `a truncated export says where it stopped`() {
        val export = export(itemCount = 2).copy(isSnapshot = true, isTruncated = true)

        val text = export.toPlainText("2 عنصران", null, "هذا الملف يحمل أول 2 عنصر")

        assertThat(text).contains("هذا الملف يحمل أول 2 عنصر")
        // A stored list's JSON stays exactly what it was; a snapshot names itself.
        assertThat(export.copy(isSnapshot = false).toJson()).doesNotContain("\"snapshot\"")
        assertThat(export.toJson()).contains("\"snapshot\": true")
    }

    @Test
    fun `a snapshot export says it is a snapshot at export time`() {
        val export = export(itemCount = 2).copy(isSnapshot = true)

        val text = export.toPlainText("2 عنصران", "لقطة وقت التصدير")

        assertThat(text).contains("لقطة وقت التصدير")
        // A stored list never claims to be a snapshot of anything.
        assertThat(export.copy(isSnapshot = false).toPlainText("2 عنصران")).doesNotContain("لقطة")
    }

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
    fun `json export writes a null description and null image`() {
        val export = CustomListExport(
            listName = "L",
            description = null,
            items = listOf(item(1, imagePath = null)),
            exportedAt = 7L,
        )

        val json = export.toJson()

        assertThat(json).contains("\"description\": null")
        assertThat(json).contains("\"imagePath\": null")
        assertThat(json).contains("\"exportedAt\": 7")
    }

    @Test
    fun `json export escapes control characters`() {
        val export = CustomListExport(
            listName = "a \"quote\"",
            description = "line\nbreak\ttab",
            items = listOf(item(1, title = "back\\slash")),
            exportedAt = 1L,
        )

        val json = export.toJson()

        assertThat(json).contains("a \\\"quote\\\"")
        assertThat(json).contains("line\\nbreak\\ttab")
        assertThat(json).contains("back\\\\slash")
    }

    @Test
    fun `plain text export numbers the items without external links`() {
        val text = export(itemCount = 3).toPlainText("3 عناصر")

        assertThat(text).contains("1. Title 1")
        assertThat(text).contains("3. Title 3")
        assertThat(text).doesNotContain("themoviedb.org")
        assertThat(text).contains("— 3 عناصر")
    }

    @Test
    fun `plain text export uses the tv path for series`() {
        val export = CustomListExport(
            listName = "L",
            description = null,
            items = listOf(item(5, type = "tv", title = "Show")),
            exportedAt = 1L,
        )

        val plain = export.toPlainText("1 عنصر")
        assertThat(plain).contains("1. Show")
        assertThat(plain).doesNotContain("themoviedb.org")
    }

    @Test
    fun `a 50 item list exports in both formats`() {
        val export = export(itemCount = 50)

        assertThat(export.toJson()).isNotEmpty()
        assertThat(export.toPlainText("50 عنصرًا").lines().filter { it.isNotBlank() }).hasSize(53)
    }

    @Test
    fun `json export carries the item's own state`() {
        // The dialog offers this file as the re-importable one: a rating, a like, a review and a
        // watched date are part of the list, not decoration, and used to be dropped here.
        val export = CustomListExport(
            listName = "L",
            description = null,
            items = listOf(
                item(1).copy(
                    personalRating = 9.0,
                    isLiked = true,
                    review = "مراجعة",
                    watchedDate = 1_700_000_000_000L,
                    reviewed = true,
                ),
            ),
            exportedAt = 1L,
        )

        val json = export.toJson()

        assertThat(json).contains("\"rating\": 9.0")
        assertThat(json).contains("\"liked\": true")
        assertThat(json).contains("\"review\": \"مراجعة\"")
        assertThat(json).contains("\"watchedDate\": 1700000000000")
        assertThat(json).contains("\"reviewed\": true")
    }

    @Test
    fun `json export writes empty state as null and false`() {
        val json = CustomListExport(
            listName = "L",
            description = null,
            items = listOf(item(1)),
            exportedAt = 1L,
        ).toJson()

        assertThat(json).contains("\"rating\": null")
        assertThat(json).contains("\"liked\": false")
        assertThat(json).contains("\"review\": null")
        assertThat(json).contains("\"watchedDate\": null")
        assertThat(json).contains("\"reviewed\": false")
    }

    private fun export(itemCount: Int) = CustomListExport(
        listName = "قائمتي",
        description = "وصف",
        items = (1..itemCount).map { index -> item(index.toLong(), title = "Title $index") },
        exportedAt = 1_700_000_000_000L,
    )

    private fun item(
        index: Long,
        type: String = "movie",
        title: String = "Title $index",
        imagePath: String? = "/p$index.jpg",
    ) = ListItem(
        itemKey = if (type == "tv") "tv:$index" else "movie:$index",
        itemType = if (type == "tv") ListItemType.TV else ListItemType.MOVIE,
        title = title,
        subtitle = null,
        workTitle = null,
        imagePath = imagePath,
        imageKind = ListImageKind.POSTER,
        personalRating = null,
        customImagePath = null,
        position = (index - 1).toInt(),
    )
}
