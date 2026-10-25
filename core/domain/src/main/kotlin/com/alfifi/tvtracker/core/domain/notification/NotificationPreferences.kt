package com.alfifi.tvtracker.core.domain.notification

import java.time.Instant
import java.time.ZoneId

/** A local-time window `[start, end)`; equal ends mean "no quiet window". */
data class NotificationQuietHours(
    val enabled: Boolean = true,
    val startMinute: Int = DEFAULT_QUIET_START_MINUTE,
    val endMinute: Int = DEFAULT_QUIET_END_MINUTE,
) {
    fun contains(minuteOfDay: Int): Boolean {
        if (!enabled || startMinute == endMinute) return false
        val minute = minuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)
        return if (startMinute < endMinute) {
            minute in startMinute until endMinute
        } else {
            minute >= startMinute || minute < endMinute
        }
    }

    fun contains(epochMillis: Long, zone: ZoneId): Boolean =
        contains(Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime().toSecondOfDay() / 60)

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}

/**
 * The notification centre's preferences. Kept in DataStore, deliberately outside the backup format:
 * delivery choices are device-local, and an old web backup must not turn on a channel this build
 * has never shown the user.
 */
data class NotificationPreferences(
    val enabled: Boolean = true,
    val kinds: Map<NotificationKind, Boolean> = defaultKindToggles(),
    val quietHours: NotificationQuietHours = NotificationQuietHours(),
    val dailyLimit: Int = DEFAULT_DAILY_LIMIT,
    val scanIntervalHours: Int = DEFAULT_SCAN_INTERVAL_HOURS,
) {
    fun isKindEnabled(kind: NotificationKind): Boolean =
        enabled && (kinds[kind] ?: kind.defaultEnabled)

    fun isQuietAt(epochMillis: Long, zone: ZoneId): Boolean =
        quietHours.contains(epochMillis, zone)

    /** Clamps every value the UI can write, so a corrupt preferences file cannot stop delivery. */
    fun sanitized(): NotificationPreferences = copy(
        kinds = NotificationKind.entries.associateWith { kind ->
            kinds[kind] ?: kind.defaultEnabled
        },
        quietHours = quietHours.copy(
            startMinute = quietHours.startMinute.coerceIn(0, MINUTES_PER_DAY - 1),
            endMinute = quietHours.endMinute.coerceIn(0, MINUTES_PER_DAY - 1),
        ),
        dailyLimit = dailyLimit.coerceIn(MIN_DAILY_LIMIT, MAX_DAILY_LIMIT),
        scanIntervalHours = scanIntervalHours.coerceIn(
            MIN_SCAN_INTERVAL_HOURS,
            MAX_SCAN_INTERVAL_HOURS,
        ),
    )

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}

fun defaultKindToggles(): Map<NotificationKind, Boolean> =
    NotificationKind.entries.associateWith { it.defaultEnabled }

/** The kinds shown as switches, in product order. */
val SETTINGS_KINDS: List<NotificationKind> = listOf(
    NotificationKind.NEW_EPISODE,
    NotificationKind.SEASON_PREMIERE,
    NotificationKind.UPCOMING_EPISODE,
    NotificationKind.SEASON_ANNOUNCED,
    NotificationKind.BACKLOG,
    NotificationKind.FAVORITE_WORK,
    NotificationKind.ACHIEVEMENT,
    NotificationKind.WEEKLY_DIGEST,
)
