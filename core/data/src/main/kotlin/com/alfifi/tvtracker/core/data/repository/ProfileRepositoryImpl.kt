package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.toUnlockedBadge
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.badges.BadgesEvaluator
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.GenreTaste
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PERSONAL_RATING_SCALE
import com.alfifi.tvtracker.core.domain.model.PersonTaste
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Profile + achievements store.
 *
 * The stats snapshot is one combined Room flow, so the badge check re-runs on every write anywhere
 * in the app (rating a title, creating a list, favouriting a person, …) — the same trigger the web
 * installs by patching `localStorage.setItem`.
 */
@Singleton
@Suppress("TooManyFunctions") // one accessor per profile projection keeps the store readable.
class ProfileRepositoryImpl @Inject constructor(
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val customListDao: CustomListDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val subscriptionDao: NotificationSubscriptionDao,
    private val badgeDao: BadgeDao,
    private val detailCacheDao: DetailCacheDao,
    private val profileStore: ProfileHeaderStore,
    private val cloudBackup: CloudBackupRepository,
    private val json: Json,
) : ProfileRepository {

    override fun observeProfile(): Flow<UserProfile> = profileStore.profile

    override fun observeBadgeStats(): Flow<BadgeStats> = baseBadgeStats()
        .combine(customListDao.observeListCount()) { stats, value -> stats.copy(customLists = value) }
        .combine(customListDao.observeMaxItemsInList()) { stats, value -> stats.copy(maxItemsInList = value) }
        .combine(userMediaDao.observeClassicMovieCount(CLASSIC_MOVIE_BEFORE)) { stats, value ->
            stats.copy(classicMoviesCount = value)
        }
        .combine(userMediaDao.observeLowRatingCount()) { stats, value ->
            stats.copy(hasLowRating = value > 0)
        }
        .combine(favoritePersonDao.observeCount()) { stats, value ->
            stats.copy(hasFavoritePerson = value > 0)
        }
        .combine(subscriptionDao.observeCount()) { stats, value ->
            stats.copy(hasNotificationSub = value > 0)
        }
        .combine(profileStore.cloudUsername) { stats, value ->
            stats.copy(hasCloud = !value.isNullOrBlank())
        }

    override fun observeStats(): Flow<ProfileStats> = combine(
        observeBadgeStats(),
        userMediaDao.observeWatchlistCount(),
        episodeDao.observeWatchedCount(),
        badgeDao.observeCount(),
    ) { badgeStats, watchlist, episodes, badges ->
        ProfileStats(
            watched = badgeStats.watchedTotal,
            movies = badgeStats.moviesWatched,
            series = badgeStats.seriesWatched,
            rated = badgeStats.totalRatings,
            watchlist = watchlist,
            liked = badgeStats.totalLikes,
            lists = badgeStats.customLists,
            episodes = episodes,
            badges = badges,
        )
    }

    override fun observeBadges(): Flow<List<UnlockedBadge>> =
        badgeDao.observeAll().map { rows -> rows.map { it.toUnlockedBadge() } }

    override fun observeDashboard(): Flow<ProfileDashboard> = combine(
        userMediaDao.observeAllRows(),
        episodeDao.observeWatched(),
        episodeDao.observeRated(),
    ) { rows, episodes, ratedEpisodes -> Triple(rows, episodes, ratedEpisodes) }
        .map { (rows, episodes, ratedEpisodes) -> buildDashboard(rows, episodes, ratedEpisodes) }
        // The aggregation (including decoding cached credits) is CPU-heavy: keep it off the
        // Main dispatcher the collectors run on.
        .flowOn(Dispatchers.Default)

    /** Hours, taste, streaks, summaries and highlights — computed in Kotlin (small personal set). */
    private suspend fun buildDashboard(
        rows: List<UserMediaEntity>,
        episodes: List<EpisodeEntity>,
        ratedEpisodes: List<EpisodeEntity>,
    ): ProfileDashboard {
        val watched = rows.filter { it.isWatched }
        val rated = rows.filter { it.userRating != null }
        // One lookup table instead of a linear scan per episode (was O(episodes × rows)).
        val rowsByMediaId = rows.associateBy { it.mediaId }

        val movieMinutes = watched
            .filter { it.mediaType == "movie" }
            .sumOf { (it.runtimeMinutes ?: 0).toLong() }
        val episodeMinutes = episodes.sumOf { episode ->
            rowsByMediaId[episode.showId]?.runtimeMinutes?.toLong() ?: 0L
        }

        val genres = genreTaste(rows)

        val (currentStreak, longestStreak) = streaksOf(rows, episodes)

        val today = Instant.now().atZone(ZONE).toLocalDate()
        val monthStart = today.withDayOfMonth(1).atStartOfDay(ZONE).toInstant().toEpochMilli()
        val yearStart = today.withDayOfYear(1).atStartOfDay(ZONE).toInstant().toEpochMilli()
        val (directors, actors) = topPeople(rows.map { it.mediaId to it.mediaType }.toSet())
        val summary = episodeRatings(ratedEpisodes, rowsByMediaId)

        val counters = activityCounters(watched, rated, episodes, monthStart, yearStart)

        return ProfileDashboard(
            watchMinutes = movieMinutes + episodeMinutes,
            genres = genres,
            topDirectors = directors,
            topActors = actors,
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            monthWatched = counters.monthWatched,
            monthRated = counters.monthRated,
            monthMovies = counters.monthMovies,
            monthSeries = counters.monthSeries,
            monthEpisodes = counters.monthEpisodes,
            yearWatched = counters.yearWatched,
            yearRated = counters.yearRated,
            topRated = rated.sortedByDescending { it.userRating }
                .take(HIGHLIGHTS)
                .map { it.toDashboardSummary() },
            recentlyWatched = watched.sortedByDescending { it.watchedAt ?: 0 }
                .take(HIGHLIGHTS)
                .map { it.toDashboardSummary() },
            ratedEpisodes = summary.count,
            averageEpisodeRating = summary.average,
            episodeRatingHistogram = summary.histogram,
            topRatedEpisodes = summary.top,
        )
    }

    /** This month's and this year's counters, split the way the account header presents them. */
    private fun activityCounters(
        watched: List<UserMediaEntity>,
        rated: List<UserMediaEntity>,
        episodes: List<EpisodeEntity>,
        monthStart: Long,
        yearStart: Long,
    ): ActivityCounters = ActivityCounters(
        monthWatched = watched.count { (it.watchedAt ?: 0) >= monthStart },
        monthRated = rated.count { (it.ratedAt ?: 0) >= monthStart },
        monthMovies = watched.count {
            it.mediaType == "movie" && (it.watchedAt ?: 0) >= monthStart
        },
        monthSeries = watched.count {
            it.mediaType == "tv" && (it.watchedAt ?: 0) >= monthStart
        },
        monthEpisodes = episodes.count { (it.watchedAt ?: 0) >= monthStart },
        yearWatched = watched.count { (it.watchedAt ?: 0) >= yearStart },
        yearRated = rated.count { (it.ratedAt ?: 0) >= yearStart },
    )

    /** The dated counters of the dashboard. */
    private data class ActivityCounters(
        val monthWatched: Int,
        val monthRated: Int,
        val monthMovies: Int,
        val monthSeries: Int,
        val monthEpisodes: Int,
        val yearWatched: Int,
        val yearRated: Int,
    )

    /** Current and longest streak over the distinct local days with a viewing on record. */
    private fun streaksOf(
        rows: List<UserMediaEntity>,
        episodes: List<EpisodeEntity>,
    ): Pair<Int, Int> {
        val dates = (rows.mapNotNull { it.watchedAt } + episodes.mapNotNull { it.watchedAt })
            .map { Instant.ofEpochMilli(it).atZone(ZONE).toLocalDate() }
            .distinct()
            .sortedDescending()
        return streaks(dates)
    }

    /** Genre ids of every title the user watched or rated, most-watched first. */
    private fun genreTaste(rows: List<UserMediaEntity>): List<GenreTaste> =
        rows.filter { it.isWatched || it.userRating != null }
            .flatMap { it.genres?.split(",").orEmpty() }
            .mapNotNull { it.trim().toIntOrNull() }
            .groupingBy { it }
            .eachCount()
            .map { (id, count) -> GenreTaste(id, count) }
            .sortedByDescending { it.count }
            .take(MAX_GENRES)

    /** Count, mean, histogram and highlights of the user's own episode scores, in one pass. */
    private fun episodeRatings(
        ratedEpisodes: List<EpisodeEntity>,
        rowsByMediaId: Map<Long, UserMediaEntity>,
    ): EpisodeRatingsSummary {
        val scores = ratedEpisodes.mapNotNull { it.userRating }
        val top = ratedEpisodes.take(EPISODE_HIGHLIGHTS).map { episode ->
            val show = rowsByMediaId[episode.showId]
            RatedEpisode(
                showId = episode.showId,
                showTitle = show?.title.orEmpty(),
                posterPath = show?.posterPath,
                season = episode.season,
                episode = episode.episode,
                episodeTitle = episode.title,
                rating = episode.userRating ?: 0.0,
                watchedAt = episode.watchedAt,
            )
        }
        return EpisodeRatingsSummary(
            count = ratedEpisodes.size,
            average = scores.takeIf { it.isNotEmpty() }?.average(),
            // Half-star buckets: score × 2 keeps 7.5 apart from 7.0 without losing the grid.
            histogram = ratedEpisodes.groupingBy { ((it.userRating ?: 0.0) * 2).roundToInt() }
                .eachCount(),
            top = top,
        )
    }

    /** The profile's episode-rating projection, before it is spread into the dashboard. */
    private data class EpisodeRatingsSummary(
        val count: Int,
        val average: Double?,
        val histogram: Map<Int, Int>,
        val top: List<RatedEpisode>,
    )

    /** Aggregates the top directors/cast of the titles the user tracks, from cached details. */
    private suspend fun topPeople(
        tracked: Set<Pair<Long, String>>,
    ): Pair<List<PersonTaste>, List<PersonTaste>> {
        if (tracked.isEmpty()) return emptyList<PersonTaste>() to emptyList()
        val directors = mutableMapOf<Long, PersonTaste>()
        val actors = mutableMapOf<Long, PersonTaste>()
        detailCacheDao.allDetails().forEach { entity ->
            // The cache key is `details|<type>|<id>|<lang>`, so we can skip the (expensive) JSON
            // decode for every title the user does not track before paying that cost.
            val parts = entity.cacheKey.split(SEPARATOR)
            val type = parts.getOrNull(1) ?: return@forEach
            val mediaId = parts.getOrNull(2)?.toLongOrNull() ?: return@forEach
            if ((mediaId to type) !in tracked) return@forEach
            val payload = runCatching {
                json.decodeFromString(CachedDetailsPayload.serializer(), entity.payload)
            }.getOrNull() ?: return@forEach
            payload.details.credits?.crew.orEmpty()
                .filter { it.department == DIRECTING || it.job == DIRECTOR }
                .forEach { crew -> directors.bump(crew.id, crew.name) }
            payload.details.credits?.cast.orEmpty()
                .sortedBy { it.order ?: Int.MAX_VALUE }
                .take(TOP_BILLED)
                .forEach { cast -> actors.bump(cast.id, cast.name) }
        }
        return directors.ranked() to actors.ranked()
    }

    /** Consecutive watched days ending today/yesterday, plus the longest run ever. */
    private fun streaks(dates: List<LocalDate>): Pair<Int, Int> {
        if (dates.isEmpty()) return 0 to 0
        val today = LocalDate.now(ZONE)
        var current = 0
        var expected = dates.first().takeIf { it == today || it == today.minusDays(1) }
        if (expected != null) {
            for (date in dates) {
                if (date != expected) break
                current++
                expected = expected.minusDays(1)
            }
        }
        var longest = 1
        var run = 1
        for (index in 1 until dates.size) {
            run = if (dates[index] == dates[index - 1].minusDays(1)) run + 1 else 1
            longest = maxOf(longest, run)
        }
        return current to longest
    }

    private fun MutableMap<Long, PersonTaste>.bump(personId: Long, name: String) {
        val existing = this[personId]
        this[personId] = PersonTaste(personId, name, (existing?.count ?: 0) + 1)
    }

    private fun Map<Long, PersonTaste>.ranked(): List<PersonTaste> =
        values.sortedByDescending { it.count }.take(MAX_PEOPLE)

    private fun UserMediaEntity.toDashboardSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        releaseDate = releaseDate,
        imdbRating = imdbRating,
        ratingSource = RatingSource.fromRaw(ratingSource),
        genreIds = genres?.split(",").orEmpty().mapNotNull { it.trim().toIntOrNull() },
        runtimeMinutes = runtimeMinutes,
    )

    override suspend fun checkBadges(): List<BadgeDefinition> {
        val unlockedIds = badgeDao.observeIds().first().toSet()
        val earned = BadgesEvaluator.evaluate(observeBadgeStats().first(), unlockedIds)
        if (earned.isNotEmpty()) {
            val now = System.currentTimeMillis()
            badgeDao.insertAll(
                earned.map { badge -> BadgeEntity(badgeId = badge.id, tier = badge.tier.raw, unlockedAt = now) },
            )
        }
        return earned
    }

    override suspend fun updateProfile(imageUrl: String?) =
        profileStore.setProfile(imageUrl)

    /**
     * A signed-in account shares its whole document — ratings, liked titles and lists — through the
     * web's `?cloudProfile=…&token=…` link. The self-contained card is the fallback for guests and
     * for a failed upload, so sharing never dead-ends.
     */
    override suspend fun shareLink(name: String): String {
        val cloud = cloudBackup.publishProfileShare() as? CloudResult.Success
        return cloud?.value ?: ProfileShareCodec.encode(snapshot(name))
    }

    override fun decodeShareLink(data: String): ProfileShare? = ProfileShareCodec.decode(data)

    /** Five counters share one `combine`; the rest are folded in one at a time. */
    private fun baseBadgeStats(): Flow<BadgeStats> = combine(
        userMediaDao.observeWatchedMovieCount(),
        userMediaDao.observeWatchedSeriesCount(),
        userMediaDao.observeRatedCount(),
        userMediaDao.observePerfectRatedCount(PERSONAL_RATING_SCALE),
        userMediaDao.observeLikedCount(),
    ) { movies, series, ratings, perfect, likes ->
        BadgeStats(
            moviesWatched = movies,
            seriesWatched = series,
            totalRatings = ratings,
            perfectRatings = perfect,
            totalLikes = likes,
        )
    }

    private suspend fun snapshot(name: String): ProfileShare {
        val unlockedIds = badgeDao.observeAll().first().map { it.badgeId }
        val points = BadgesCatalog.pointsOf(unlockedIds)
        return ProfileShare(
            name = name,
            points = points,
            level = BadgeLevels.levelFor(points).name,
            stats = observeStats().first(),
            badgeIds = unlockedIds,
        )
    }

    private companion object {
        /** The web's `old_school` criterion: released before 1990. */
        const val CLASSIC_MOVIE_BEFORE = "1990-01-01"
        val ZONE: ZoneId = ZoneId.systemDefault()
        const val MAX_GENRES = 6
        const val MAX_PEOPLE = 6
        const val HIGHLIGHTS = 10
        const val EPISODE_HIGHLIGHTS = 5
        const val TOP_BILLED = 5
        const val DIRECTING = "Directing"
        const val DIRECTOR = "Director"
        const val SEPARATOR = "|"
    }
}
