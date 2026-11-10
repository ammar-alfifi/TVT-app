package com.alfifi.tvtracker.core.domain.format

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Air-date handling, ported from the web's `parseAirdateToLocal()` / `formatAirDateTime()`.
 *
 * Two behaviours matter for parity:
 * - a **date-only** airdate (`2026-10-05`) is pinned to 20:00 local time, which is how the web
 *   avoids a timezone shift turning "today" into "yesterday";
 * - the display locale is `ar-EG-u-nu-latn`, i.e. Arabic month/weekday names with Latin digits.
 */
object AirTimeFormatter {

    private val locale = Locale.forLanguageTag("ar-EG-u-nu-latn")
    private val displayPattern = DateTimeFormatter.ofPattern("EEEE d MMMM h:mm a", locale)

    /** The web's `new Date(y, m - 1, d, 20, 0, 0)`. */
    private val defaultAirTime = LocalTime.of(20, 0)

    /** Epoch millis of an airdate string, or `null` when it cannot be parsed. */
    fun parseAirdate(airDate: String?, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (airDate.isNullOrBlank()) return null
        return if (airDate.contains('T')) {
            parseDateTime(airDate, zone)
        } else {
            parseLocalDate(airDate)?.atTime(defaultAirTime)?.atZone(zone)?.toInstant()?.toEpochMilli()
        }
    }

    /**
     * True when the episode exists for the user to watch: aired already, or undated (TMDB leaves
     * `air_date` null for announced episodes, so "no date" must not hide a real episode).
     */
    fun hasAired(airDate: String?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        parseAirdate(airDate, zone)?.let { it <= now } ?: true

    /** `yyyy-MM-dd` → date, or `null` for anything else (including full timestamps). */
    fun parseLocalDate(airDate: String?): LocalDate? =
        airDate?.let { value -> runCatching { LocalDate.parse(value) }.getOrNull() }

    /** Local calendar day of an instant — the web's `setHours(0, 0, 0, 0)` comparison. */
    fun localDate(epochMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    /** `الأحد 12 أكتوبر 8:00 م` in the user's zone. */
    fun format(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayPattern.withZone(zone).format(Instant.ofEpochMilli(epochMillis))

    /** The web's `getAiringSuffix()`: `\nالموعد: …`, or an empty string without a date. */
    fun suffix(epochMillis: Long?, zone: ZoneId = ZoneId.systemDefault()): String =
        epochMillis?.let { "\nالموعد: ${format(it, zone)}" }.orEmpty()

    /** Stable `yyyy-MM-dd` day key (the web's `new Date().toDateString()`, made sortable). */
    fun dayKey(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        localDate(epochMillis, zone).toString()

    private fun parseDateTime(value: String, zone: ZoneId): Long? =
        runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            ?: runCatching {
                LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli()
            }.getOrNull()
}
