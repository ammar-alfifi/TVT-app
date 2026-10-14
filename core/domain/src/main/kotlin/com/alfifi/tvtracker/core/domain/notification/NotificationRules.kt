package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.model.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationCandidate
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.SubscriptionCheck
import java.time.ZoneId
import kotlin.math.floor

/**
 * The decision half of the notification engine — a faithful, side-effect-free port of the web's
 * `NotificationManager` checks.
 *
 * Everything the web reads from `localStorage` is passed in explicitly ([SubscriptionCheck],
 * `lastStatus`, [now], [zone]) and everything it writes back is returned ([SubscriptionOutcome]),
 * so the whole engine is unit-testable with a fixed clock and no network.
 */
@Suppress("TooManyFunctions") // the engine's rulebook: one small predicate per criterion.
object NotificationRules {

    /** The web's countdown buckets, ascending (it reverses them and takes the first match). */
    val COUNTDOWN_BUCKETS_HOURS: List<Int> = listOf(1, 6, 12, 24, 48, 72)

    /** `hasRecentNotificationForMedia` windows of the web. */
    const val TRENDING_COOLDOWN_HOURS: Long = 72
    const val RECOMMENDATION_COOLDOWN_HOURS: Long = 24 * 7

    /** A person's work counts as "new" inside this window (the web's `-30 < diffDays < 90`). */
    const val PERSON_WORK_MIN_DAYS: Double = -30.0
    const val PERSON_WORK_MAX_DAYS: Double = 90.0

    /** The web trims `last_checked_work_ids` to the last 100 entries. */
    const val MAX_PERSON_WORK_IDS: Int = 100

    /** At most two passive-watched alerts per day (the web's daily counter). */
    const val MAX_PASSIVE_PER_DAY: Int = 2

    /** Trending candidates must beat this popularity (the web's `popularity > 10`). */
    const val MIN_TRENDING_POPULARITY: Double = 10.0

    private const val HOURS_PER_DAY = 24
    private const val MILLIS_PER_HOUR = 3_600_000.0
    private const val DAYS_UP_TO_TEN = 10

    /**
     * The bucket a countdown falls into: the smallest threshold it is still below. `null` when the
     * episode is more than 72 hours away (nothing to announce yet).
     */
    fun countdownBucket(diffHours: Double): Int? = COUNTDOWN_BUCKETS_HOURS.firstOrNull { diffHours < it }

    /** Arabic "time left" label, ported from the web's inline pluralisation. */
    fun timeLeftLabel(diffHours: Double): String {
        val days = floor(diffHours / HOURS_PER_DAY).toInt()
        val hours = floor(diffHours % HOURS_PER_DAY).toInt()
        return when {
            days > 0 && hours > 0 -> "${dayLabel(days)} و ${hourLabel(hours)}"
            days > 0 -> dayLabel(days)
            hours > 1 -> hourLabel(hours)
            hours == 1 -> "ساعة واحدة"
            else -> "أقل من ساعة"
        }
    }

    /** The web's `isComplete`: the aired episode is the last one of its season. */
    fun isSeasonComplete(episodeNumber: Int, seasonEpisodeCount: Int?): Boolean =
        seasonEpisodeCount != null && episodeNumber == seasonEpisodeCount

    /** Episode identity as the web stores it (`S2E3`). */
    fun episodeCode(season: Int, episode: Int): String = "S${season}E$episode"

    /** TMDB status → Arabic label (the web's `statusMap`). */
    fun statusLabel(status: String): String = when (status) {
        "Ended" -> "انتهى عرضه 🏁"
        "Canceled" -> "تم إلغاؤه 🚫"
        "Returning Series" -> "سيعود بموسم جديد 🔄"
        "In Production" -> "قيد الإنتاج 🏗️"
        "Post Production" -> "في مرحلة الانتاج النهائي 🎬"
        else -> status
    }

    /**
     * Template choice. The web picks at random to keep the copy fresh; here the pick is derived
     * from the dedup key so the same event always produces the same wording — same variety across
     * events, but deterministic (and therefore testable).
     */
    fun pickTemplate(templates: List<String>, seed: String): String =
        templates[Math.floorMod(seed.hashCode(), templates.size)]

    /** The web's `parseHighRatedItems` threshold: 4 on a five-star scale, 8 on a ten-star one. */
    fun isHighRating(rating: Double, scale: Double): Boolean =
        rating >= if (scale < TEN_STAR_SCALE) HIGH_RATING_FIVE_STAR else HIGH_RATING_TEN_STAR

