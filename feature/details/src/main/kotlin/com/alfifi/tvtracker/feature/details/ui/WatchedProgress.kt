package com.alfifi.tvtracker.feature.details.ui

/**
 * What the hero says about watched episodes.
 *
 * [total] is the denominator when it is at least [watched]; [outside] is the number of watched
 * rows the season list does not contain (orphans, a season that shrank). A denominator smaller than
 * the numerator («121 من 118») reads as a bug, so it is never shown.
 */
internal data class WatchedProgress(
    val watched: Int,
    val total: Int?,
    val outside: Int?,
)

/** Null when there is nothing watched to report. */
internal fun watchedProgress(watched: Int, total: Int?): WatchedProgress? = when {
    watched <= 0 -> null
    total != null && total > 0 && watched > total ->
        WatchedProgress(watched = watched, total = null, outside = watched - total)
    else -> WatchedProgress(watched = watched, total = total ?: watched, outside = null)
}
