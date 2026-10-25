package com.alfifi.tvtracker.core.data.webimport

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The web stores the dates it shows as `'yyyy-MM-dd'` text — `watched_date_tv_<id>` and
 * `watch_date_<id>` both come from an `input[type=date]` — while the app keeps epoch millis
 * everywhere. One conversion in each direction is what lets the same decision survive the trip.
 *
 * A bare date has no time and no zone of its own, so it is anchored to the device's zone: that is
 * the day the user meant when they picked it. Unreadable text becomes `null` rather than an epoch
 * accident, because a wrong watched-date would move a streak.
 */
internal object WebDates {

    private val ZONE: ZoneId = ZoneId.systemDefault()

    /** `'2025-08-13'` (or an ISO timestamp) → that day's start in millis; null when unreadable. */
    fun parseDay(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.length >= DAY_LENGTH } ?: return null
        return runCatching {
            LocalDate.parse(text.take(DAY_LENGTH)).atStartOfDay(ZONE).toInstant().toEpochMilli()
        }.getOrNull()
    }

    /** Millis → `'2025-08-13'`, the shape the web's date input reads back. */
    fun formatDay(millis: Long?): String? =
        millis?.let { Instant.ofEpochMilli(it).atZone(ZONE).toLocalDate().toString() }

    private const val DAY_LENGTH = 10
}
