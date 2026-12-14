package com.alfifi.tvtracker.core.domain.notification

/**
 * The notification vocabulary, taken from the Trakt app (`tv.trakt.trakt` 3.31.0): one release
 * notification per episode or movie, and one global delivery offset. There is no in-app inbox,
 * no read state, no snooze, no quiet hours and no daily cap — Trakt has none of them.
 */
enum class NotificationKind(val raw: String) {
    EPISODE_RELEASE("episode_release"),
    MOVIE_RELEASE("movie_release"),
    TEST("test"),
    ;

    companion object {
        fun fromRaw(raw: String): NotificationKind =
            entries.firstOrNull { it.raw == raw } ?: EPISODE_RELEASE
    }
}

/** Trakt's "Notification Time": when the release notification reaches the user. */
enum class DeliveryTime(val raw: String, val minutesBefore: Int) {
    ON_RELEASE("on_release", 0),
    BEFORE_30("before_30", 30),
    BEFORE_60("before_60", 60),
    BEFORE_180("before_180", 180),
    ;

    /** The moment this choice delivers the notification for a release at [occurredAt]. */
    fun dueAt(occurredAt: Long): Long = occurredAt - minutesBefore * MILLIS_PER_MINUTE

    companion object {
        fun fromRaw(raw: String): DeliveryTime =
            entries.firstOrNull { it.raw == raw } ?: ON_RELEASE
    }
}

/** Validity of the semantic event; a cancelled release is pulled from the tray. */
enum class EventStatus { ACTIVE, CANCELLED }

/** This device's delivery ledger. */
enum class DeliveryStatus { PENDING, POSTED, FAILED }

const val SCAN_INTERVAL_HOURS = 6
const val EVENT_RETENTION_DAYS = 30L

/**
 * How long a delivery claim lease holds an event for its claiming worker. The single
 * canonical definition: the store's claim gate and the delivery worker's lost-claim
 * retry both derive from it, so the two can never drift apart.
 */
const val NOTIFICATION_CLAIM_LEASE_MILLIS = 5 * 60 * 1000L

private const val MILLIS_PER_MINUTE = 60_000L
