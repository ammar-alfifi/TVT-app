package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** An episode row of a smart list must stay an episode all the way to the screen. */
class SmartListItemMappingTest {

    @Test
    fun `an episode keeps its own identity, still and series title`() {
        val item = row(
            mediaType = "episode",
            season = 2,
            episode = 5,
            showTitle = "مسلسل أ",
            posterPath = "/still.jpg",
            imdbRating = 8.5,
        ).toListItem(3)

        assertThat(parseListItemKey(item.itemKey))
            .isEqualTo(ListItemRef.Episode(100L, 2, 5))
        assertThat(item.itemType).isEqualTo(ListItemType.EPISODE)
        assertThat(item.workTitle).isEqualTo("مسلسل أ")
        assertThat(item.imageKind).isEqualTo(ListImageKind.STILL)
        assertThat(item.imagePath).isEqualTo("/still.jpg")
        // The episode's own cached IMDb score is its score now; never the show's.
        assertThat(item.meta?.rating).isEqualTo(8.5)
        assertThat(item.position).isEqualTo(3)
    }

    @Test
    fun `a work row is unchanged by the episode support`() {
        val item = row(
            mediaType = "tv",
            posterPath = "/poster.jpg",
            backdropPath = "/backdrop.jpg",
            imdbRating = 8.5,
        ).toListItem(1)

        assertThat(item.itemKey).isEqualTo("tv:100")
        assertThat(item.itemType).isEqualTo(ListItemType.TV)
        assertThat(item.imageKind).isEqualTo(ListImageKind.POSTER)
        assertThat(item.meta?.rating).isEqualTo(8.5)
        assertThat(item.meta?.stillPath).isEqualTo("/backdrop.jpg")
        assertThat(parseListItemKey(item.itemKey)).isEqualTo(ListItemRef.Series(100L))
    }

    @Test
    fun `a smart row draws exactly what a manual row of the same work draws`() {
        val meta = ListMeta(
            rating = 8.4,
            votes = 1_200,
            year = 2021,
            runtimeMinutes = 118,
            genreIds = listOf(28, 12),
            overview = "ملخص",
            stillPath = "/backdrop.jpg",
            isAdult = true,
        )
        val smart = SmartListItemRow(
            mediaType = "movie",
            mediaId = 7,
            title = "عنوان",
            posterPath = "/catalog.jpg",
            backdropPath = "/backdrop.jpg",
            releaseDate = "2021-03-04",
            imdbRating = 8.4,
            imdbVotes = 1_200,
            userRating = 9.0,
            isWatched = true,
            isInWatchlist = false,
            isLiked = true,
            review = "مراجعة",
            reviewed = true,
            customImagePath = "/custom.jpg",
            customImageSource = "data:1",
            watchedDate = 500L,
            addedAt = 400L,
            genreIds = "28,12",
            overview = "ملخص",
            runtimeMinutes = 118,
            isAdult = true,
        ).toListItem(0)

        val manual = CustomListItemEntity(
            listId = 3,
            itemKey = "movie:7",
            itemType = "movie",
            position = 0,
            title = "عنوان",
            imagePath = "/catalog.jpg",
            imageKind = "POSTER",
            personalRating = 9.0,
            customImagePath = "/custom.jpg",
            addedAt = 400L,
            isLiked = true,
            review = "مراجعة",
            watchedDate = 500L,
            reviewed = true,
            customImageSource = "data:1",
            metaJson = ListMetaCodec.encode(meta),
        ).toListItem()

        // (9), (18) and (20) of the plan: same title, note, both images, chips and backdrop.
        assertThat(smart).isEqualTo(manual)
        assertThat(smart.effectiveImagePath).isEqualTo("/custom.jpg")
        assertThat(smart.meta?.stillPath).isEqualTo("/backdrop.jpg")
    }

    @Test
    fun `a library note never becomes this row's reviewed flag`() {
        // The note is the library's; the row carries no flag of its own in the database.
        val item = row(mediaType = "movie").copy(review = "ملاحظة المكتبة", reviewed = false).toListItem(0)

        assertThat(item.review).isEqualTo("ملاحظة المكتبة")
        assertThat(item.reviewed).isFalse()
    }

