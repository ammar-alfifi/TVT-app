package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toAppNotification
import com.alfifi.tvtracker.core.data.mapper.toDiscoverSnapshot
import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toEntity
import com.alfifi.tvtracker.core.data.mapper.toSnapshot
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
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
import com.alfifi.tvtracker.core.domain.model.ShowSnapshot
import com.alfifi.tvtracker.core.domain.model.SubscriptionCheck
import com.alfifi.tvtracker.core.domain.notification.DiscoveryNotificationBodies
import com.alfifi.tvtracker.core.domain.notification.NotificationRules
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.Clock

/**
 * The personal notification passes (MODIFICATIONS §7): subscriptions (seasons/episodes/countdown),
 * favourite people, the backlog reminder and badge achievements.
 *
 * Split out of the repository so the data flow (reads/writes) and the engine (fetch → rules →
 * persist) stay readable. Every decision itself lives in `NotificationRules`; this class only
 * supplies data, honours the cooldowns and writes the log. Delivery discipline (quiet hours, daily
 * cap) is applied by [NotificationRepositoryImpl] at posting time.
 */
@Suppress("TooManyFunctions") // one pass per notification family plus its fetchers and helpers.
internal class NotificationEngine(
    private val userMediaDao: UserMediaDao,
    private val subscriptionDao: SubscriptionDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val episodeDao: EpisodeDao,
    private val badgeDao: BadgeDao,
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
            addAll(backlogReminder(settings, now))
            addAll(badgeLevel(settings, now))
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

    /**
     * "You have unwatched episodes" for the series you watch — at most once a week, opt-in.
     * Compares the show's last aired episode with the highest episode you marked watched.
     */
    private suspend fun backlogReminder(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        val last = stateValue(KEY_LAST_BACKLOG)?.toLongOrNull()
        val tooSoon = last != null && now - last < BACKLOG_INTERVAL_MILLIS
        val active = settings.isEnabled(NotificationType.BACKLOG_REMINDER) && !tooSoon
        val watched = if (active) episodeDao.observeWatched().first() else emptyList()
        val watchedShows = if (watched.isEmpty()) {
            emptySet()
        } else {
            userMediaDao.observeWatched(TV).first().map { it.mediaId }.toSet()
        }
        if (watchedShows.isNotEmpty()) rememberState(KEY_LAST_BACKLOG, now.toString(), now)

        val candidates = watchedShows.mapNotNull { showId ->
            val show = fetchShow(showId) ?: return@mapNotNull null
            val lastAired = show.lastEpisode ?: return@mapNotNull null
            val maxWatched = watched
                .filter { it.showId == showId }
                .maxWithOrNull(compareBy({ it.season }, { it.episode }))
                ?: return@mapNotNull null
            if (isAhead(lastAired.season, lastAired.number, maxWatched.season, maxWatched.episode)) {
                DiscoveryNotificationBodies.backlogReminder(
                    mediaId = showId,
                    title = show.title,
                    posterPath = show.posterPath,
                    airedCode = "${lastAired.season}x${lastAired.number}",
                )
            } else {
                null
            }
        }
        return persist(candidates)
    }

    /** True when the show's last aired episode is beyond the highest episode marked watched. */
    private fun isAhead(
        lastSeason: Int,
        lastNumber: Int,
        watchedSeason: Int,
        watchedEpisode: Int,
    ): Boolean = lastSeason > watchedSeason ||
        (lastSeason == watchedSeason && lastNumber > watchedEpisode)

    /** Badges unlocked since the last run — silent (MODIFICATIONS §7.2). */
    private suspend fun badgeLevel(
        settings: NotificationSettings,
        now: Long,
    ): List<AppNotification> {
        val lastSeen = stateValue(KEY_LAST_BADGE_AT)?.toLongOrNull() ?: 0L
        val fresh = if (settings.isEnabled(NotificationType.BADGE_LEVEL)) {
            badgeDao.observeAll().first().filter { it.unlockedAt > lastSeen }
        } else {
            emptyList()
        }
        if (fresh.isEmpty()) return emptyList()
        rememberState(KEY_LAST_BADGE_AT, fresh.maxOf { it.unlockedAt }.toString(), now)
        return persist(fresh.map { DiscoveryNotificationBodies.badgeLevel(it.badgeId, it.tier) })
    }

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

    private suspend fun stateValue(key: String): String? = stateDao.get(key)

    private suspend fun rememberState(key: String, value: String, now: Long) {
        stateDao.put(NotificationStateEntity(key = key, value = value, updatedAt = now))
    }

    private fun decodeWorkIds(raw: String): Set<Long> =
        runCatching { json.decodeFromString<List<Long>>(raw) }.getOrDefault(emptyList()).toSet()

    private fun encodeWorkIds(ids: List<Long>): String = json.encodeToString(ids)

    private fun statusKey(showId: Long) = "last_status_$showId"

    private companion object {
        const val TV = "tv"
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 24 * HOUR_MILLIS
        const val BACKLOG_INTERVAL_MILLIS = 7 * DAY_MILLIS
        const val HISTORY_MAX_AGE_DAYS = 30
        const val INSERT_CONFLICT = -1L
        const val KEY_LAST_BACKLOG = "notification_backlog_last_check"
        const val KEY_LAST_BADGE_AT = "notification_last_badge_at"
    }
}
