package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One date shape across the details screen: TMDB ships ISO values, the UI shows the device
 * locale's medium date (`9 أكتوبر 2026`). Unparseable input falls back to the raw value.
 */
internal fun formatIsoDate(raw: String?, locale: Locale): String? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        LocalDate.parse(raw.take(DATE_LENGTH))
            .format(DateTimeFormatter.ofPattern(DATE_PATTERN, locale.withWesternDigits()))
    }.getOrDefault(raw)
}

@Composable
internal fun rememberIsoDate(raw: String?): String? {
    val locale = LocalConfiguration.current.locales.let {
        if (it.size() > 0) {
            it.get(
                0
            )
        } else {
            java.util.Locale.getDefault()
        }
    }
    return remember(raw, locale) { formatIsoDate(raw, locale) }
}

/**
 * A vote count with the app's own unit words (`2.7 مليون`), never the Latin `M`/`K` suffixes in an
 * Arabic screen. The number keeps Western digits and a dot decimal separator.
 */
@Composable
internal fun compactCount(count: Int): String = DetailsInsights.formatCompactCount(
    count = count,
    millionSuffix = stringResource(R.string.details_count_million),
    thousandSuffix = stringResource(R.string.details_count_thousand),
)

/** `157` → `2 ساعتان و37 دقيقة` / `2 hours 37 minutes`, through the language's plurals. */
@Composable
internal fun formatDuration(minutes: Int): String {
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        hours == 0 -> pluralStringResource(R.plurals.details_duration_minutes_part, rest, rest)
        rest == 0 -> pluralStringResource(R.plurals.details_duration_hours_part, hours, hours)
        else -> stringResource(
            R.string.details_duration_hours,
            pluralStringResource(R.plurals.details_duration_hours_part, hours, hours),
            pluralStringResource(R.plurals.details_duration_minutes_part, rest, rest),
        )
    }
}

private const val MINUTES_PER_HOUR = 60

private const val DATE_LENGTH = 10
private const val DATE_PATTERN = "d MMMM yyyy"