    /** Whether a work's release date falls in the person-notification window. */
    fun isWithinPersonWindow(diffDays: Double): Boolean =
        diffDays > PERSON_WORK_MIN_DAYS && diffDays < PERSON_WORK_MAX_DAYS

    /** Deterministic daily-discovery pick (the web picks a random item of the first ten). */
    fun pickDiscoveryIndex(size: Int, seed: String): Int =
        Math.floorMod(seed.hashCode(), size.coerceIn(1, 10))

    /**
     * The whole `processSub()` body as one pure call: what to notify about a subscribed show, and
     * the subscription state to write back.
     */
    fun evaluateSubscription(
        check: SubscriptionCheck,
        now: Long,
        zone: ZoneId,
        lastStatus: String? = null,
    ): SubscriptionOutcome {
        if (!check.subscription.isPrimed) return prime(check)

        val candidates = mutableListOf<NotificationCandidate>()

        val season = seasonStep(check, now, zone)
        candidates += season.candidates

        val episode = episodeStep(check, zone, seasonNotified = season.candidates.isNotEmpty())
        candidates += episode.candidates

        statusStep(check, lastStatus)?.let { candidates += it }
        countdownStep(check, now, zone)?.let { candidates += it }

        return SubscriptionOutcome(
            candidates = candidates,
            subscription = check.subscription.copy(
                lastKnownSeason = season.lastKnownSeason,
                lastAnnouncedSeason = season.lastAnnouncedSeason,
                lastKnownEpisode = episode.lastKnownEpisode,
            ),
            status = check.show.status,
        )
    }

    /** First sight of a show: record the baseline without announcing anything. */
    private fun prime(check: SubscriptionCheck): SubscriptionOutcome {
        val subscription = check.subscription
        val seasons = check.show.numberOfSeasons ?: subscription.lastKnownSeason
        return SubscriptionOutcome(
            candidates = emptyList(),
            subscription = subscription.copy(
                lastKnownSeason = seasons,
                lastAnnouncedSeason = seasons,
                lastKnownEpisode = check.show.lastEpisode?.let { episodeCode(it.season, it.number) },
            ),
            status = check.show.status,
        )
    }

    /** New-season announcements/releases (the web's block 1). */
    private fun seasonStep(check: SubscriptionCheck, now: Long, zone: ZoneId): SeasonStep {
        val subscription = check.subscription
        val knownSeason = subscription.lastKnownSeason ?: FIRST_SEASON
        val totalSeasons = check.show.numberOfSeasons ?: knownSeason
        if (totalSeasons <= knownSeason) {
            return SeasonStep(emptyList(), subscription.lastKnownSeason, subscription.lastAnnouncedSeason)
        }

        val candidates = mutableListOf<NotificationCandidate>()
        var announced = subscription.lastAnnouncedSeason ?: knownSeason
        // Only a *released* season advances the baseline: an announcement must be re-checked until
        // it actually airs, exactly like the web's separate `last_announced_season`.
        var released = knownSeason

        for (seasonNumber in (knownSeason + 1)..totalSeasons) {
            val season = check.show.seasons.firstOrNull { it.seasonNumber == seasonNumber } ?: continue
            val airDate = season.airDate
            if (airDate.isNullOrBlank()) {
                candidates += EpisodeNotificationBodies.releasedSeason(subscription, seasonNumber)
                released = seasonNumber
            } else if (AirTimeFormatter.parseLocalDate(airDate)
                    ?.isAfter(AirTimeFormatter.localDate(now, zone)) == true
            ) {
                if (seasonNumber > announced) {
                    candidates += EpisodeNotificationBodies.announcedSeason(subscription, seasonNumber, airDate)
                    announced = seasonNumber
                }
            } else {
                candidates += EpisodeNotificationBodies.releasedSeason(subscription, seasonNumber)
                released = seasonNumber
            }
        }

        return SeasonStep(candidates, released, announced)
    }

    /** New-episode / season-complete detection (the web's block 2). */
    private fun episodeStep(
        check: SubscriptionCheck,
        zone: ZoneId,
        seasonNotified: Boolean,
    ): EpisodeStep {
        val subscription = check.subscription
        val last = check.show.lastEpisode
        val code = last?.let { episodeCode(it.season, it.number) }
        val known = subscription.lastKnownEpisode
        val skip = last == null || code == null || code == known || !subscription.notifyNewEpisodes
        return if (skip) {
            EpisodeStep(emptyList(), known)
        } else {
            EpisodeStep(
                candidates = episodeCandidates(check, last, zone, seasonNotified),
                lastKnownEpisode = code ?: known,
            )
        }
    }

