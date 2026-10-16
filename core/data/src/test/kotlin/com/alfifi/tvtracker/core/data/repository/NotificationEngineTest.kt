package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationHistoryDao
import com.alfifi.tvtracker.core.database.dao.NotificationStateDao
import com.alfifi.tvtracker.core.database.dao.SubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.NotificationHistoryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationStateEntity
import com.alfifi.tvtracker.core.database.entity.SubscriptionEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbCombinedCredits
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * The engine's orchestration: priming, dedup, cooldowns, caps and the per-type switches — the parts
 * that [com.alfifi.tvtracker.core.domain.notification.NotificationRulesTest] cannot cover because
 * they involve Room and the network.
 */
class NotificationEngineTest {

    private val userMediaDao = EngineUserMediaDao()
    private val subscriptionDao = EngineSubscriptionDao()
    private val favoritePersonDao = EngineFavoritePersonDao()
    private val episodeDao = EngineEpisodeDao()
    private val badgeDao = EngineBadgeDao()
    private val historyDao = EngineHistoryDao()
    private val stateDao = EngineStateDao()
    private val tmdbApi = EngineTmdbApi()
    private val engine = NotificationEngine(
        userMediaDao = userMediaDao,
        subscriptionDao = subscriptionDao,
        favoritePersonDao = favoritePersonDao,
        episodeDao = episodeDao,
        badgeDao = badgeDao,
        historyDao = historyDao,
        stateDao = stateDao,
        tmdbApi = tmdbApi,
        clock = CLOCK,
    )

    @Test
    fun `a new subscription is primed silently on the first run`() = runTest {
        subscriptionDao.rows += subscriptionEntity(lastKnownSeason = null, lastKnownEpisode = null)

        val posted = engine.run(NotificationSettings())

        assertThat(posted).isEmpty()
        assertThat(subscriptionDao.rows.single().lastKnownSeason).isEqualTo(2)
        assertThat(subscriptionDao.rows.single().lastKnownEpisode).isEqualTo("S2E10")
    }

    @Test
    fun `a released season is logged once and never twice`() = runTest {
        subscriptionDao.rows += subscriptionEntity(lastKnownSeason = 1, lastKnownEpisode = "S1E10")

        val first = engine.run(NotificationSettings())
        val second = engine.run(NotificationSettings())

        assertThat(first.map { it.dedupKey }).contains("new_season_1396_2")
        assertThat(second).isEmpty()
        assertThat(historyDao.rows.map { it.dedupKey }).contains("new_season_1396_2")
    }

    @Test
    fun `a disabled type logs nothing`() = runTest {
        subscriptionDao.rows += subscriptionEntity(lastKnownSeason = 1, lastKnownEpisode = "S1E10")
        val settings = NotificationSettings(
            types = NotificationType.entries.associateWith { it != NotificationType.NEW_SEASON },
        )

        assertThat(engine.run(settings)).isEmpty()
    }

    @Test
    fun `favourite people log only unseen in-window works`() = runTest {
        favoritePersonDao.rows += FavoritePersonEntity(
            personId = 31,
            name = "Actor",
            profilePath = null,
            lastCheckedWorkIds = "[100]",
            addedAt = 0L,
        )
        tmdbApi.creditItems = listOf(
            media(id = 100, type = "movie", name = "Seen", releaseDate = "2026-10-01"),
            media(id = 200, type = "movie", name = "New", releaseDate = "2026-10-01"),
            media(id = 300, type = "movie", name = "Old", releaseDate = "2010-01-01"),
        )

        val posted = engine.run(NotificationSettings())

        assertThat(posted.map { it.dedupKey }).contains("person_work_31_200")
        assertThat(posted.map { it.dedupKey }).doesNotContain("person_work_31_100")
        assertThat(posted.map { it.dedupKey }).doesNotContain("person_work_31_300")
        // Every new work is remembered, even the one outside the notification window.
        assertThat(favoritePersonDao.checked).containsAtLeast("100", "200", "300")
    }

    @Test
    fun `backlog reminder fires for a watched show with unwatched episodes`() = runTest {
        userMediaDao.watchedRows += userMedia(mediaId = 777, rating = null, watched = true, type = "tv")
        episodeDao.rows += episodeEntity(showId = 777, season = 1, episode = 5)

        val posted = engine.run(NotificationSettings())

        assertThat(posted.map { it.type }).contains(NotificationType.BACKLOG_REMINDER)
    }

    // ── Fixtures ─────────────────────────────────────────────────────────

