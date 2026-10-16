package com.alfifi.tvtracker.core.domain.model

/** Android delivery channel of a notification (see `NotificationChannels`). */
enum class NotificationChannel(val id: String) {
    /** Service events that may make a sound (new season/episode/countdown). */
    EPISODES("tvt_episodes"),

    /** Silent events: people, completions, backlog, badges and the weekly digest. */
    QUIET("tvt_quiet"),
}

/**
 * The event kinds of the personal notification system (MODIFICATIONS §7). Every type must answer
 * "did something happen in *your* world?" — the marketing trio (trending/recommendation/daily
 * discovery) and the passive-watched guess were removed and live in the browse tab instead.
 * [channel] decides which Android channel is used.
 */
enum class NotificationType(val raw: String, val channel: NotificationChannel) {
    NEW_SEASON("new_season", NotificationChannel.EPISODES),
    NEW_EPISODES("new_episodes", NotificationChannel.EPISODES),
    SEASON_COMPLETE("season_complete", NotificationChannel.QUIET),
    COUNTDOWN("countdown", NotificationChannel.EPISODES),
    FAVORITE_PEOPLE("favorite_people", NotificationChannel.QUIET),

    /** "You have N unwatched episodes" — opt-in, at most weekly. */
    BACKLOG_REMINDER("backlog_reminder", NotificationChannel.QUIET),

    /** Badge/level achievements — silent. */
    BADGE_LEVEL("badge_level", NotificationChannel.QUIET),

    /** The optional weekly summary — off by default, enabled by hand (the good default is silence). */
    WEEKLY_DIGEST("weekly_digest", NotificationChannel.QUIET),

    /**
     * Only produced when reading a row whose type this build does not know (e.g. a future type
     * restored from a web backup): the entry stays visible instead of being dropped.
     */
    UNKNOWN("unknown", NotificationChannel.QUIET),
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

/** A one-tap action a log row can offer (MODIFICATIONS §7.4). */
enum class NotificationAction(val raw: String) {
    /** "علّم كمشاهد" — sets the title's watched flag and dismisses the row. */
    MARK_WATCHED("mark_watched"),

    /** "ذكّرني لاحقًا" — hides the row and brings it back after [SNOOZE_HOURS]. */
    REMIND_LATER("remind_later"),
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
    /** When set in the future the row is snoozed and hidden from the log (MODIFICATIONS §7.4). */
    val snoozedUntil: Long? = null,
) {
    val channel: NotificationChannel get() = type.channel

    /** True while the row is snoozed and must stay out of the log. */
    fun isSnoozed(now: Long): Boolean = snoozedUntil != null && snoozedUntil > now
}

/**
 * The actions a row offers, by type. "Mark watched" only makes sense for episode/season-ish events;
 * the badge and digest rows are purely informational, so they offer nothing.
 */
fun AppNotification.availableActions(): List<NotificationAction> = when (type) {
    NotificationType.NEW_SEASON,
    NotificationType.NEW_EPISODES,
    NotificationType.COUNTDOWN,
    NotificationType.BACKLOG_REMINDER,
    -> listOf(NotificationAction.MARK_WATCHED, NotificationAction.REMIND_LATER)

    NotificationType.SEASON_COMPLETE,
    NotificationType.FAVORITE_PEOPLE,
    -> listOf(NotificationAction.REMIND_LATER)

    NotificationType.BADGE_LEVEL,
    NotificationType.WEEKLY_DIGEST,
    NotificationType.UNKNOWN,
    -> emptyList()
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
    /** News polls run once a day (episodes are scheduled locally at air time). */
    val checkIntervalHours: Int = DEFAULT_CHECK_INTERVAL_HOURS,
    /** Quiet hours [start, end) in local time — nothing is delivered inside them. */
    val quietHoursStart: Int = DEFAULT_QUIET_HOURS_START,
    val quietHoursEnd: Int = DEFAULT_QUIET_HOURS_END,
    /** Maximum service notifications per day. */
    val dailyCap: Int = DEFAULT_DAILY_CAP,
    /** The weekly summary is opt-in; the digest type only fires when this is on. */
    val weeklyDigestEnabled: Boolean = false,
) {
    /** Whether [type] should be delivered right now (master switch + per-type switch). */
    fun isEnabled(type: NotificationType): Boolean {
        if (!enabled) return false
        if (type == NotificationType.WEEKLY_DIGEST) return weeklyDigestEnabled
        return types[type] ?: true
    }

    /** True when [hour] (local 0–23) falls inside the quiet window. */
    fun isQuietHour(hour: Int): Boolean = if (quietHoursStart <= quietHoursEnd) {
        hour in quietHoursStart until quietHoursEnd
    } else {
        hour >= quietHoursStart || hour < quietHoursEnd
    }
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
    NotificationType.entries.associateWith { it != NotificationType.WEEKLY_DIGEST }

/** How long "ذكّرني لاحقًا" hides a row before it comes back (MODIFICATIONS §7.4). */
const val SNOOZE_HOURS = 12

/** One news poll per day (MODIFICATIONS §7.3). */
const val DEFAULT_CHECK_INTERVAL_HOURS = 24
const val MIN_CHECK_INTERVAL_HOURS = 1
const val MAX_CHECK_INTERVAL_HOURS = 24
const val DEFAULT_QUIET_HOURS_START = 22
const val DEFAULT_QUIET_HOURS_END = 8
const val DEFAULT_DAILY_CAP = 5