    /** The episode/completion alert for a newly seen episode. */
    private fun episodeCandidates(
        check: SubscriptionCheck,
        last: EpisodeSnapshot,
        zone: ZoneId,
        seasonNotified: Boolean,
    ): List<NotificationCandidate> {
        // The web suppresses the episode alert when the same run already announced the season.
        if (seasonNotified) return emptyList()

        val suffix = AirTimeFormatter.suffix(AirTimeFormatter.parseAirdate(last.airDate, zone))
        val seasonEpisodeCount = check.show.seasons
            .firstOrNull { it.seasonNumber == last.season }
            ?.episodeCount
        return if (isSeasonComplete(last.number, seasonEpisodeCount)) {
            listOf(EpisodeNotificationBodies.seasonComplete(check.subscription, last.season, suffix))
        } else {
            listOf(
                EpisodeNotificationBodies.newEpisode(
                    subscription = check.subscription,
                    seasonNumber = last.season,
                    episodeNumber = last.number,
                    airingSuffix = suffix,
                ),
            )
        }
    }

    /** Status transitions (`last_status_{id}` bookkeeping of the web). */
    private fun statusStep(
        check: SubscriptionCheck,
        lastStatus: String?,
    ): NotificationCandidate? {
        val status = check.show.status
        if (status.isNullOrBlank() || lastStatus.isNullOrBlank() || lastStatus == status) return null
        return EpisodeNotificationBodies.statusChange(check.subscription, status)
    }

    /** "About to air" countdowns, one per bucket. */
    private fun countdownStep(check: SubscriptionCheck, now: Long, zone: ZoneId): NotificationCandidate? =
        nextEpisodeTiming(check, now, zone)?.let { (episode, airMillis, diffHours) ->
            countdownBucket(diffHours)?.let { bucket ->
                EpisodeNotificationBodies.countdown(
                    subscription = check.subscription,
                    episode = episode,
                    bucketHours = bucket,
                    timeLeft = timeLeftLabel(diffHours),
                    airingSuffix = AirTimeFormatter.suffix(airMillis),
                )
            }
        }

    /** Next episode plus its air time and how far away it is, or `null` when there is none. */
    private fun nextEpisodeTiming(
        check: SubscriptionCheck,
        now: Long,
        zone: ZoneId,
    ): Triple<EpisodeSnapshot, Long, Double>? = check.show.nextEpisode?.let { episode ->
        AirTimeFormatter.parseAirdate(episode.airDate, zone)?.let { airMillis ->
            val diffHours = (airMillis - now) / MILLIS_PER_HOUR
            if (diffHours > 0) Triple(episode, airMillis, diffHours) else null
        }
    }

    private fun dayLabel(days: Int): String = when {
        days == 1 -> "يوم واحد"
        days == 2 -> "يومين"
        days <= DAYS_UP_TO_TEN -> "$days أيام"
        else -> "$days يوم"
    }

    private fun hourLabel(hours: Int): String = when {
        hours == 1 -> "ساعة"
        hours <= DAYS_UP_TO_TEN -> "$hours ساعات"
        else -> "$hours ساعة"
    }

    private const val FIRST_SEASON = 1
    private const val HIGH_RATING_FIVE_STAR = 4.0
    private const val HIGH_RATING_TEN_STAR = 8.0

    /** Scales below this are the five-star kind (`personalRatingScale = 5`). */
    private const val TEN_STAR_SCALE = 6.0
}

/** New-season step result: candidates plus the state to persist. */
private data class SeasonStep(
    val candidates: List<NotificationCandidate>,
    val lastKnownSeason: Int?,
    val lastAnnouncedSeason: Int?,
)

/** Episode step result: candidates plus the new `last_known_episode` code. */
private data class EpisodeStep(
    val candidates: List<NotificationCandidate>,
    val lastKnownEpisode: String?,
)

/** Everything one subscription check produced. */
data class SubscriptionOutcome(
    val candidates: List<NotificationCandidate>,
    /** Subscription with `lastKnownSeason` / `lastKnownEpisode` / `lastAnnouncedSeason` updated. */
    val subscription: NotificationSubscription,
    /** TMDB status to remember for the next run. */
    val status: String?,
)
