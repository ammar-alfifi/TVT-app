package com.alfifi.tvtracker.core.domain.format

import java.util.Locale

/**
 * The one implementation of "a score drawn on screen".
 *
 * Four files carried their own `String.format(Locale.US, "%.1f", …)` and three more carried a
 * private helper around it (`formatScore`, `formatRating`, `oneDecimal`), so a change to the shape
 * of a score was a change in seven places. Rendering only places what this model returns.
 *
 * The dot separator and Western digits are deliberate: the app never shows Arabic-Indic numerals,
 * and a score is read LTR inside Arabic text.
 */
object RatingFormat {

    /** `8.25` → `8.3`, `9.0` → `9.0`. The shape every score in the app uses. */
    fun oneDecimal(value: Double): String =
        String.format(Locale.US, "%.1f", if (value.isFinite()) value else 0.0)

    /**
     * The profile's variant: the device language's digits are replaced by Western ones.
     *
     * Kept apart from [oneDecimal] on purpose — the profile formats through the device locale (so
     * its separators follow it) while every other surface is pinned to [Locale.US]. Merging the two
     * would change what the profile draws on a non-Arabic device.
     */
    fun profileDecimal(value: Double): String =
        String.format(Locale.getDefault().withWesternDigits(), "%.1f", if (value.isFinite()) value else 0.0)
}