    @Test
    fun `a shared snapshot fills the gaps of a row and never overwrites it`() {
        val row = row(mediaType = "episode", season = 1, episode = 2, posterPath = "/still.jpg")
            .copy(review = "مراجعتي", userRating = 9.0)
            .toResultEntity(listId = 3, rank = 0)

        val snapshot = ListItemSnapshot(
            title = "عنوان من الكتالوج",
            imagePath = "/catalog.jpg",
            meta = ListMeta(
                rating = 8.1,
                runtimeMinutes = 52,
                network = "HBO",
                overview = "ملخص الحلقة",
                genreIds = listOf(18),
            ),
        ).toSnapshotEntity(targetKey = row.targetKey, fetchedAt = 1)

        val merged = row.toListItem(snapshot)

        // The row's own facts stay: its title, its note, its score, its still.
        assertThat(merged.title).isEqualTo("عنوان")
        assertThat(merged.review).isEqualTo("مراجعتي")
        assertThat(merged.personalRating).isEqualTo(9.0)
        assertThat(merged.imagePath).isEqualTo("/still.jpg")
        // The chips the device did not know are the snapshot's.
        assertThat(merged.meta?.rating).isEqualTo(8.1)
        assertThat(merged.meta?.runtimeMinutes).isEqualTo(52)
        assertThat(merged.meta?.network).isEqualTo("HBO")
        assertThat(merged.meta?.overview).isEqualTo("ملخص الحلقة")
        // No snapshot at all draws exactly the row the plan gave.
        assertThat(row.toListItem(null)).isEqualTo(row.toListItem())
    }

    @Test
    fun `an episode row paints its own still as its backdrop and keeps its custom images`() {
        val item = row(
            mediaType = "episode",
            season = 2,
            episode = 5,
            showTitle = "مسلسل أ",
            posterPath = "/still.jpg",
            backdropPath = "/still.jpg",
        ).copy(
            customImagePath = "/mine.jpg",
            secondaryImagePath = "/second.jpg",
        ).toListItem(0)

        assertThat(item.meta?.stillPath).isEqualTo("/still.jpg")
        assertThat(item.effectiveImagePath).isEqualTo("/mine.jpg")
        assertThat(item.secondaryImagePath).isEqualTo("/second.jpg")
        assertThat(item.showsSecondaryPoster).isTrue()
    }

    @Test
    fun `a character row keeps its full key profile image subtitle and snapshot`() {
        val item = SmartListItemRow(
            mediaType = "character",
            mediaId = 0L,
            itemKey = "character:1:5",
            title = "Character A",
            subtitle = "Actor A",
            posterPath = "/profile.jpg",
            backdropPath = null,
            releaseDate = null,
            imdbRating = null,
            userRating = 9.0,
            isWatched = false,
            isInWatchlist = false,
            isLiked = true,
            showTitle = "Show",
            imageKind = "PROFILE",
            metaJson = ListMetaCodec.encode(ListMeta(rating = 8.1, year = 2020)),
        ).toListItem(4)

        assertThat(parseListItemKey(item.itemKey))
            .isEqualTo(ListItemRef.Character(personId = 1L, workId = 5L))
        assertThat(item.itemType).isEqualTo(ListItemType.CHARACTER)
        assertThat(item.subtitle).isEqualTo("Actor A")
        assertThat(item.workTitle).isEqualTo("Show")
        assertThat(item.imageKind).isEqualTo(ListImageKind.PROFILE)
        assertThat(item.personalRating).isEqualTo(9.0)
        assertThat(item.isLiked).isTrue()
        assertThat(item.meta?.rating).isEqualTo(8.1)
        assertThat(item.position).isEqualTo(4)
    }

    private fun row(
        mediaType: String,
        season: Int? = null,
        episode: Int? = null,
        showTitle: String? = null,
        posterPath: String? = null,
        backdropPath: String? = null,
        imdbRating: Double? = null,
    ) = SmartListItemRow(
        mediaType = mediaType,
        mediaId = 100L,
        title = "عنوان",
        posterPath = posterPath,
        backdropPath = backdropPath,
        releaseDate = "2020-01-01",
        imdbRating = imdbRating,
        userRating = null,
        isWatched = false,
        isInWatchlist = false,
        isLiked = false,
        season = season,
        episode = episode,
        showTitle = showTitle,
    )
}
