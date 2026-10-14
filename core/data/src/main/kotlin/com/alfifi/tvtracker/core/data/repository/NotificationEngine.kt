package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toAppNotification
import com.alfifi.tvtracker.core.data.mapper.toDiscoverSnapshot
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toEntity
import com.alfifi.tvtracker.core.data.mapper.toSnapshot
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationHistoryDao
import com.alfifi.tvtracker.core.database.dao.NotificationStateDao
import com.alfifi.tvtracker.core.database.dao.SubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.NotificationStateEntity
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.DiscoverSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationCandidate
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.core.domain.model.PERSONAL_RATING_SCALE
import com.alfifi.tvtracker.core.domain.model.ShowSnapshot
import com.alfifi.tvtracker.core.domain.model.SubscriptionCheck
import com.alfifi.tvtracker.core.domain.notification.DiscoveryNotificationBodies
import com.alfifi.tvtracker.core.domain.notification.NotificationRules
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.Clock

/**
 * The six check passes of `js/notifications.js`, wired to Room and the TMDB proxy.
 *
 * Split out of the repository so the data flow (reads/writes) and the engine (fetch → rules →
 * persist) stay readable. Every decision itself lives in `NotificationRules`; this class only
 * supplies data, honours the cooldowns and writes the log.
 */
