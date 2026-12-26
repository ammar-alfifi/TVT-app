package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.libraryKey
import com.alfifi.tvtracker.feature.profile.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun profileName(displayName: String): String =
    if (displayName == DEFAULT_PROFILE_NAME) stringResource(R.string.profile_guest) else displayName

@Composable
internal fun typeLabel(isSeries: Boolean, isAnime: Boolean = false): String = stringResource(
    when {
        isAnime -> R.string.profile_type_anime
        isSeries -> R.string.profile_type_series
        else -> R.string.profile_type_movie
    },
)

/** The cached wordmark of a tracked title, keyed the same way the library keys its rows. */
internal fun Map<String, String>.logoOf(mediaType: String, mediaId: Long): String? =
    this[libraryKey(mediaType, mediaId)]

internal fun Map<String, String>.logoOf(entry: LibraryEntry): String? =
    logoOf(entry.mediaType, entry.mediaId)

/**
 * The day a snapshot card was taken, in the device locale. Zero is a pre-dating link and formats
 * to an empty string, so callers can fall back to the undated wording instead of showing 1970.
 */
internal fun formatShareDate(createdAtMillis: Long): String {
    if (createdAtMillis <= 0L) return ""
    val formatter = DateTimeFormatter.ofPattern(SHARE_DATE_PATTERN, Locale.getDefault())
    return Instant.ofEpochMilli(createdAtMillis)
        .atZone(ZoneId.systemDefault())
        .format(formatter)
}

private const val SHARE_DATE_PATTERN = "d MMMM yyyy"
