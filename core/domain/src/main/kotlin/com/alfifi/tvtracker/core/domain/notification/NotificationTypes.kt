package com.alfifi.tvtracker.core.domain.notification

/** The vocabulary shared by the centre, the Android channels and the deep links. */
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

/** One event family. [defaultEnabled] is applied only while no stored choice exists. */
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

    /** Only a concrete, already released episode can be marked watched. */
    val canMarkWatched: Boolean
        get() = this == SEASON_PREMIERE || this == NEW_EPISODE || this == BACKLOG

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

/** One-tap actions a delivered event can offer; the renderer derives them from the payload. */
enum class NotificationAction { MARK_WATCHED, SNOOZE }

/** Validity of the semantic event, independent of reading and delivery. */
enum class EventStatus { ACTIVE, CANCELLED, REPLACED }

/** This device's delivery ledger; the inbox never changes when delivery fails or waits. */
enum class DeliveryStatus { PENDING, POSTED, DISMISSED, FAILED }

const val DEFAULT_SNOOZE_HOURS = 24L
const val MIN_SCAN_INTERVAL_HOURS = 1
const val MAX_SCAN_INTERVAL_HOURS = 24
const val DEFAULT_SCAN_INTERVAL_HOURS = 6
const val MIN_DAILY_LIMIT = 1
const val MAX_DAILY_LIMIT = 20
const val DEFAULT_DAILY_LIMIT = 8
const val DEFAULT_QUIET_START_MINUTE = 22 * 60
const val DEFAULT_QUIET_END_MINUTE = 8 * 60
const val UNDO_WINDOW_MILLIS = 5_000L
const val RETENTION_DAYS = 120L
