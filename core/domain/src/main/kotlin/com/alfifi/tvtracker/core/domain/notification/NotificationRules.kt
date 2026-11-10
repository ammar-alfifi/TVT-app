package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import java.time.ZoneId

/** One season of a show, as the checker sees it. */
data class SeasonSnapshot(
    val number: Int,
    val airDate: String?,
    val episodeCount: Int,
)

/** One aired or upcoming episode. */
data class EpisodeSnapshot(
    val id: Long,
    val title: String?,
    val season: Int,
    val number: Int,
    val airDate: String?,
)

/** Everything a subscription check needs about one show. */
data class ShowSnapshot(
    val title: String,
    val posterPath: String?,
    val seasonCount: Int?,
    val seasons: List<SeasonSnapshot>,
    val lastAired: EpisodeSnapshot?,
    val next: EpisodeSnapshot?,
)

data class ShowEvaluation(
    val drafts: List<NotificationDraft>,
    val subscription: NotificationSubscription,
)

/**
 * Pure subscription rules. The engine supplies the show snapshot; this object decides whether
 * anything new happened and what state the subscription should carry into the next scan.
 *
 * The core invariant: a subscription starts **unprimed**, so the first successful check records a
 * baseline instead of announcing the episode that aired before the user pressed the bell.
 */
object NotificationRules {

    /** "Upcoming" is one notification in this window, not a countdown per polling run. */
    const val UPCOMING_WINDOW_MILLIS: Long = 24 * 60 * 60 * 1000L

    /** Inside this window an upcoming episode is high priority. */
    const val HIGH_PRIORITY_WINDOW_MILLIS: Long = 6 * 60 * 60 * 1000L

    fun episodeCode(season: Int, episode: Int): String = "S${season}E$episode"

    /**
     * Drops the drafts for episodes the user already marked watched, and moves the baseline past
     * them.
     *
     * The evaluate pass only knows air dates: an episode can air and be watched before the scan
     * that would announce it. Announcing it then is noise, and leaving the baseline behind it
     * repeats the noise on every following scan.
     */
    fun skipWatched(
        evaluation: ShowEvaluation,
        watched: Collection<Pair<Int, Int>>,
    ): ShowEvaluation {
        if (watched.isEmpty()) return evaluation
        val codes = watched.toHashSet()
        val highest = watched.maxWithOrNull(compareBy({ it.first }, { it.second }))
        val advanced = highest != null && isAfter(
            season = highest.first,
            episode = highest.second,
            lastSeason = evaluation.subscription.lastSeenSeason,
            lastEpisode = evaluation.subscription.lastSeenEpisode,
        )
        return ShowEvaluation(
            drafts = evaluation.drafts.filterNot { draft ->
                draft.episode?.let { (it.season to it.number) in codes } == true
            },
            subscription = if (advanced) {
                evaluation.subscription.copy(
                    lastSeenSeason = highest.first,
                    lastSeenEpisode = highest.second,
                )
            } else {
                evaluation.subscription
            },
        )
    }

    fun isAfter(
        season: Int,
        episode: Int,
        lastSeason: Int?,
        lastEpisode: Int?,
    ): Boolean {
        if (lastSeason == null || lastEpisode == null) return true
        return season > lastSeason || (season == lastSeason && episode > lastEpisode)
    }

    @Suppress("CyclomaticComplexMethod") // one readable pass over one show's state machine.
    fun evaluateShow(
        subscription: NotificationSubscription,
        show: ShowSnapshot,
        now: Long,
        zone: ZoneId,
        text: NotificationText,
    ): ShowEvaluation {
        val nextAirAt = show.next?.airDate
            ?.let { AirTimeFormatter.parseAirdate(it, zone) }
            ?.takeIf { it > now }
        val lastAired = show.lastAired?.takeIf { episode ->
            AirTimeFormatter.parseAirdate(episode.airDate, zone)?.let { it <= now } ?: true
        }
        val base = subscription.copy(
            title = show.title.ifBlank { subscription.title },
            posterPath = show.posterPath ?: subscription.posterPath,
            nextAirAt = nextAirAt,
        )

        if (!subscription.primed) {
            return ShowEvaluation(
                drafts = emptyList(),
                subscription = base.copy(
                    primed = true,
                    lastSeenSeason = lastAired?.season ?: subscription.lastSeenSeason,
                    lastSeenEpisode = lastAired?.number ?: subscription.lastSeenEpisode,
                ),
            )
        }

        val drafts = mutableListOf<NotificationDraft>()
        val advanced = lastAired != null && isAfter(
            season = lastAired.season,
            episode = lastAired.number,
            lastSeason = subscription.lastSeenSeason,
            lastEpisode = subscription.lastSeenEpisode,
        )
        if (advanced && lastAired != null) {
            episodeDraft(subscription, show, lastAired, text)?.let(drafts::add)
        }

        if (subscription.notifyPremieres && show.next == null) {
            announcedSeasonDraft(subscription, show, now, zone, text)?.let(drafts::add)
        }

        if (shouldNotifyUpcoming(subscription, show, nextAirAt, now)) {
            drafts += upcomingDraft(
                subscription = subscription,
                show = show,
                episode = requireNotNull(show.next),
                airAt = requireNotNull(nextAirAt),
                now = now,
                text = text,
            )
        }

        val nextSeenSeason =
            if (advanced && lastAired != null) lastAired.season else subscription.lastSeenSeason
        val nextSeenEpisode =
            if (advanced && lastAired != null) lastAired.number else subscription.lastSeenEpisode
        return ShowEvaluation(
            drafts = drafts,
            subscription = base.copy(
                primed = true,
                // Never regress: TMDB occasionally reorders its last-aired payload.
                lastSeenSeason = nextSeenSeason,
                lastSeenEpisode = nextSeenEpisode,
            ),
        )
    }