    private fun subscriptionEntity(
        lastKnownSeason: Int?,
        lastKnownEpisode: String?,
        mediaId: Long = 1396L,
    ) = SubscriptionEntity(
        mediaId = mediaId,
        mediaType = "tv",
        title = "Breaking Bad",
        posterPath = "/poster.jpg",
        lastKnownSeason = lastKnownSeason,
        lastKnownEpisode = lastKnownEpisode,
        lastAnnouncedSeason = lastKnownSeason,
        createdAt = 0L,
    )

    private fun userMedia(
        mediaId: Long,
        rating: Double?,
        watched: Boolean = false,
        type: String = "movie",
    ) = UserMediaEntity(
        mediaId = mediaId,
        mediaType = type,
        title = "Title $mediaId",
        posterPath = null,
        backdropPath = null,
        userRating = rating,
        review = null,
        isLiked = false,
        isInWatchlist = false,
        isWatched = watched,
        watchedAt = if (watched) 0L else null,
        releaseDate = null,
        createdAt = 0L,
        updatedAt = 0L,
    )

    private fun episodeEntity(showId: Long, season: Int, episode: Int) = EpisodeEntity(
        episodeId = showId * 1000 + season * 100 + episode,
        showId = showId,
        mediaType = "tv",
        season = season,
        episode = episode,
        title = "Episode",
        isWatched = true,
        watchedAt = 0L,
        userRating = null,
        seasonTotal = null,
    )

    private fun media(
        id: Long,
        type: String,
        name: String,
        popularity: Double = 0.0,
        voteCount: Int = 0,
        releaseDate: String? = null,
    ) = TmdbMediaDto(
        id = id,
        title = if (type == "movie") name else null,
        name = if (type == "tv") name else null,
        posterPath = "/p.jpg",
        mediaType = type,
        popularity = popularity,
        voteCount = voteCount,
        releaseDate = releaseDate,
    )

    private companion object {
        val CLOCK: Clock = Clock.fixed(
            Instant.parse("2026-10-14T12:00:00Z"),
            ZoneId.of("Asia/Riyadh"),
        )
    }
}

private class EngineSubscriptionDao : SubscriptionDao {

    val rows = mutableListOf<SubscriptionEntity>()

    override fun observeAll(): Flow<List<SubscriptionEntity>> = MutableStateFlow(rows.toList())

    override suspend fun all(): List<SubscriptionEntity> = rows.toList()

    override fun observeCount(): Flow<Int> = MutableStateFlow(rows.size)

    override suspend fun get(mediaId: Long, mediaType: String): SubscriptionEntity? =
        rows.firstOrNull { it.mediaId == mediaId && it.mediaType == mediaType }

    override fun observeForMedia(mediaId: Long, mediaType: String): Flow<SubscriptionEntity?> =
        MutableStateFlow(rows.firstOrNull { it.mediaId == mediaId && it.mediaType == mediaType })

    override suspend fun upsert(entity: SubscriptionEntity) {
        rows.removeAll { it.mediaId == entity.mediaId && it.mediaType == entity.mediaType }
        rows += entity
    }

    override suspend fun remove(mediaId: Long, mediaType: String) {
        rows.removeAll { it.mediaId == mediaId && it.mediaType == mediaType }
    }
}

private class EngineHistoryDao : NotificationHistoryDao {

    val rows = mutableListOf<NotificationHistoryEntity>()

    override fun observeRecent(limit: Int): Flow<List<NotificationHistoryEntity>> =
        MutableStateFlow(rows.toList())

    override fun observeAll(): Flow<List<NotificationHistoryEntity>> = MutableStateFlow(rows.toList())

    override fun observeUnreadCount(now: Long): Flow<Int> = MutableStateFlow(
        rows.count { row ->
            val snooze = row.snoozedUntil
            !row.isRead && (snooze == null || snooze <= now)
        },
    )

    override fun observeCount(): Flow<Int> = MutableStateFlow(rows.size)

    override suspend fun countByDedupKey(dedupKey: String): Int = rows.count { it.dedupKey == dedupKey }

    override suspend fun allDedupKeys(): List<String> = rows.map { it.dedupKey }

    override suspend fun countSince(since: Long): Int = rows.count { it.receivedAt >= since }

    override suspend fun countRecentForMedia(
        type: String,
        mediaId: Long,
        mediaType: String?,
        since: Long,
    ): Int = rows.count {
        it.type == type && it.mediaId == mediaId &&
            (mediaType == null || it.mediaType == mediaType) && it.receivedAt >= since
    }

    /** Mirrors the unique index: a duplicate dedup key is ignored and reports -1. */
    override suspend fun insert(entity: NotificationHistoryEntity): Long {
        if (rows.any { it.dedupKey == entity.dedupKey }) return -1L
        val id = (rows.maxOfOrNull { it.id } ?: 0L) + 1L
        rows += entity.copy(id = id)
        return id
    }

