package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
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
    val locale = LocalConfiguration.current.locales[0]
    return remember(raw, locale) { formatIsoDate(raw, locale) }
}

private const val DATE_LENGTH = 10
private const val DATE_PATTERN = "d MMMM yyyy"
