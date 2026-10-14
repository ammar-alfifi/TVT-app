package com.alfifi.tvtracker.core.domain.model

/** Android delivery channel of a notification (see `NotificationChannels`). */
enum class NotificationChannel(val id: String) {
    EPISODES("tvt_episodes"),
    RECOMMENDATIONS("tvt_recommendations"),
    TRENDING("tvt_trending"),
}

/**
 * The event kinds of the web engine (`js/notifications.js`) — the eight of the plan plus the daily
 * discovery and the passive-watched scan. [channel] decides which Android channel is used.
 */
enum class NotificationType(val raw: String, val channel: NotificationChannel) {
    NEW_SEASON("new_season", NotificationChannel.EPISODES),
    NEW_EPISODES("new_episodes", NotificationChannel.EPISODES),
    SEASON_COMPLETE("season_complete", NotificationChannel.EPISODES),
    COUNTDOWN("countdown", NotificationChannel.EPISODES),
    PASSIVE_WATCHED("passive_watched", NotificationChannel.EPISODES),
    FAVORITE_PEOPLE("favorite_people", NotificationChannel.RECOMMENDATIONS),
    RECOMMENDATION("recommendation", NotificationChannel.RECOMMENDATIONS),
    DAILY_DISCOVERY("daily_discovery", NotificationChannel.RECOMMENDATIONS),
    TRENDING("trending", NotificationChannel.TRENDING),

    /**
     * Only produced when reading a row whose type this build does not know (e.g. a future type
     * restored from a web backup): the entry stays visible instead of being dropped.
     */
    UNKNOWN("unknown", NotificationChannel.RECOMMENDATIONS),
    ;

    companion object {
        fun fromRaw(raw: String): NotificationType? = entries.firstOrNull { it.raw == raw }
    }
}

enum class NotificationPriority(val raw: String) {
    LOW("low"),
    NORMAL("normal"),
    HIGH("high"),
}

/** A persisted history row — the web's `notification_history` entry. */
data class AppNotification(
    val id: Long,
    val dedupKey: String,
    val type: NotificationType,
    val title: String,
    val body: String,
    val mediaId: Long?,
    val mediaType: String?,
    val posterPath: String?,
    val priority: NotificationPriority,
    val receivedAt: Long,
    val isRead: Boolean,
) {
    val channel: NotificationChannel get() = type.channel
}

/**
 * What the engine decided to emit, before persistence. The web builds the same object and then
 * refuses it if the `id` is already in the history — here [dedupKey] carries that identity.
 */
data class NotificationCandidate(
    val dedupKey: String,
    val type: NotificationType,
    val title: String,
    val body: String,
    val mediaId: Long?,
    val mediaType: String?,
    val posterPath: String?,
    val priority: NotificationPriority = NotificationPriority.NORMAL,
)

/** The web's `notification_settings` — kept in DataStore, outside the sync payload. */
data class NotificationSettings(
    val enabled: Boolean = true,
    val types: Map<NotificationType, Boolean> = defaultNotificationToggles(),
    val checkIntervalHours: Int = DEFAULT_CHECK_INTERVAL_HOURS,
    val passiveCheckHours: Int = DEFAULT_PASSIVE_CHECK_HOURS,
) {
    /** Whether [type] should be delivered right now (master switch + per-type switch). */
    fun isEnabled(type: NotificationType): Boolean = enabled && (types[type] ?: true)
}

/** Subscription state of one title (drives the details-screen bell and the season checks). */
data class NotificationSubscription(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val lastKnownSeason: Int?,
    val lastKnownEpisode: String?,
    val lastAnnouncedSeason: Int?,
    val notifyNewSeason: Boolean = true,
    val notifyNewEpisodes: Boolean = true,
    val createdAt: Long,
) {
    /**
     * A subscription is *primed* once the checker has seen the show at least once. Until then it
     * only records a baseline, so subscribing never announces episodes that already aired.
     */
    val isPrimed: Boolean get() = lastKnownSeason != null
}

/** One season of a show, as the checker sees it. */
data class SeasonSnapshot(
    val seasonNumber: Int,
    val airDate: String?,
    val episodeCount: Int,
)

/** An aired/aired-soon episode, as the checker sees it. */
data class EpisodeSnapshot(
    val season: Int,
    val number: Int,
    val airDate: String?,
)

/** A show payload flattened out of the network DTO so the rules stay pure. */
data class ShowSnapshot(
    val title: String = "",
    val posterPath: String? = null,
    val numberOfSeasons: Int?,
    val status: String?,
    val seasons: List<SeasonSnapshot> = emptyList(),
    val lastEpisode: EpisodeSnapshot? = null,
    val nextEpisode: EpisodeSnapshot? = null,
)

/** A list item flattened for the discovery rules. */
data class DiscoverSnapshot(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val popularity: Double = 0.0,
    val voteCount: Int = 0,
    val releaseDate: String? = null,
)

/** Everything the subscription rule needs for one show. */
data class SubscriptionCheck(
    val subscription: NotificationSubscription,
    val show: ShowSnapshot,
)

fun defaultNotificationToggles(): Map<NotificationType, Boolean> =
    NotificationType.entries.associateWith { true }

const val DEFAULT_CHECK_INTERVAL_HOURS = 6
const val DEFAULT_PASSIVE_CHECK_HOURS = 4
const val MIN_CHECK_INTERVAL_HOURS = 1
const val MAX_CHECK_INTERVAL_HOURS = 24
