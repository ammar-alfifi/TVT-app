package com.alfifi.tvtracker.core.domain.format

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The app's two date shapes.
 *
 * Stored timestamps are shown with [formatShortDate] (`30/10/2026`) and the long localized form
 * (`9 يوليو 1956`) is used where the date is prose. Both force Western digits; the short form is
 * wrapped in left-to-right isolates because a `dd/MM/yyyy` run inside an RTL paragraph otherwise
 * has its groups reordered (`2026/10/30`) by the bidi algorithm.
 */
fun formatShortDate(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String? {
    if (epochMillis <= 0L) return null
    return formatShortDate(Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate())
}

fun formatShortDate(date: LocalDate): String =
    LTR_ISOLATE + SHORT_DATE.format(date) + LTR_POP

fun formatShortDateTime(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
    return LTR_ISOLATE + SHORT_DATE_TIME.format(time) + LTR_POP
}

/** `9 يوليو 1956` (or the English equivalent), never with Arabic-Indic digits. */
fun formatLongDate(date: LocalDate, locale: Locale): String =
    LONG_DATE.withLocale(locale.withWesternDigits()).format(date)

/**
 * Parses the `yyyy-MM-dd` TMDB sends and renders the long localized form. Anything unparseable is
 * returned unchanged so a future format still reaches the user instead of vanishing.
 */
fun formatIsoDate(raw: String?, locale: Locale): String? {
    val date = parseIsoDate(raw) ?: return raw
    return formatLongDate(date, locale)
}

fun parseIsoDate(raw: String?): LocalDate? =
    raw?.take(ISO_DATE_LENGTH)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)
private val SHORT_DATE_TIME: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)
private val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
private const val ISO_DATE_LENGTH = 10
private const val LTR_ISOLATE = "\u2066"
private const val LTR_POP = "\u2069"