@Suppress("TooManyFunctions") // one pass per notification family plus its fetchers and helpers.
internal class NotificationEngine(
    private val userMediaDao: UserMediaDao,
    private val subscriptionDao: SubscriptionDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val historyDao: NotificationHistoryDao,
    private val stateDao: NotificationStateDao,
    private val tmdbApi: TmdbApi,
    private val clock: Clock,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Runs every pass once and returns the rows that were newly logged. */
    suspend fun run(settings: NotificationSettings): List<AppNotification> {
        val now = clock.millis()
        val found = buildList {
            addAll(subscriptions(settings, now))
            addAll(favoritePeople(settings, now))
            addAll(trending(settings, now))
            addAll(recommendations(settings, now))
            addAll(dailyDiscovery(settings, now))
            addAll(passiveWatched(settings, now))
        }
        historyDao.pruneOlderThan(now - HISTORY_MAX_AGE_DAYS * DAY_MILLIS)
        return found
    }

    /** Seasons, episodes, completions, status changes and countdowns of every subscribed show. */
    private suspend fun subscriptions(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        val rows = subscriptionDao.all().filter { it.mediaType == TV }
        if (rows.isEmpty()) return emptyList()

        val candidates = mutableListOf<NotificationCandidate>()
        for (row in rows) {
            val show = fetchShow(row.mediaId) ?: continue
            val outcome = NotificationRules.evaluateSubscription(
                check = SubscriptionCheck(subscription = row.toDomain(), show = show),
                now = now,
                zone = clock.zone,
                lastStatus = stateValue(statusKey(row.mediaId)),
            )
            if (outcome.subscription != row.toDomain()) {
                subscriptionDao.upsert(outcome.subscription.toEntity(row))
            }
            outcome.status?.let { rememberState(statusKey(row.mediaId), it, now) }
            candidates += outcome.candidates.filter { settings.isEnabled(it.type) }
        }
        return persist(candidates)
    }

    /** New works of favourite people (the web's `checkFavoritePeopleWorks`). */
    private suspend fun favoritePeople(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        val people = if (settings.isEnabled(NotificationType.FAVORITE_PEOPLE)) {
            favoritePersonDao.all()
        } else {
            emptyList()
        }
        return if (people.isEmpty()) {
            emptyList()
        } else {
            val candidates = mutableListOf<NotificationCandidate>()
            for (person in people) {
                val works = fetchCredits(person.personId) ?: continue
                val seen = decodeWorkIds(person.lastCheckedWorkIds)
                val newWorks = works.filter { it.mediaId !in seen }
                val updated = (seen.toList() + newWorks.map { it.mediaId })
                    .takeLast(NotificationRules.MAX_PERSON_WORK_IDS)
                favoritePersonDao.setCheckedWorks(person.personId, encodeWorkIds(updated))
                candidates += newWorks
                    .filter { withinPersonWindow(it, now) }
                    .map { DiscoveryNotificationBodies.personWork(person.personId, person.name, it) }
            }
            persist(candidates)
        }
    }

    /** The top trending title in Saudi Arabia today, per kind (the web's `checkTrendingAlerts`). */
    private suspend fun trending(settings: NotificationSettings, now: Long): List<AppNotification> {
        if (!settings.isEnabled(NotificationType.TRENDING)) return emptyList()
        val dayKey = AirTimeFormatter.dayKey(now, clock.zone)
        val subscribedTv = subscriptionDao.all().filter { it.mediaType == TV }.map { it.mediaId }.toSet()
        val candidates = mutableListOf<NotificationCandidate>()

        val show = fetchDiscover(TV)?.firstOrNull { item ->
            item.posterPath != null &&
                item.mediaId !in subscribedTv &&
                item.popularity > NotificationRules.MIN_TRENDING_POPULARITY &&
                !hasRecent(NotificationType.TRENDING, item.mediaId, TV, now)
        }
        show?.let { candidates += DiscoveryNotificationBodies.trendingShow(it, dayKey) }

        val movie = fetchDiscover(MOVIE)?.firstOrNull { item ->
            item.posterPath != null &&
                item.popularity > NotificationRules.MIN_TRENDING_POPULARITY &&
                !hasRecent(NotificationType.TRENDING, item.mediaId, MOVIE, now)
        }
        movie?.let { candidates += DiscoveryNotificationBodies.trendingMovie(it, dayKey) }

        return persist(candidates)
    }

    /** One recommendation derived from the highest-rated titles (the web's `checkSmartRecommendations`). */
    private suspend fun recommendations(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        if (!settings.isEnabled(NotificationType.RECOMMENDATION)) return emptyList()
        val rated = userMediaDao.observeRated().first()
        val ratedKeys = rated.map { it.mediaId to it.mediaType }.toSet()
        val subscribed = subscriptionDao.all().map { it.mediaId to it.mediaType }.toSet()
        val bases = rated
            .filter { NotificationRules.isHighRating(it.userRating ?: 0.0, PERSONAL_RATING_SCALE) }
            .sortedByDescending { it.userRating }
            .take(MAX_RECOMMENDATION_BASES)

        val picked = bases.firstNotNullOfOrNull { base ->
            pickRecommendation(base.mediaType, base.mediaId, ratedKeys, subscribed, now)?.let { base to it }
        }
        return picked?.let { (base, item) ->
            persist(listOf(DiscoveryNotificationBodies.recommendation(base.mediaId, item)))
        }.orEmpty()
    }

    /** The daily discovery, one per calendar day (the web's `checkDailyDiscovery`). */
    private suspend fun dailyDiscovery(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        if (!settings.isEnabled(NotificationType.DAILY_DISCOVERY)) return emptyList()
        val dayKey = AirTimeFormatter.dayKey(now, clock.zone)
        val items = if (stateValue(KEY_LAST_DISCOVERY) == dayKey) {
            emptyList()
        } else {
            fetchTrendingAll().orEmpty().filter { it.posterPath != null }
        }
        return if (items.isEmpty()) {
            emptyList()
        } else {
            val pick = items[NotificationRules.pickDiscoveryIndex(items.size, dayKey)]
            rememberState(KEY_LAST_DISCOVERY, dayKey, now)
            persist(listOf(DiscoveryNotificationBodies.dailyDiscovery(pick, dayKey)))
        }
    }

    /** Watched-but-not-subscribed series that gained a season (the web's `checkPassiveWatchedSeries`). */
    private suspend fun passiveWatched(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        val interval = settings.passiveCheckHours * HOUR_MILLIS
        val last = stateValue(KEY_LAST_PASSIVE)?.toLongOrNull()
        val due = settings.isEnabled(NotificationType.PASSIVE_WATCHED) &&
            (last == null || now - last >= interval)
        val shows = if (due) passiveShows() else emptyList()
        return if (shows.isEmpty()) emptyList() else checkPassiveShows(shows, now)
    }

    private suspend fun passiveShows(): List<Long> {
        val subscribed = subscriptionDao.all().filter { it.mediaType == TV }.map { it.mediaId }.toSet()
        return userMediaDao.observeWatched(TV).first()
            .map { it.mediaId }
            .filter { it !in subscribed }
            .take(MAX_PASSIVE_SHOWS)
    }

    private suspend fun checkPassiveShows(showIds: List<Long>, now: Long): List<AppNotification> {
        val dayKey = AirTimeFormatter.dayKey(now, clock.zone)
        var dailyCount = dailyCountFor(dayKey)
        val candidates = mutableListOf<NotificationCandidate>()

        for (showId in showIds) {
            if (dailyCount >= NotificationRules.MAX_PASSIVE_PER_DAY) break
            val show = fetchShow(showId)
            val seasons = show?.numberOfSeasons
            if (show != null && seasons != null) {
                val known = stateValue(passiveSeasonKey(showId))?.toIntOrNull()
                if (known == null) {
                    rememberState(passiveSeasonKey(showId), seasons.toString(), now)
                } else if (seasons > known) {
                    candidates += DiscoveryNotificationBodies.passiveNewSeason(
                        showId = showId,
                        showName = show.title,
                        seasonNumber = seasons,
                        posterPath = show.posterPath,
                    )
                    dailyCount++
                    rememberState(passiveSeasonKey(showId), seasons.toString(), now)
                }
            }
        }
        rememberState(KEY_PASSIVE_DAILY, "$dayKey|$dailyCount", now)
        rememberState(KEY_LAST_PASSIVE, now.toString(), now)
        return persist(candidates)
    }

    /** The recommendation of one base title: highest vote count that passes every filter. */
    private suspend fun pickRecommendation(
        kind: String,
        baseId: Long,
        ratedKeys: Set<Pair<Long, String>>,
        subscribed: Set<Pair<Long, String>>,
        now: Long,
    ): DiscoverSnapshot? = fetchRecommendations(kind, baseId)
        ?.filter { item ->
            item.posterPath != null &&
                (item.mediaId to item.mediaType) !in ratedKeys &&
                !(item.mediaType == TV && (item.mediaId to item.mediaType) in subscribed) &&
                !hasRecent(NotificationType.RECOMMENDATION, item.mediaId, item.mediaType, now)
        }
        ?.maxByOrNull { it.voteCount }

    /**
     * Writes the candidates and returns the ones that made it in. The unique `dedupKey` index plus
     * `INSERT OR IGNORE` is what makes repeated events impossible — the web's
     * `history.some(n => n.id === id)` check, enforced by the database instead.
     */
    private suspend fun persist(candidates: List<NotificationCandidate>): List<AppNotification> {
        if (candidates.isEmpty()) return emptyList()
        val now = clock.millis()
        val saved = mutableListOf<AppNotification>()
        for (candidate in candidates) {
            val row = candidate.toEntity(now)
            val id = historyDao.insert(row)
            if (id != INSERT_CONFLICT) saved += row.copy(id = id).toAppNotification()
        }
        return saved
    }

    private suspend fun hasRecent(
        type: NotificationType,
        mediaId: Long,
        mediaType: String?,
        now: Long,
    ): Boolean {
        val hours = when (type) {
            NotificationType.TRENDING -> NotificationRules.TRENDING_COOLDOWN_HOURS
            NotificationType.RECOMMENDATION -> NotificationRules.RECOMMENDATION_COOLDOWN_HOURS
            else -> DEFAULT_COOLDOWN_HOURS
        }
        val since = now - hours * HOUR_MILLIS
        return historyDao.countRecentForMedia(type.raw, mediaId, mediaType, since) > 0
    }

    private fun withinPersonWindow(item: DiscoverSnapshot, now: Long): Boolean {
        val release = AirTimeFormatter.parseAirdate(item.releaseDate, clock.zone) ?: return false
        return NotificationRules.isWithinPersonWindow((release - now).toDouble() / DAY_MILLIS)
    }

    private suspend fun fetchShow(showId: Long): ShowSnapshot? =
        runCatching { tmdbApi.show(showId).toSnapshot() }.getOrNull()

    private suspend fun fetchCredits(personId: Long): List<DiscoverSnapshot>? = runCatching {
        val credits = tmdbApi.person(personId).combinedCredits
        (credits?.cast.orEmpty() + credits?.crew.orEmpty())
            .distinctBy { it.id }
            .map { it.toDiscoverSnapshot(TV) }
    }.getOrNull()

    private suspend fun fetchDiscover(kind: String): List<DiscoverSnapshot>? = runCatching {
        tmdbApi.discover(
            kind = kind,
            sortBy = POPULARITY_DESC,
            watchRegion = SA_REGION,
            monetization = FLATRATE_OR_FREE,
        ).results.map { it.toDiscoverSnapshot(kind) }
    }.getOrNull()

    private suspend fun fetchRecommendations(kind: String, id: Long): List<DiscoverSnapshot>? =
        runCatching { tmdbApi.recommendations(kind, id).results.map { it.toDiscoverSnapshot(kind) } }
            .getOrNull()

    private suspend fun fetchTrendingAll(): List<DiscoverSnapshot>? = runCatching {
        tmdbApi.trendingAll().results.map { it.toDiscoverSnapshot(MOVIE) }
    }.getOrNull()

    private suspend fun dailyCountFor(dayKey: String): Int {
        val raw = stateValue(KEY_PASSIVE_DAILY).orEmpty()
        return if (raw.startsWith("$dayKey|")) raw.substringAfter('|').toIntOrNull() ?: 0 else 0
    }

    private suspend fun stateValue(key: String): String? = stateDao.get(key)

    private suspend fun rememberState(key: String, value: String, now: Long) {
        stateDao.put(NotificationStateEntity(key = key, value = value, updatedAt = now))
    }

    private fun decodeWorkIds(raw: String): Set<Long> =
        runCatching { json.decodeFromString<List<Long>>(raw) }.getOrDefault(emptyList()).toSet()

    private fun encodeWorkIds(ids: List<Long>): String = json.encodeToString(ids)

    private fun statusKey(showId: Long) = "last_status_$showId"

    private fun passiveSeasonKey(showId: Long) = "passive_last_season_$showId"

    private companion object {
        const val TV = "tv"
        const val MOVIE = "movie"
        const val SA_REGION = "SA"
        const val FLATRATE_OR_FREE = "flatrate|free"
        const val POPULARITY_DESC = "popularity.desc"
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 24 * HOUR_MILLIS
        const val HISTORY_MAX_AGE_DAYS = 30
        const val DEFAULT_COOLDOWN_HOURS = 24L
        const val MAX_RECOMMENDATION_BASES = 5
        const val MAX_PASSIVE_SHOWS = 10
        const val INSERT_CONFLICT = -1L
        const val KEY_LAST_DISCOVERY = "last_daily_discovery_date"
        const val KEY_LAST_PASSIVE = "notification_passive_last_check"
        const val KEY_PASSIVE_DAILY = "notification_passive_daily_count"
    }
}
