package com.alfifi.tvtracker.core.data.webimport

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The web stores the dates it shows as `'yyyy-MM-dd'` text — `watched_date_tv_<id>` and
 * `watch_date_<id>` both come from an `input[type=date]` — while the app keeps epoch millis
 * everywhere. One conversion in each direction is what lets the same decision survive the trip.
 *
 * A bare date has no time and no zone of its own, so it is anchored to the device's zone at local
 * noon — the same convention every other date-only path in the app uses (`WatchDateDialog`,
 * `WatchLogScreen`). Noon survives a zone change and DST: a midnight anchor moved west lands on the
 * previous calendar day, which would shift the user's streak and be written back on the next export.
 * Unreadable text becomes `null` rather than an epoch accident, because a wrong watched-date would
 * move a streak.
 */
internal object WebDates {

    /** Read at call time: a device that changes zone must not keep the old one for the process. */
    private fun zone(): ZoneId = ZoneId.systemDefault()

    /** `'2025-08-13'` (or an ISO timestamp) → that day at local noon; null when unreadable. */
    fun parseDay(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.length >= DAY_LENGTH } ?: return null
        return runCatching {
            LocalDate.parse(text.take(DAY_LENGTH))
                .atTime(NOON_HOUR, 0)
                .atZone(zone())
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    /**
     * A web timestamp that carries a time (`subscribed_at` is a full ISO instant) → exact millis.
     * [parseDay] would throw the time away and anchor the date to midnight, which shifts the web's
     * value by the device's zone offset on the next upload. Date-only text still falls back to
     * [parseDay] so the two date inputs keep their meaning.
     */
    fun parseInstant(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrElse { parseDay(text) }
    }

    /** Millis → `'2025-08-13'`, the shape the web's date input reads back. */
    fun formatDay(millis: Long?): String? =
        millis?.let { Instant.ofEpochMilli(it).atZone(zone()).toLocalDate().toString() }

    private const val DAY_LENGTH = 10
    private const val NOON_HOUR = 12
}
