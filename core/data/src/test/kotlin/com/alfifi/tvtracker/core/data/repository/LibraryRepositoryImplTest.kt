package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LibraryRepositoryImplTest {

    private val userMediaDao = StubUserMediaDao()
    private val episodeDao = StubEpisodeDao()
    private val customListDao = StubCustomListDao()
    private val repository = LibraryRepositoryImpl(
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        customListDao = customListDao,
        transactionRunner = TransactionRunner { block -> block() },
        ratingsRepository = FakeRatingsRepository(),
    )

    @Test
    fun `watchlist stream maps rows for the requested kind`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watchlist = true))
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watchlist = true))
        userMediaDao.upsert(userRow(mediaId = 3))

        assertThat(repository.observeWatchlist("movie").first().map { it.mediaId })
            .containsExactly(1L)
        assertThat(repository.observeWatchlist().first().map { it.mediaId })
            .containsExactly(1L, 2L)
    }

    @Test
    fun `watched stream exposes the title flag and its date`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 5, watched = true, watchedAt = 123L))

        val watched = repository.observeWatched("movie").first().single()

        assertThat(watched.isWatched).isTrue()
        assertThat(watched.watchedAt).isEqualTo(123L)
        assertThat(watched.key).isEqualTo("movie:5")
        assertThat(watched.isSeries).isFalse()
    }

    @Test
    fun `stats combine every counter`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watchlist = true, watched = true, rating = 4.0, liked = true))
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watched = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 11, season = 1, episode = 1, watched = true, seasonTotal = 2),
                episodeRow(episodeId = 12, season = 1, episode = 2, watched = true, seasonTotal = 2),
                episodeRow(episodeId = 13, season = 2, episode = 1, watched = true, seasonTotal = 8),
            ),
        )

        val stats = repository.observeStats().first()

        assertThat(stats.rated).isEqualTo(1)
        assertThat(stats.watched).isEqualTo(2)
        assertThat(stats.watchlist).isEqualTo(1)
        assertThat(stats.liked).isEqualTo(1)
        assertThat(stats.watchedEpisodes).isEqualTo(3)
        assertThat(stats.completedSeasons).isEqualTo(1)
    }

    @Test
    fun `stats follow the active kind filter so they match the lists`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, watchlist = true, watched = true))
        userMediaDao.upsert(userRow(mediaId = 2, mediaType = "tv", watchlist = true, watched = true))
        episodeDao.upsertAll(
            listOf(
                episodeRow(episodeId = 11, season = 1, episode = 1, watched = true, seasonTotal = 1),
            ),
        )

        val movies = repository.observeStats("movie").first()
        val series = repository.observeStats("tv").first()
        val all = repository.observeStats().first()

        // The counters always equal the rows the matching kind-filtered list shows.
        assertThat(movies.watchlist).isEqualTo(repository.observeWatchlist("movie").first().size)
        assertThat(movies.watched).isEqualTo(repository.observeWatched("movie").first().size)
        assertThat(movies.watchedEpisodes).isEqualTo(0)
        assertThat(series.watchlist).isEqualTo(repository.observeWatchlist("tv").first().size)
        assertThat(series.watchedEpisodes).isEqualTo(1)
        assertThat(all.watchlist).isEqualTo(2)
    }

    @Test
    fun `create list appends after the current maximum order and cleans blanks`() = runTest {
        val first = repository.createList("A", null, null)
        val second = repository.createList("  B  ", "   ", null)

        assertThat(second).isGreaterThan(first)
        val lists = repository.observeLists().first()
        assertThat(lists.map { it.name }).containsExactly("A", "B").inOrder()
        assertThat(lists[1].description).isNull()
        assertThat(lists[1].itemCount).isEqualTo(0)
    }

    @Test
    fun `update list trims the name and clears blank fields`() = runTest {
        val id = repository.createList("A", "desc", "https://cover")

        repository.updateList(id, "  B  ", "  ", null)

        val list = repository.observeLists().first().single()
        assertThat(list.name).isEqualTo("B")
        assertThat(list.description).isNull()
        assertThat(list.coverUrl).isNull()
    }

    @Test
    fun `delete list removes its items`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))

        repository.deleteList(id)

        assertThat(repository.observeLists().first()).isEmpty()
        assertThat(repository.observeListItems(id).first()).isEmpty()
    }

    @Test
    fun `add to list is idempotent and appends at the end`() = runTest {
        val id = repository.createList("A", null, null)

        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))
        repository.addToList(id, summary(1))

        val items = repository.observeListItems(id).first()
        assertThat(items.map { it.itemKey }).containsExactly("movie:1", "movie:2").inOrder()
        assertThat(items.map { it.position }).containsExactly(0, 1).inOrder()
    }

    @Test
    fun `duplicate list copies the items into a fresh list`() = runTest {
        val id = repository.createList("A", "desc", null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))

        val copyId = repository.duplicateList(id) ?: error("expected a copy")

        assertThat(repository.observeListItems(copyId).first().map { it.itemKey })
            .containsExactly("movie:1", "movie:2").inOrder()
        assertThat(repository.observeLists().first().map { it.name })
            .containsExactly("A", "A (نسخة)").inOrder()
    }

    @Test
    fun `duplicate of a missing list returns null`() = runTest {
        assertThat(repository.duplicateList(999L)).isNull()
    }

    @Test
    fun `reorder persists the new positions`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))
        repository.addToList(id, summary(3))
        val keys = repository.observeListItems(id).first().map { it.key }

        repository.reorderList(id, listOf(keys[2], keys[0], keys[1]))

        val items = repository.observeListItems(id).first()
        assertThat(items.map { it.itemKey }).containsExactly("movie:3", "movie:1", "movie:2").inOrder()
        assertThat(items.map { it.position }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun `remove from list drops a single row`() = runTest {
        val id = repository.createList("A", null, null)
        repository.addToList(id, summary(1))
        repository.addToList(id, summary(2))

        repository.removeFromList(id, "movie:1")

        assertThat(repository.observeListItems(id).first().map { it.itemKey })
            .containsExactly("movie:2")
    }

    @Test
    fun `export returns the ordered snapshot`() = runTest {
        val id = repository.createList("A", "desc", null)
        repository.addToList(id, summary(1))

        val export = repository.exportList(id)

        assertThat(export?.listName).isEqualTo("A")
        assertThat(export?.description).isEqualTo("desc")
        assertThat(export?.items?.map { it.itemKey }).containsExactly("movie:1")
        assertThat(repository.exportList(999L)).isNull()
    }

    @Test
    fun `observe list ids for a title returns every membership`() = runTest {
        val first = repository.createList("A", null, null)
        val second = repository.createList("B", null, null)
        repository.addToList(first, summary(7))
        repository.addToList(second, summary(7))

        assertThat(repository.observeListIdsFor("movie:7").first())
            .containsExactly(first, second)
    }

    @Test
    fun `rated stream only exposes rated titles`() = runTest {
        userMediaDao.upsert(userRow(mediaId = 1, rating = 3.5))
        userMediaDao.upsert(userRow(mediaId = 2))

        val rated = repository.observeRated().first()

        assertThat(rated.map { it.mediaId }).containsExactly(1L)
        assertThat(rated.single().userRating).isEqualTo(3.5)
    }

    @Test
    fun `watched episodes stream maps the log`() = runTest {
        episodeDao.upsertAll(
            listOf(episodeRow(episodeId = 21, season = 2, episode = 4, watched = true, seasonTotal = 10)),
        )

        val log = repository.observeWatchedEpisodes().first().single()

        assertThat(log.episodeId).isEqualTo(21)
        assertThat(log.season).isEqualTo(2)
        assertThat(log.episode).isEqualTo(4)
    }

    private fun summary(mediaId: Long) = MediaSummary(
        mediaId = mediaId,
        mediaType = "movie",
        title = "Title $mediaId",
        originalTitle = null,
        posterPath = "/p$mediaId.jpg",
        backdropPath = null,
        overview = null,
        releaseDate = "2026-01-01",
    )
}