    override suspend fun markRead(id: Long) {
        rows.replaceAll { if (it.id == id) it.copy(isRead = true) else it }
    }

    override suspend fun snooze(id: Long, until: Long) {
        rows.replaceAll { if (it.id == id) it.copy(snoozedUntil = until) else it }
    }

    override suspend fun clearSnooze(id: Long) {
        rows.replaceAll { if (it.id == id) it.copy(snoozedUntil = null) else it }
    }

    override suspend fun markAllRead() {
        rows.replaceAll { it.copy(isRead = true) }
    }

    override suspend fun delete(id: Long) {
        rows.removeAll { it.id == id }
    }

    override suspend fun deleteAll() {
        rows.clear()
    }

    override suspend fun pruneOlderThan(cutoff: Long) {
        rows.removeAll { it.receivedAt < cutoff }
    }

    override suspend fun get(id: Long): NotificationHistoryEntity? = rows.firstOrNull { it.id == id }
}

private class EngineStateDao : NotificationStateDao {

    val values = mutableMapOf<String, String>()

    override suspend fun get(key: String): String? = values[key]

    override suspend fun put(entity: NotificationStateEntity) {
        values[entity.key] = entity.value
    }

    override suspend fun delete(key: String) {
        values.remove(key)
    }

    override suspend fun all(): List<NotificationStateEntity> = emptyList()
}

private class EngineUserMediaDao : UserMediaDao {

    val ratedRows = mutableListOf<UserMediaEntity>()
    val watchedRows = mutableListOf<UserMediaEntity>()

    override fun observeRated(): Flow<List<UserMediaEntity>> = MutableStateFlow(ratedRows.toList())

    override fun observeAllRows(): Flow<List<UserMediaEntity>> = MutableStateFlow(ratedRows.toList())

    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> =
        MutableStateFlow(watchedRows.filter { it.mediaType == mediaType })

    override fun observeByType(mediaType: String): Flow<List<UserMediaEntity>> = unusedEngine()
    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> = unusedEngine()
    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> = unusedEngine()
    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> = unusedEngine()
    override fun observeRatedCount(): Flow<Int> = unusedEngine()
    override fun observeWatchlistCount(): Flow<Int> = unusedEngine()
    override fun observeWatchedCount(): Flow<Int> = unusedEngine()
    override fun observeLikedCount(): Flow<Int> = unusedEngine()
    override fun observeWatchedMovieCount(): Flow<Int> = unusedEngine()
    override fun observeWatchedSeriesCount(): Flow<Int> = unusedEngine()
    override fun observePerfectRatedCount(scale: Double): Flow<Int> = unusedEngine()
    override fun observeLowRatingCount(): Flow<Int> = unusedEngine()
    override fun observeClassicMovieCount(before: String): Flow<Int> = unusedEngine()
    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? = unusedEngine()
    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> = unusedEngine()
    override suspend fun upsert(entity: UserMediaEntity) = unusedEngine()
    override suspend fun delete(mediaId: Long, mediaType: String) = unusedEngine()
    override suspend fun insertReplace(entity: UserMediaEntity) = unusedEngine()
}

private class EngineFavoritePersonDao : FavoritePersonDao {

    val rows = mutableListOf<FavoritePersonEntity>()
    val checked = mutableListOf<String>()

    override suspend fun all(): List<FavoritePersonEntity> = rows.toList()

    override suspend fun setCheckedWorks(personId: Long, workIds: String) {
        checked += Regex("\\d+").findAll(workIds).map { it.value }
    }

    override fun observeAll(): Flow<List<FavoritePersonEntity>> = unusedEngine()
    override fun observe(personId: Long): Flow<FavoritePersonEntity?> = unusedEngine()
    override fun observeCount(): Flow<Int> = unusedEngine()
    override suspend fun upsert(entity: FavoritePersonEntity) = unusedEngine()
    override suspend fun remove(personId: Long) = unusedEngine()
}

private class EngineTmdbApi : TmdbApi {

    var showPayload: TmdbShowResponse = defaultShow()
    var creditItems: List<TmdbMediaDto> = emptyList()
    var discoverTv: List<TmdbMediaDto> = emptyList()
    var discoverMovie: List<TmdbMediaDto> = emptyList()
    var recommendationItems: List<TmdbMediaDto> = emptyList()
    var trending: List<TmdbMediaDto> = emptyList()

    override suspend fun show(id: Long, language: String, appendToResponse: String): TmdbShowResponse =
        showPayload

