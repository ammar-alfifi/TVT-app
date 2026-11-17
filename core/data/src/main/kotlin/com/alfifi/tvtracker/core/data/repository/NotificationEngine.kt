package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toDomain
import com.alfifi.tvtracker.core.data.mapper.toEntity
import com.alfifi.tvtracker.core.data.mapper.toShowSnapshot
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationCheckpointDao
import com.alfifi.tvtracker.core.database.dao.NotificationInboxDao
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.NotificationCheckpointEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.notification.EpisodeRef
import com.alfifi.tvtracker.core.domain.notification.NotificationDraft
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationRules
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.alfifi.tvtracker.core.domain.notification.NotificationText
import com.alfifi.tvtracker.core.domain.notification.ShowEvaluation
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.Clock

/**
 * The scan engine. It gathers source data, asks the pure rules for drafts, and writes each draft
 * once. Nothing here decides whether a row should reach the system tray — delivery is a separate
 * policy.
 */
@Suppress("TooManyFunctions") // one pass per event family, plus the fetchers and checkpoints.
internal class NotificationEngine(
    private val inboxDao: NotificationInboxDao,
    private val subscriptionDao: NotificationSubscriptionDao,
    private val checkpointDao: NotificationCheckpointDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val badgeDao: BadgeDao,
    private val episodeDao: EpisodeDao,
    private val userMediaDao: UserMediaDao,
    private val tmdbApi: TmdbApi,
    private val text: NotificationText,
    private val clock: Clock,
    private val transactionRunner: TransactionRunner,
) {

    private val json = Json { ignoreUnknownKeys = true }

    @Suppress("ReturnCount") // disabled / discovery-only exits mirror the two phases.
    suspend fun scan(preferences: NotificationPreferences): NotificationScanSummary {
        if (!preferences.enabled) {
            return NotificationScanSummary(discovered = 0, failed = 0, nextAirAt = null)
        }
        val now = clock.millis()
        val shows = mutableMapOf<Long, ShowSnapshot?>()
        var failures = 0
        var nextAirAt: Long? = null

        val drafts = buildList {
            val showsResult = checkShows(now, shows)
            failures += showsResult.failures
            nextAirAt = showsResult.nextAirAt
            addAll(showsResult.drafts)

            val people = checkFavoritePeople(now, preferences)
            failures += people.failures
            addAll(people.drafts)

            val backlog = checkBacklog(now, preferences, shows)
            failures += backlog.failures
            addAll(backlog.drafts)

            addAll(checkBadges(preferences, now))
            addAll(checkDigest(preferences, now))
        }

        val accepted = drafts
            .filter { preferences.isKindEnabled(it.kind) }
            .filter { it.kind != NotificationKind.UNKNOWN }
        val discovered = persist(accepted, now)
        inboxDao.deleteOlderThan(now - RETENTION_MILLIS)
        return NotificationScanSummary(
            discovered = discovered,
            failed = failures,
            nextAirAt = nextAirAt,
        )
    }

    private suspend fun checkShows(
        now: Long,
        cache: MutableMap<Long, ShowSnapshot?>,
    ): SourceResult {
        val rows = subscriptionDao.all().filter { it.mediaType == TV }
        val drafts = mutableListOf<NotificationDraft>()
        val subscriptionsToWrite = mutableListOf<NotificationSubscriptionEntity>()
        var failures = 0
        var nextAirAt: Long? = null

        for (row in rows) {
            val show = cache.getOrPut(row.mediaId) { fetchShow(row.mediaId) }
            if (show == null) {
                failures++
                row.nextAirAt?.takeIf { it > now }?.let { nextAirAt = earliest(nextAirAt, it) }
                continue
            }
            val evaluation = evaluateWithoutWatched(row.toDomain(), show, now)
            subscriptionsToWrite += evaluation.subscription.toEntity(row)
            evaluation.subscription.nextAirAt?.takeIf { it > now }?.let {
                nextAirAt = earliest(nextAirAt, it)
            }
            drafts += evaluation.drafts
        }
        // Fetching is done: never hold a transaction open across the network calls above.
        transactionRunner.run {
            subscriptionsToWrite.forEach { subscriptionDao.upsert(it) }
        }
        return SourceResult(drafts, failures, nextAirAt)
    }

    /**
     * The pure rules know air dates, not the user's history. Drop the drafts for episodes already
     * marked watched here, and move the subscription's baseline past them — otherwise the next
     * scan announces an episode the user watched minutes ago.
     */
    private suspend fun evaluateWithoutWatched(
        subscription: NotificationSubscription,
        show: ShowSnapshot,
        now: Long,
    ): ShowEvaluation {
        val evaluation = NotificationRules.evaluateShow(
            subscription = subscription,
            show = show,
            now = now,
            zone = clock.zone,
            text = text,
        )
        val watched = episodeDao.watchedFor(subscription.mediaId).map { it.season to it.episode }
        return NotificationRules.skipWatched(evaluation, watched)
    }

    @Suppress("LoopWithTooManyJumpStatements") // a failed person fetch must not block the rest.
    private suspend fun checkFavoritePeople(
        now: Long,
        preferences: NotificationPreferences,
    ): SourceResult {
        if (!preferences.isKindEnabled(NotificationKind.FAVORITE_WORK)) {
            return SourceResult(emptyList(), 0, null)
        }
        val drafts = mutableListOf<NotificationDraft>()
        var failures = 0

        for (person in favoritePersonDao.all()) {
            val works = runCatching { fetchCredits(person.personId) }.getOrNull()
            if (works == null) {
                failures++
                continue
            }
            val seen = decodeIds(person.lastCheckedWorkIds)
            val fresh = works.filter { it.first !in seen }
            val updated = (seen + works.map { it.first }).distinct().takeLast(MAX_PERSON_WORK_IDS)
            favoritePersonDao.setCheckedWorks(person.personId, encodeIds(updated))

            // First sight of a person is a baseline, not a burst of "new work" notifications.
            if (seen.isEmpty()) continue

            fresh
                .filter { (_, media) -> withinPersonWindow(media.releaseDate, now) }
                .take(MAX_NEW_WORKS_PER_PERSON)
                .forEach { (mediaId, media) ->
                    drafts += NotificationDraft(
                        eventKey = "person_work_${person.personId}_$mediaId",
                        kind = NotificationKind.FAVORITE_WORK,
                        title = text.title(NotificationKind.FAVORITE_WORK),
                        body = text.favoriteWork(person.name, media.title),
                        mediaId = mediaId,
                        mediaType = media.mediaType,
                        posterPath = media.posterPath,
                        priority = NotificationPriority.LOW,
                    )
                }
        }
        return SourceResult(drafts, failures, null)
    }

    @Suppress("LoopWithTooManyJumpStatements", "ReturnCount")
    private suspend fun checkBacklog(
        now: Long,
        preferences: NotificationPreferences,
        cache: MutableMap<Long, ShowSnapshot?>,
    ): SourceResult {
        if (!preferences.isKindEnabled(NotificationKind.BACKLOG)) {
            return SourceResult(emptyList(), 0, null)
        }
        val last = checkpoint(BACKLOG_CHECKPOINT)?.toLongOrNull()
        if (last != null && now - last < BACKLOG_INTERVAL_MILLIS) {
            return SourceResult(emptyList(), 0, null)
        }

        val watchedEpisodes = episodeDao.observeWatched().first()
        val watchedShows = userMediaDao.observeWatched(TV).first()
        val drafts = mutableListOf<NotificationDraft>()
        var failures = 0

        for (showRow in watchedShows) {
            val latest = watchedEpisodes
                .filter { it.showId == showRow.mediaId }
                .maxWithOrNull(compareBy({ it.season }, { it.episode }))
                ?: continue
            val show = cache.getOrPut(showRow.mediaId) { fetchShow(showRow.mediaId) }
            if (show == null) {
                failures++
                continue
            }
            val aired = show.lastAired ?: continue
            if (!NotificationRules.isAfter(
                    season = aired.season,
                    episode = aired.number,
                    lastSeason = latest.season,
                    lastEpisode = latest.episode,
                )
            ) {
                continue
            }
            drafts += NotificationDraft(
                eventKey = "backlog_${showRow.mediaId}_" +
                    NotificationRules.episodeCode(aired.season, aired.number),
                kind = NotificationKind.BACKLOG,
                title = text.title(NotificationKind.BACKLOG),
                body = text.backlog(show.title.ifBlank { showRow.title }, aired.season, aired.number),
                mediaId = showRow.mediaId,
                mediaType = TV,
                posterPath = show.posterPath ?: showRow.posterPath,
                priority = NotificationPriority.LOW,
                episode = EpisodeRef(
                    id = aired.id,
                    title = aired.title,
                    season = aired.season,
                    number = aired.number,
                    seasonTotal = show.seasons.firstOrNull { it.number == aired.season }?.episodeCount,
                ),
            )
        }
        setCheckpoint(BACKLOG_CHECKPOINT, now.toString(), now)
        return SourceResult(drafts, failures, null)
    }

    @Suppress("ReturnCount") // each guard is an early exit from the weekly cadence.
    private suspend fun checkBadges(
        preferences: NotificationPreferences,
        now: Long,
    ): List<NotificationDraft> {
        val badges = badgeDao.observeAll().first()
        val highest = badges.maxOfOrNull { it.unlockedAt } ?: return emptyList()
        val last = checkpoint(BADGES_CHECKPOINT)?.toLongOrNull()
        if (last == null) {
            setCheckpoint(BADGES_CHECKPOINT, highest.toString(), now)
            return emptyList()
        }
        val fresh = badges.filter { it.unlockedAt > last }
        if (fresh.isNotEmpty()) {
            setCheckpoint(BADGES_CHECKPOINT, fresh.maxOf { it.unlockedAt }.toString(), now)
        }
        if (!preferences.isKindEnabled(NotificationKind.ACHIEVEMENT)) return emptyList()
        return fresh.map { badge ->
            NotificationDraft(
                eventKey = "badge_${badge.badgeId}",
                kind = NotificationKind.ACHIEVEMENT,
                title = text.title(NotificationKind.ACHIEVEMENT),
                body = text.achievement(badge.badgeId, badge.tier),
                priority = NotificationPriority.LOW,
            )
        }
    }

    @Suppress("ReturnCount") // cadence + empty-week guards are clearer as early exits.
    private suspend fun checkDigest(
        preferences: NotificationPreferences,
        now: Long,
    ): List<NotificationDraft> {
        if (!preferences.isKindEnabled(NotificationKind.WEEKLY_DIGEST)) return emptyList()
        val last = checkpoint(DIGEST_CHECKPOINT)?.toLongOrNull()
        if (last == null) {
            setCheckpoint(DIGEST_CHECKPOINT, now.toString(), now)
            return emptyList()
        }
        if (now - last < DIGEST_INTERVAL_MILLIS) return emptyList()

        val episodes = episodeDao.countWatchedSince(last)
        val movies = userMediaDao.countWatchedMoviesSince(last)
        setCheckpoint(DIGEST_CHECKPOINT, now.toString(), now)
        if (episodes + movies == 0) return emptyList()

        return listOf(
            NotificationDraft(
                eventKey = "digest_${AirTimeFormatter.dayKey(now, clock.zone)}",
                kind = NotificationKind.WEEKLY_DIGEST,
                title = text.title(NotificationKind.WEEKLY_DIGEST),
                body = text.weeklyDigest(episodes, movies),
                priority = NotificationPriority.LOW,
            ),
        )
    }

    private suspend fun persist(drafts: List<NotificationDraft>, now: Long): Int {
        var inserted = 0
        transactionRunner.run {
            for (draft in drafts.distinctBy { it.eventKey }) {
                if (inboxDao.insert(draft.toEntity(now)) != INSERT_CONFLICT) inserted++
            }
        }
        return inserted
    }

    private suspend fun fetchShow(showId: Long): ShowSnapshot? =
        runCatching { tmdbApi.show(showId).toShowSnapshot() }.getOrNull()

    private suspend fun fetchCredits(personId: Long): List<Pair<Long, PersonWork>>? {
        val credits = tmdbApi.person(personId).combinedCredits ?: return emptyList()
        return (credits.cast + credits.crew)
            .distinctBy { it.id }
            .mapNotNull { media ->
                val id = media.id
                val title = media.title ?: media.name ?: return@mapNotNull null
                id to PersonWork(
                    title = title,
                    mediaType = media.mediaType?.takeIf { it == MOVIE || it == TV } ?: TV,
                    posterPath = media.posterPath,
                    releaseDate = media.releaseDate ?: media.firstAirDate,
                )
            }
    }

    private fun withinPersonWindow(releaseDate: String?, now: Long): Boolean {
        val release = AirTimeFormatter.parseAirdate(releaseDate, clock.zone) ?: return false
        val days = (release - now).toDouble() / DAY_MILLIS
        return days > PERSON_WINDOW_MIN_DAYS && days < PERSON_WINDOW_MAX_DAYS
    }

    private suspend fun checkpoint(key: String): String? = checkpointDao.get(key)

    private suspend fun setCheckpoint(key: String, value: String, now: Long) {
        checkpointDao.put(NotificationCheckpointEntity(key = key, value = value, updatedAt = now))
    }

    private fun decodeIds(raw: String): Set<Long> =
        runCatching { json.decodeFromString<List<Long>>(raw) }.getOrDefault(emptyList()).toSet()

    private fun encodeIds(ids: List<Long>): String = json.encodeToString(ids)

    private fun earliest(current: Long?, candidate: Long): Long =
        current?.let { minOf(it, candidate) } ?: candidate

    private data class PersonWork(
        val title: String,
        val mediaType: String,
        val posterPath: String?,
        val releaseDate: String?,
    )

    private data class SourceResult(
        val drafts: List<NotificationDraft>,
        val failures: Int,
        val nextAirAt: Long?,
    )

    private companion object {
        const val TV = "tv"
        const val MOVIE = "movie"
        const val INSERT_CONFLICT = -1L
        const val MAX_PERSON_WORK_IDS = 200
        const val MAX_NEW_WORKS_PER_PERSON = 3
        const val PERSON_WINDOW_MIN_DAYS = -30.0
        const val PERSON_WINDOW_MAX_DAYS = 90.0
        const val DAY_MILLIS = 24 * 60 * 60 * 1000.0
        const val BACKLOG_INTERVAL_MILLIS = 7 * 24 * 60 * 60 * 1000L
        const val DIGEST_INTERVAL_MILLIS = 7 * 24 * 60 * 60 * 1000L
        const val RETENTION_MILLIS = 120 * 24 * 60 * 60 * 1000L
        const val BACKLOG_CHECKPOINT = "notification.backlog.at"
        const val BADGES_CHECKPOINT = "notification.badges.at"
        const val DIGEST_CHECKPOINT = "notification.digest.at"
    }
}
