package com.alfifi.tvtracker.core.domain.notification

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A local-time window `[start, end)`; equal ends mean "no quiet window". */
data class QuietHours(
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

/** Device-local choices; none of them is part of a restored web payload. */
data class NotificationPreferences(
    val enabled: Boolean = true,
    val kinds: Map<NotificationKind, Boolean> = defaultKindToggles(),
    val quietHours: QuietHours = QuietHours(),
    val dailyLimit: Int = DEFAULT_DAILY_LIMIT,
    val scanIntervalHours: Int = DEFAULT_SCAN_INTERVAL_HOURS,
) {
    fun isKindEnabled(kind: NotificationKind): Boolean =
        enabled && (kinds[kind] ?: kind.defaultEnabled)

    fun isQuietAt(epochMillis: Long, zone: ZoneId): Boolean =
        quietHours.contains(epochMillis, zone)

    /** Clamps every value the UI can write, so a corrupt store cannot stop delivery. */
    fun sanitized(): NotificationPreferences = copy(
        kinds = NotificationKind.entries.associateWith { kinds[it] ?: it.defaultEnabled },
        quietHours = quietHours.copy(
            startMinute = quietHours.startMinute.coerceIn(0, LAST_MINUTE),
            endMinute = quietHours.endMinute.coerceIn(0, LAST_MINUTE),
        ),
        dailyLimit = dailyLimit.coerceIn(MIN_DAILY_LIMIT, MAX_DAILY_LIMIT),
        scanIntervalHours = scanIntervalHours.coerceIn(
            MIN_SCAN_INTERVAL_HOURS,
            MAX_SCAN_INTERVAL_HOURS,
        ),
    )

    private companion object {
        const val LAST_MINUTE = 24 * 60 - 1
    }
}

fun defaultKindToggles(): Map<NotificationKind, Boolean> =
    NotificationKind.entries.associateWith { it.defaultEnabled }

/** The switches shown in settings, in product order. */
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

/** Calendar arithmetic in the device zone: no local day is ever `now + 24h`. */
object NotificationTime {
    fun startOfLocalDay(epochMillis: Long, zone: ZoneId): Long =
        LocalDate.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
            .atStartOfDay(zone).toInstant().toEpochMilli()

    fun startOfLocalWeek(epochMillis: Long, zone: ZoneId): Long =
        LocalDate.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
            .with(java.time.DayOfWeek.MONDAY)
            .atStartOfDay(zone).toInstant().toEpochMilli()

    fun weekKey(epochMillis: Long, zone: ZoneId): String =
        LocalDate.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
            .with(java.time.DayOfWeek.MONDAY).toString()

    /** Next moment delivery may resume, or null when quiet hours are off. */
    fun nextDeliverySlot(preferences: NotificationPreferences, now: Long, zone: ZoneId): Long? {
        val quiet = preferences.quietHours
        if (!quiet.enabled || quiet.startMinute == quiet.endMinute) return null
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val today = local.toLocalDate()
        val endToday = today.atStartOfDay(zone).plusMinutes(quiet.endMinute.toLong())
        val nextDay = today.plusDays(1).atStartOfDay(zone).plusMinutes(quiet.endMinute.toLong())
        val minute = local.toLocalTime().toSecondOfDay() / 60
        val resumesToday = when {
            quiet.startMinute < quiet.endMinute -> endToday.toInstant().toEpochMilli() > now
            else -> minute < quiet.endMinute && endToday.toInstant().toEpochMilli() > now
        }
        return (if (resumesToday) endToday else nextDay).toInstant().toEpochMilli()
    }

    fun startOfNextLocalDay(epochMillis: Long, zone: ZoneId): Long =
        LocalDate.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
            .plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
