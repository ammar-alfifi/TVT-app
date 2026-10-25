package com.alfifi.tvtracker.core.domain.notification

/**
 * The notification centre's vocabulary.
 *
 * A notification is generated once, stored once (the unique [InboxNotification.eventKey] is the
 * idempotency key), and then read from the same row by every surface: the in-app centre, the
 * bottom-bar badge, the system tray and the deep link a tap opens. System delivery is a *delivery*
 * of a row, never a second event.
 */
enum class NotificationCategory(val raw: String) {
    EPISODES("episodes"),
    REMINDERS("reminders"),
    PEOPLE("people"),
    MILESTONES("milestones"),
    SYSTEM("system"),
    ;

    companion object {
        fun fromRaw(raw: String): NotificationCategory =
            entries.firstOrNull { it.raw == raw } ?: SYSTEM
    }
}

/**
 * Event families. [defaultEnabled] is applied when no preference has been stored yet; the weekly
 * digest is opt-in because a notification system should default to silence.
 */
enum class NotificationKind(
    val raw: String,
    val category: NotificationCategory,
    val defaultEnabled: Boolean,
) {
    SEASON_PREMIERE("season_premiere", NotificationCategory.EPISODES, true),
    NEW_EPISODE("new_episode", NotificationCategory.EPISODES, true),
    UPCOMING_EPISODE("upcoming_episode", NotificationCategory.EPISODES, true),
    SEASON_ANNOUNCED("season_announced", NotificationCategory.EPISODES, true),
    BACKLOG("backlog", NotificationCategory.REMINDERS, true),
    WEEKLY_DIGEST("weekly_digest", NotificationCategory.REMINDERS, false),
    FAVORITE_WORK("favorite_work", NotificationCategory.PEOPLE, true),
    ACHIEVEMENT("achievement", NotificationCategory.MILESTONES, true),
    TEST("test", NotificationCategory.SYSTEM, true),
    UNKNOWN("unknown", NotificationCategory.SYSTEM, false),
    ;

    /** True for a row that can be marked watched (it points at one concrete episode). */
    val isEpisodeEvent: Boolean
        get() = this == SEASON_PREMIERE || this == NEW_EPISODE ||
            this == UPCOMING_EPISODE || this == BACKLOG

    companion object {
        fun fromRaw(raw: String): NotificationKind = entries.firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

enum class NotificationPriority(val raw: String, val weight: Int) {
    LOW("low", 0),
    NORMAL("normal", 1),
    HIGH("high", 2),
    ;

    companion object {
        fun fromRaw(raw: String): NotificationPriority =
            entries.firstOrNull { it.raw == raw } ?: NORMAL
    }
}

/** One-tap actions a row can offer. */
enum class NotificationAction { MARK_WATCHED, SNOOZE }

/** The episode a row points at, if any. */
data class EpisodeRef(
    val id: Long,
    val title: String?,
    val season: Int,
    val number: Int,
    val seasonTotal: Int?,
)

/** A persisted inbox row. */
data class InboxNotification(
    val id: Long,
    val eventKey: String,
    val kind: NotificationKind,
    val title: String,
    val body: String,
    val mediaId: Long?,
    val mediaType: String?,
    val posterPath: String?,
    val priority: NotificationPriority,
    val createdAt: Long,
    val readAt: Long?,
    val snoozedUntil: Long?,
    val deliveredAt: Long?,
    val episode: EpisodeRef?,
) {
    val category: NotificationCategory get() = kind.category
    val isRead: Boolean get() = readAt != null

    fun isSnoozed(now: Long): Boolean = snoozedUntil != null && snoozedUntil > now

    val canMarkWatched: Boolean
        get() = kind.isEpisodeEvent && mediaId != null && mediaType == TV && episode != null

    /** Order matters: the system tray and the row actions both render this list as-is. */
    fun actions(): List<NotificationAction> = buildList {
        // A future episode is not watched yet; offering the action would create a false log row.
        if (canMarkWatched && kind != NotificationKind.UPCOMING_EPISODE) {
            add(NotificationAction.MARK_WATCHED)
        }
        if (kind != NotificationKind.ACHIEVEMENT && kind != NotificationKind.TEST) {
            add(NotificationAction.SNOOZE)
        }
    }

    private companion object {
        const val TV = "tv"
    }
}

/** A candidate produced by the engine, before persistence assigns a row id and `createdAt`. */
data class NotificationDraft(
    val eventKey: String,
    val kind: NotificationKind,
    val title: String,
    val body: String,
    val mediaId: Long? = null,
    val mediaType: String? = null,
    val posterPath: String? = null,
    val priority: NotificationPriority = NotificationPriority.NORMAL,
    val episode: EpisodeRef? = null,
)

/** One title the user follows. */
data class NotificationSubscription(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val createdAt: Long,
    val notifyEpisodes: Boolean = true,
    val notifyPremieres: Boolean = true,
    val notifyUpcoming: Boolean = true,
    val primed: Boolean = false,
    val lastSeenSeason: Int? = null,
    val lastSeenEpisode: Int? = null,
    val nextAirAt: Long? = null,
)

/** Where a run's network/data failures show up (a partial run still persists what it found). */
data class NotificationScanSummary(
    val discovered: Int,
    val failed: Int,
    val nextAirAt: Long?,
)

sealed interface NotificationCheckResult {
    data class Success(val posted: Int, val discovered: Int) : NotificationCheckResult
    data object Failed : NotificationCheckResult
}

sealed interface TestNotificationResult {
    data object Posted : TestNotificationResult
    data object NotAllowed : TestNotificationResult
    data object Failed : TestNotificationResult
}

/** How long a snooze hides a row before it comes back by itself. */
const val DEFAULT_SNOOZE_HOURS = 24L

/** The scanner never runs more often than hourly (WorkManager's own floor is 15 minutes). */
const val MIN_SCAN_INTERVAL_HOURS = 1
const val MAX_SCAN_INTERVAL_HOURS = 24
const val DEFAULT_SCAN_INTERVAL_HOURS = 6

const val MIN_DAILY_LIMIT = 1
const val MAX_DAILY_LIMIT = 20
const val DEFAULT_DAILY_LIMIT = 8

/** Default quiet window: 22:00 → 08:00 local time. */
const val DEFAULT_QUIET_START_MINUTE = 22 * 60
const val DEFAULT_QUIET_END_MINUTE = 8 * 60