@Suppress("LongParameterList")
private fun userRow(
    mediaId: Long,
    mediaType: String = "movie",
    watchlist: Boolean = false,
    watched: Boolean = false,
    watchedAt: Long? = null,
    rating: Double? = null,
    liked: Boolean = false,
) = UserMediaEntity(
    mediaId = mediaId,
    mediaType = mediaType,
    title = "Title $mediaId",
    posterPath = "/p$mediaId.jpg",
    backdropPath = null,
    userRating = rating,
    review = null,
    isLiked = liked,
    isInWatchlist = watchlist,
    isWatched = watched,
    watchedAt = watchedAt,
    createdAt = 1L,
    updatedAt = 1L,
)

private fun episodeRow(
    episodeId: Long,
    season: Int,
    episode: Int,
    watched: Boolean,
    seasonTotal: Int?,
) = EpisodeEntity(
    episodeId = episodeId,
    showId = SHOW_ID,
    mediaType = "tv",
    season = season,
    episode = episode,
    title = "Episode $episode",
    isWatched = watched,
    watchedAt = if (watched) 1L else null,
    userRating = null,
    seasonTotal = seasonTotal,
)

private const val SHOW_ID = 9L

private class StubUserMediaDao : UserMediaDao {

    private val rows = MutableStateFlow<List<UserMediaEntity>>(emptyList())