    override suspend fun person(
        personId: Long,
        language: String,
        appendToResponse: String,
    ): TmdbPersonResponse = TmdbPersonResponse(
        id = personId,
        name = "Actor",
        combinedCredits = TmdbCombinedCredits(cast = creditItems),
    )

    override suspend fun externalIds(kind: String, id: Long): TmdbExternalIdsDto =
        TmdbExternalIdsDto(imdbId = null)

    override suspend fun discover(
        kind: String,
        language: String,
        page: Int,
        sortBy: String,
        withGenres: String?,
        withoutGenres: String?,
        minVotes: Int?,
        providers: String?,
        watchRegion: String?,
        monetization: String?,
        releaseYear: Int?,
        airYear: Int?,
    ): TmdbPagedResponse = TmdbPagedResponse(results = if (kind == "tv") discoverTv else discoverMovie)

    override suspend fun recommendations(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbPagedResponse = TmdbPagedResponse(results = recommendationItems)

    override suspend fun trendingAll(language: String, page: Int): TmdbPagedResponse =
        TmdbPagedResponse(results = trending)

    override suspend fun trendingMovies(language: String, page: Int): TmdbPagedResponse = unusedEngine()
    override suspend fun trendingSeries(language: String, page: Int): TmdbPagedResponse = unusedEngine()
    override suspend fun genres(kind: String, language: String) = unusedEngine()
    override suspend fun watchProviders(kind: String, language: String, watchRegion: String) = unusedEngine()
    override suspend fun searchMulti(
        query: String,
        language: String,
        page: Int,
        includeAdult: Boolean,
    ): TmdbPagedResponse = unusedEngine()
    override suspend fun details(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
        includeVideoLanguage: String,
    ) = unusedEngine()
    override suspend fun season(id: Long, season: Int, language: String) = unusedEngine()
    override suspend fun titleWatchProviders(kind: String, id: Long) = unusedEngine()

    private companion object {
        fun defaultShow() = TmdbShowResponse(
            id = 1396L,
            name = "Breaking Bad",
            posterPath = "/poster.jpg",
            status = "Returning Series",
            numberOfSeasons = 2,
            seasons = listOf(
                TmdbSeasonSummaryDto(id = 1, seasonNumber = 1, airDate = "2020-01-01", episodeCount = 10),
                TmdbSeasonSummaryDto(id = 2, seasonNumber = 2, airDate = "2026-10-01", episodeCount = 10),
            ),
            lastEpisodeToAir = TmdbEpisodeToAirDto(
                seasonNumber = 2,
                episodeNumber = 10,
                airDate = "2026-10-10",
            ),
        )
    }
}

private fun unusedEngine(): Nothing = error("not used by NotificationEngineTest")

private class EngineEpisodeDao : EpisodeDao {

    val rows = mutableListOf<EpisodeEntity>()

    override fun observeForShow(showId: Long): Flow<List<EpisodeEntity>> =
        MutableStateFlow(rows.filter { it.showId == showId })

    override fun observeWatched(): Flow<List<EpisodeEntity>> =
        MutableStateFlow(rows.filter { it.isWatched })

    override suspend fun get(showId: Long, season: Int, episode: Int): EpisodeEntity? =
        rows.firstOrNull { it.showId == showId && it.season == season && it.episode == episode }

    override suspend fun upsertAll(shown: List<EpisodeEntity>) {
        rows += shown
    }

    override suspend fun countWatched(showId: Long): Int =
        rows.count { it.showId == showId && it.isWatched }

    override fun observeWatchedCount(): Flow<Int> = MutableStateFlow(rows.count { it.isWatched })

    override fun observeCompletedSeasonsCount(): Flow<Int> = MutableStateFlow(0)

    override suspend fun deleteForShow(showId: Long, mediaType: String) {
        rows.removeAll { it.showId == showId && it.mediaType == mediaType }
    }
}

private class EngineBadgeDao : BadgeDao {

    val rows = mutableListOf<BadgeEntity>()

    override fun observeAll(): Flow<List<BadgeEntity>> = MutableStateFlow(rows.toList())

    override fun observeCount(): Flow<Int> = MutableStateFlow(rows.size)

    override fun observeIds(): Flow<List<String>> = MutableStateFlow(rows.map { it.badgeId })

    override suspend fun upsert(entity: BadgeEntity) {
        rows.removeAll { it.badgeId == entity.badgeId }
        rows += entity
    }

    override suspend fun get(badgeId: String): BadgeEntity? = rows.firstOrNull { it.badgeId == badgeId }

    override suspend fun insertAll(badges: List<BadgeEntity>) {
        rows += badges
    }
}
