package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListField
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The round trip is the whole point of the transition plan: what the web can write, the app can
 * read, and what the app writes, the web can read again. This checks the second half.
 */
class WebBackupRoundTripTest {

    private val fields = setOf(ListField.TITLE, ListField.PERSONAL_RATING, ListField.STILL, ListField.ADULT)

    @Test
    fun `a folder, a list and its personal state survive export and re-read`() {
        val payload = WebBackupWriter.write(
            folders = listOf(WebFolderRow(1L, null, "مجلد الويب", null, 0, 1_000L)),
            lists = listOf(
                WebListRow(
                    id = 10L,
                    sourceId = "web-list-uuid",
                    name = "قائمتي",
                    folderId = 1L,
                    viewMode = "list",
                    contentType = "series",
                    fieldsConfig = com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec.encode(fields),
                    sortOrder = 0,
                    createdAt = 2_000L,
                ),
            ),
            items = listOf(
                WebItemRow(
                    listId = 10L,
                    itemKey = "tv:1396",
                    position = 0,
                    personalRating = 8.5,
                    isLiked = true,
                    review = "رائع",
                    watchedDate = 1_700_000_000_000L,
                    reviewed = true,
                    customImageSource = "https://image.tmdb.org/t/p/w500/a.jpg",
                    secondaryImageSource = "https://image.tmdb.org/t/p/w500/b.jpg",
                ),
            ),
        )

        val backup = WebBackupReader.read(payload)
        assertThat(backup).isNotNull()
        val plan = WebImportPlanner.plan(backup!!)

        // The web UUID is the identity, so a restore updates the same list instead of cloning it.
        assertThat(plan.lists.single().sourceId).isEqualTo("web-list-uuid")
        assertThat(plan.lists.single().name).isEqualTo("قائمتي")
        assertThat(plan.lists.single().viewMode.raw).isEqualTo("list")
        assertThat(plan.folders.single().name).isEqualTo("مجلد الويب")
        // The app-scoped folder id travels with the payload, so the nesting is preserved too.
        assertThat(plan.lists.single().parentSourceId).isEqualTo(plan.folders.single().sourceId)

        val item = plan.lists.single().items.single()
        assertThat(item.itemKey).isEqualTo("tv:1396")
        assertThat(item.personalRating).isEqualTo(8.5)
        assertThat(item.isLiked).isTrue()
        assertThat(item.review).isEqualTo("رائع")
        assertThat(item.watchedDate).isEqualTo(1_700_000_000_000L)
        assertThat(item.primaryImageSource).isEqualTo("https://image.tmdb.org/t/p/w500/a.jpg")
        assertThat(item.secondaryImageSource).isEqualTo("https://image.tmdb.org/t/p/w500/b.jpg")
        assertThat(plan.lists.single().fields).containsAtLeast(ListField.STILL, ListField.ADULT)
    }

    @Test
    fun `an item with no personal state writes no rating key`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = listOf(
                WebListRow(1L, null, "فارغة", null, "cards", null, null, 0, 1L),
            ),
            items = listOf(
                WebItemRow(1L, "movie:603", 0, null, false, null, null, false, null, null),
            ),
        )

        val backup = WebBackupReader.read(payload)!!
        assertThat(backup.listPersonal).isEmpty()
        assertThat(backup.globalPersonal).isEmpty()
        assertThat(backup.images).isEmpty()
        assertThat(backup.ratingScale).isEqualTo(10)
    }
}