    private fun key(mediaId: Long, mediaType: String) = "$mediaType-$mediaId"

    override fun observeByType(mediaType: String): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.mediaType == mediaType } }

    override fun observeAllRows(): Flow<List<UserMediaEntity>> = rows

    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.mediaType == mediaType && it.isInWatchlist } }

    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.isInWatchlist } }

    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.mediaType == mediaType && it.isWatched } }

    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.isWatched } }

    override fun observeRated(): Flow<List<UserMediaEntity>> =
        rows.map { all -> all.filter { it.userRating != null } }

    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? =
        rows.value.firstOrNull { key(it.mediaId, it.mediaType) == key(mediaId, mediaType) }

    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> =
        rows.map { all -> all.firstOrNull { key(it.mediaId, it.mediaType) == key(mediaId, mediaType) } }

    override suspend fun upsert(entity: UserMediaEntity) {
        val id = key(entity.mediaId, entity.mediaType)
        rows.value = rows.value.filterNot { key(it.mediaId, it.mediaType) == id } + entity
    }

    override suspend fun delete(mediaId: Long, mediaType: String) {
        val id = key(mediaId, mediaType)
        rows.value = rows.value.filterNot { key(it.mediaId, it.mediaType) == id }
    }

    override fun observeRatedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.userRating != null && it.matches(mediaType) } }

    override fun observeWatchlistCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isInWatchlist && it.matches(mediaType) } }

    override fun observeWatchedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.matches(mediaType) } }

    override fun observeLikedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isLiked && it.matches(mediaType) } }

    override fun observeWatchedMovieCount(): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.mediaType == "movie" } }

    override fun observeWatchedSeriesCount(): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.mediaType == "tv" } }

    override fun observePerfectRatedCount(scale: Double): Flow<Int> =
        rows.map { all -> all.count { (it.userRating ?: 0.0) >= scale } }

    override fun observeLowRatingCount(): Flow<Int> =
        rows.map { all -> all.count { row -> row.userRating?.let { it > 0 && it <= 1 } == true } }

    override fun observeClassicMovieCount(before: String): Flow<Int> = rows.map { all ->
        all.count { row ->
            val releaseDate = row.releaseDate
            row.isWatched && row.mediaType == "movie" && releaseDate != null && releaseDate < before
        }
    }

    override suspend fun insertReplace(entity: UserMediaEntity) = upsert(entity)
}

private class StubEpisodeDao : EpisodeDao {

    private val rows = MutableStateFlow<List<EpisodeEntity>>(emptyList())

    override fun observeForShow(showId: Long): Flow<List<EpisodeEntity>> =
        rows.map { all -> all.filter { it.showId == showId }.sortedWith(compareBy({ it.season }, { it.episode })) }

    override fun observeWatched(): Flow<List<EpisodeEntity>> =
        rows.map { all -> all.filter { it.isWatched } }

    override suspend fun get(showId: Long, season: Int, episode: Int): EpisodeEntity? =
        rows.value.firstOrNull { it.showId == showId && it.season == season && it.episode == episode }

    override suspend fun upsertAll(shown: List<EpisodeEntity>) {
        shown.forEach { entity ->
            rows.value = rows.value.filterNot {
                it.showId == entity.showId && it.season == entity.season && it.episode == entity.episode
            } + entity
        }
    }

    override suspend fun countWatched(showId: Long): Int =
        rows.value.count { it.showId == showId && it.isWatched }

    override fun observeWatchedCount(mediaType: String?): Flow<Int> =
        rows.map { all -> all.count { it.isWatched && it.matches(mediaType) } }

    override fun observeCompletedSeasonsCount(mediaType: String?): Flow<Int> = rows.map { all ->
        all.filter { it.isWatched && it.seasonTotal != null && it.matches(mediaType) }
            .groupBy { it.showId to it.season }
            .count { (_, episodes) -> episodes.size >= episodes.maxOf { it.seasonTotal ?: 0 } }
    }

    override suspend fun deleteForShow(showId: Long, mediaType: String) {
        rows.value = rows.value.filterNot { it.showId == showId && it.mediaType == mediaType }
    }
}

private class StubCustomListDao : CustomListDao {

    private val listRows = MutableStateFlow<List<CustomListEntity>>(emptyList())
    private val itemRows = MutableStateFlow<List<CustomListItemEntity>>(emptyList())
    private var nextId = 1L

