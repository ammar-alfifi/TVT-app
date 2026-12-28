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
    fun `watchlist titles are exported and read back from both arrays`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titles = listOf(
                WebTitleRow(603L, "movie", null, false, null, false, null, isInWatchlist = true),
                WebTitleRow(550L, "movie", null, false, null, false, null, isInWatchlist = false),
                WebTitleRow(1396L, "tv", null, false, null, false, null, isInWatchlist = true),
            ),
        )

        val backup = WebBackupReader.read(payload)!!
        assertThat(backup.watchlistMovieIds).containsExactly(603L)
        assertThat(backup.watchlistSeriesIds).containsExactly(1396L)
    }

    @Test
    fun `title posters are exported and a cleared one stays a tombstone`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titlePosters = mapOf(
                "movie_603" to "https://image.tmdb.org/t/p/w500/custom.jpg",
                "tv_1396" to "",
            ),
        )

        val backup = WebBackupReader.read(payload)!!
        assertThat(backup.images["moviePoster_603"])
            .isEqualTo("https://image.tmdb.org/t/p/w500/custom.jpg")
        assertThat(backup.images).containsEntry("seriesPoster_1396", "")
        assertThat(WebImageKeys.primary(backup.images, "l1", "tv:1396")).isNull()
        assertThat(WebImageKeys.primary(backup.images, "l1", "movie:603"))
            .isEqualTo("https://image.tmdb.org/t/p/w500/custom.jpg")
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

    private fun animeItem(key: String, position: Int, rating: Double) = WebItemRow(
        listId = 1L,
        itemKey = key,
        position = position,
        personalRating = rating,
        isLiked = true,
        review = null,
        watchedDate = null,
        reviewed = false,
        customImageSource = null,
        secondaryImageSource = null,
    )

    @Test
    fun `an anime series and film round trip under the ordinary tv and movie keys`() {
        // ANIME_SUPPORT Card 9: anime is a facet, never an identity. One Piece (tv:37854)
        // episode progress and a Spirited Away (movie:129) rating/like travel under exactly
        // the keys any series/film uses — no `anime:` key is ever minted.
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = listOf(
                animeItem("tv:37854", 0, 9.5),
                animeItem("movie:129", 1, 9.0),
            ),
            titles = listOf(
                WebTitleRow(37854L, "tv", 9.5, true, "أسطورة", true, 1_700_000_000_000L),
                WebTitleRow(129L, "movie", 9.0, true, null, true, 1_700_000_000_000L),
            ),
            episodes = listOf(
                WebEpisodeRecord(
                    showId = 37854,
                    mediaType = "tv",
                    season = 21,
                    episode = 1100,
                    isWatched = true,
                    watchedAt = 1_700_000_000_000L,
                    userRating = 9.0,
                ),
            ),
        )

        assertThat(payload).doesNotContain("anime")
        val backup = WebBackupReader.read(payload)!!
        assertThat(backup.titlePersonal.keys)
            .containsExactly("tv:37854", "movie:129")
        assertThat(backup.titlePersonal.getValue("tv:37854").rating).isEqualTo(9.5)
        assertThat(backup.titlePersonal.getValue("tv:37854").liked).isTrue()
        assertThat(backup.titlePersonal.getValue("movie:129").rating).isEqualTo(9.0)

        val plan = WebImportPlanner.plan(backup)
        val episode = plan.episodes.single()
        assertThat(episode.showId).isEqualTo(37854)
        assertThat(episode.season).isEqualTo(21)
        assertThat(episode.episode).isEqualTo(1100)
        assertThat(episode.isWatched).isTrue()
        assertThat(episode.userRating).isEqualTo(9.0)
    }

    @Test
    fun `episode progress survives an export and reaches the plan`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            episodes = listOf(
                WebEpisodeRecord(
                    showId = 1396,
                    mediaType = "tv",
                    season = 2,
                    episode = 5,
                    isWatched = true,
                    watchedAt = 1_700_000_000_000L,
                    userRating = 9.0,
                    ratedAt = 1_700_000_100_000L,
                    isLiked = true,
                    review = "ممتازة",
                    seasonTotal = 10,
                ),
            ),
        )

        val plan = WebImportPlanner.plan(WebBackupReader.read(payload)!!)

        val episode = plan.episodes.single()
        assertThat(episode.showId).isEqualTo(1396)
        assertThat(episode.season).isEqualTo(2)
        assertThat(episode.episode).isEqualTo(5)
        assertThat(episode.isWatched).isTrue()
        assertThat(episode.watchedAt).isEqualTo(1_700_000_000_000L)
        assertThat(episode.userRating).isEqualTo(9.0)
        assertThat(episode.ratedAt).isEqualTo(1_700_000_100_000L)
        assertThat(episode.isLiked).isTrue()
        assertThat(episode.review).isEqualTo("ممتازة")
        assertThat(episode.seasonTotal).isEqualTo(10)
    }

    @Test
    fun `relaying an app backup keeps the episode block intact`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            episodes = listOf(
                WebEpisodeRecord(
                    showId = 1396,
                    mediaType = "tv",
                    season = 1,
                    episode = 3,
                    isWatched = true,
                    watchedAt = 1_700_000_000_000L,
                    seasonTotal = 8,
                ),
            ),
        )

        // The cloud document is read, re-encoded and written again; the watched flag must survive.
        val relayed = WebBackupEncoder.encode(WebBackupReader.read(payload)!!)
        val plan = WebImportPlanner.plan(WebBackupReader.read(relayed)!!)

        val episode = plan.episodes.single()
        assertThat(episode.isWatched).isTrue()
        assertThat(episode.watchedAt).isEqualTo(1_700_000_000_000L)
        assertThat(episode.seasonTotal).isEqualTo(8)
    }

    @Test
    fun `a smart list keeps its definition and its exceptions through the whole trip`() {
        val definition = """{"schemaVersion":1,"scope":"movies","conditions":{"yearFrom":2010,""" +
            """"yearTo":2020,"minImdbRating":8.0,"personalStatus":"unwatched"}}"""
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = listOf(
                WebListRow(
                    id = 10L,
                    sourceId = "smart-list-uuid",
                    name = "أفلامي",
                    folderId = null,
                    viewMode = "cards",
                    contentType = null,
                    fieldsConfig = null,
                    sortOrder = 0,
                    createdAt = 2_000L,
                ),
            ),
            items = emptyList(),
            smartLists = listOf(
                WebWire.WebSmartListRow(
                    sourceId = "smart-list-uuid",
                    payload = definition,
                    hidden = listOf("movie:550", "tv:1396:s1:e1"),
                ),
            ),
        )

        // The block is app-owned: a relayed document must hand it back unchanged, keyed to the tab.
        val relayed = WebBackupEncoder.encode(WebBackupReader.read(payload)!!)
        val plan = WebImportPlanner.plan(WebBackupReader.read(relayed)!!)

        val smart = plan.smartLists.single()
        assertThat(smart.sourceId).isEqualTo(plan.lists.single().sourceId)
        assertThat(smart.payload).isEqualTo(definition)
        assertThat(smart.hidden).containsExactly("movie:550", "tv:1396:s1:e1").inOrder()
    }

    @Test
    fun `an unreadable smart list block is a warning, not a failed restore`() {
        val payload = """{"customTabs":"[]","smartLists":"{not json","moviePoster_603":"/a.jpg"}"""
        val backup = WebBackupReader.read(payload)

        assertThat(backup).isNotNull()
        assertThat(backup!!.smartLists).isEmpty()
        assertThat(backup.warnings).contains(DefaultWebImportText.unreadableSmartLists())
    }

    @Test
    fun `an exception key outside every item type is dropped, not stored`() {
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            smartLists = listOf(
                WebWire.WebSmartListRow(
                    sourceId = "l1",
                    payload = """{"schemaVersion":1}""",
                    hidden = listOf("movie:550", "person:9", "nonsense"),
                ),
            ),
        )

        val plan = WebImportPlanner.plan(WebBackupReader.read(payload)!!)

        assertThat(plan.smartLists.single().hidden)
            .containsExactly("movie:550", "person:9").inOrder()
    }

    @Test
    fun `title rating dates survive export, relay and plan`() {
        val stamp = 1_700_000_100_000L
        val payload = WebBackupWriter.write(
            folders = emptyList(),
            lists = emptyList(),
            items = emptyList(),
            titles = listOf(
                WebTitleRow(
                    603L,
                    "movie",
                    8.0,
                    false,
                    null,
                    false,
                    null,
                    ratedAt = stamp,
                ),
                WebTitleRow(1396L, "tv", 9.0, false, null, false, null),
            ),
        )

        val backup = WebBackupReader.read(payload)!!
        assertThat(backup.titlePersonal.getValue("movie:603").ratedAt).isEqualTo(stamp)
        assertThat(backup.titlePersonal.getValue("tv:1396").ratedAt).isNull()
        val firstPlan = WebImportPlanner.plan(backup)
        assertThat(firstPlan.userMedia.first { it.itemKey == "movie:603" }.ratedAt).isEqualTo(stamp)
        assertThat(firstPlan.userMedia.first { it.itemKey == "tv:1396" }.ratedAt).isNull()

        // The cloud doc is read, re-encoded and read again; the app-owned block must survive.
        val relayed = WebBackupEncoder.encode(backup)
        assertThat(relayed).contains("titleRatingDates")
        val second = WebBackupReader.read(relayed)!!
        assertThat(second.titlePersonal).isEqualTo(backup.titlePersonal)
        assertThat(WebImportPlanner.plan(second).userMedia.first { it.itemKey == "movie:603" }.ratedAt)
            .isEqualTo(stamp)
    }

    @Test
    fun `a payload without the rating-date block never invents one`() {
        val payload = """{"personalRatingScale":"10","rating_603":"8"}"""
        val plan = WebImportPlanner.plan(WebBackupReader.read(payload)!!)

        assertThat(plan.userMedia.single().ratedAt).isNull()
    }
}