    private fun shouldNotifyUpcoming(
        subscription: NotificationSubscription,
        show: ShowSnapshot,
        nextAirAt: Long?,
        now: Long,
    ): Boolean = subscription.notifyUpcoming &&
        show.next != null &&
        nextAirAt != null &&
        nextAirAt - now <= UPCOMING_WINDOW_MILLIS

    private fun episodeDraft(
        subscription: NotificationSubscription,
        show: ShowSnapshot,
        episode: EpisodeSnapshot,
        text: NotificationText,
    ): NotificationDraft? {
        val seasonPremiere = episode.number == 1 &&
            (subscription.lastSeenSeason == null || episode.season > subscription.lastSeenSeason)
        if (!subscription.notifyEpisodes && !(seasonPremiere && subscription.notifyPremieres)) {
            return null
        }
        val kind = if (seasonPremiere && subscription.notifyPremieres) {
            NotificationKind.SEASON_PREMIERE
        } else {
            NotificationKind.NEW_EPISODE
        }
        val seasonTotal = show.seasons.firstOrNull { it.number == episode.season }?.episodeCount
        return NotificationDraft(
            eventKey = "episode_${subscription.mediaId}_${episodeCode(episode.season, episode.number)}",
            kind = kind,
            title = text.title(kind),
            body = text.episode(
                showTitle = show.title.ifBlank { subscription.title },
                season = episode.season,
                episode = episode.number,
                seasonPremiere = seasonPremiere,
            ),
            mediaId = subscription.mediaId,
            mediaType = subscription.mediaType,
            posterPath = show.posterPath ?: subscription.posterPath,
            priority = if (seasonPremiere) NotificationPriority.HIGH else NotificationPriority.NORMAL,
            episode = EpisodeRef(
                id = episode.id,
                title = episode.title,
                season = episode.season,
                number = episode.number,
                seasonTotal = seasonTotal,
            ),
        )
    }

    private fun announcedSeasonDraft(
        subscription: NotificationSubscription,
        show: ShowSnapshot,
        now: Long,
        zone: ZoneId,
        text: NotificationText,
    ): NotificationDraft? {
        val lastSeen = subscription.lastSeenSeason ?: 0
        val season = show.seasons
            .asSequence()
            .filter { it.number > lastSeen }
            .mapNotNull { snapshot ->
                val airAt = AirTimeFormatter.parseAirdate(snapshot.airDate, zone)
                if (airAt != null && airAt > now) snapshot to airAt else null
            }
            .maxByOrNull { it.first.number }
            ?: return null
        return NotificationDraft(
            eventKey = "season_announced_${subscription.mediaId}_${season.first.number}",
            kind = NotificationKind.SEASON_ANNOUNCED,
            title = text.title(NotificationKind.SEASON_ANNOUNCED),
            body = text.announcedSeason(
                showTitle = show.title.ifBlank { subscription.title },
                season = season.first.number,
                airAt = season.second,
            ),
            mediaId = subscription.mediaId,
            mediaType = subscription.mediaType,
            posterPath = show.posterPath ?: subscription.posterPath,
            priority = NotificationPriority.LOW,
        )
    }

    private fun upcomingDraft(
        subscription: NotificationSubscription,
        show: ShowSnapshot,
        episode: EpisodeSnapshot,
        airAt: Long,
        now: Long,
        text: NotificationText,
    ): NotificationDraft = NotificationDraft(
        eventKey = "upcoming_${subscription.mediaId}_${episodeCode(episode.season, episode.number)}",
        kind = NotificationKind.UPCOMING_EPISODE,
        title = text.title(NotificationKind.UPCOMING_EPISODE),
        body = text.upcomingEpisode(
            showTitle = show.title.ifBlank { subscription.title },
            season = episode.season,
            episode = episode.number,
            airAt = airAt,
        ),
        mediaId = subscription.mediaId,
        mediaType = subscription.mediaType,
        posterPath = show.posterPath ?: subscription.posterPath,
        priority = if (airAt - now <= HIGH_PRIORITY_WINDOW_MILLIS) {
            NotificationPriority.HIGH
        } else {
            NotificationPriority.NORMAL
        },
        episode = EpisodeRef(
            id = episode.id,
            title = episode.title,
            season = episode.season,
            number = episode.number,
            seasonTotal = show.seasons.firstOrNull { it.number == episode.season }?.episodeCount,
        ),
    )
}