    override fun observeLists(): Flow<List<CustomListEntity>> =
        listRows.map { all -> all.sortedBy { it.sortOrder } }

    override fun observeSummaries(): Flow<List<CustomListSummary>> =
        combine(listRows, itemRows) { lists, items ->
            lists.sortedBy { it.sortOrder }.map { list ->
                CustomListSummary(
                    id = list.id,
                    name = list.name,
                    description = list.description,
                    coverUrl = list.coverUrl,
                    createdAt = list.createdAt,
                    sortOrder = list.sortOrder,
                    itemCount = items.count { it.listId == list.id },
                )
            }
        }

    override fun observeItems(listId: Long): Flow<List<CustomListItemEntity>> =
        itemRows.map { all -> all.filter { it.listId == listId }.sortedBy { it.position } }

    override suspend fun itemsOf(listId: Long): List<CustomListItemEntity> =
        itemRows.value.filter { it.listId == listId }.sortedBy { it.position }

    override suspend fun get(id: Long): CustomListEntity? = listRows.value.firstOrNull { it.id == id }

    override fun observeListIdsFor(itemKey: String): Flow<List<Long>> =
        itemRows.map { all -> all.filter { it.itemKey == itemKey }.map { it.listId } }

    override suspend fun itemKeysOf(listId: Long): List<String> =
        itemRows.value.filter { it.listId == listId }.map { it.itemKey }

    override suspend fun maxPosition(listId: Long): Int =
        itemRows.value.filter { it.listId == listId }.maxOfOrNull { it.position } ?: -1

    override suspend fun item(listId: Long, itemKey: String): CustomListItemEntity? =
        itemRows.value.firstOrNull { it.listId == listId && it.itemKey == itemKey }

    override suspend fun maxSortOrder(): Int = listRows.value.maxOfOrNull { it.sortOrder } ?: -1

    override suspend fun upsertList(entity: CustomListEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        listRows.value = listRows.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }

    override suspend fun updateListFields(id: Long, name: String, description: String?, coverUrl: String?) {
        listRows.value = listRows.value.map {
            if (it.id == id) it.copy(name = name, description = description, coverUrl = coverUrl) else it
        }
    }

    override suspend fun updateFieldsConfig(id: Long, config: String?) {
        listRows.value = listRows.value.map {
            if (it.id == id) it.copy(fieldsConfig = config) else it
        }
    }

    override suspend fun insertItems(items: List<CustomListItemEntity>) {
        val incoming = items.map { it.listId to it.itemKey }.toSet()
        itemRows.value = itemRows.value.filterNot { (it.listId to it.itemKey) in incoming } + items
    }

    override suspend fun upsertItem(entity: CustomListItemEntity) {
        itemRows.value = itemRows.value.filterNot {
            it.listId == entity.listId && it.itemKey == entity.itemKey
        } + entity
    }

    override suspend fun updatePosition(listId: Long, itemKey: String, position: Int) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) it.copy(position = position) else it
        }
    }

    override suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) it.copy(personalRating = rating) else it
        }
    }

    override suspend fun updateItemImage(listId: Long, itemKey: String, path: String?) {
        itemRows.value = itemRows.value.map {
            if (it.listId == listId && it.itemKey == itemKey) it.copy(customImagePath = path) else it
        }
    }

    override suspend fun deleteList(id: Long) {
        listRows.value = listRows.value.filterNot { it.id == id }
    }

    override suspend fun deleteItemsOfList(listId: Long) {
        itemRows.value = itemRows.value.filterNot { it.listId == listId }
    }

    override suspend fun deleteItem(listId: Long, itemKey: String) {
        itemRows.value = itemRows.value.filterNot { it.listId == listId && it.itemKey == itemKey }
    }

    override fun observeListCount(): Flow<Int> = listRows.map { it.size }

    override fun observeMaxItemsInList(): Flow<Int> = itemRows.map { rows ->
        rows.groupBy { it.listId }.values.maxOfOrNull { it.size } ?: 0
    }
}

/** Test convenience: a movie/series summary maps to its ref + snapshot, like the UI does. */
private suspend fun LibraryRepository.addToList(listId: Long, media: MediaSummary) {
    val ref = if (media.mediaType == "tv") {
        ListItemRef.Series(media.mediaId)
    } else {
        ListItemRef.Movie(media.mediaId)
    }
    addToList(
        listId = listId,
        ref = ref,
        snapshot = ListItemSnapshot(
            title = media.title,
            subtitle = media.releaseDate?.take(4),
            imagePath = media.posterPath,
        ),
    )
}
