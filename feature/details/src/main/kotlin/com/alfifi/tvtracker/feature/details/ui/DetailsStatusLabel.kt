package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/** Trakt status values mapped once; the hero and the info sheet must never disagree on a label. */
@Composable
internal fun statusLabel(status: String?): String? = when (status?.lowercase(Locale.US)) {
    null -> null
    "released" -> stringResource(R.string.details_status_released)
    "ended" -> stringResource(R.string.details_status_ended)
    "returning series" -> stringResource(R.string.details_status_returning)
    "canceled", "cancelled" -> stringResource(R.string.details_status_canceled)
    "in production" -> stringResource(R.string.details_status_in_production)
    "planned" -> stringResource(R.string.details_status_planned)
    "rumored" -> stringResource(R.string.details_status_rumored)
    "pilot" -> stringResource(R.string.details_status_pilot)
    "upcoming" -> stringResource(R.string.details_status_upcoming)
    "post production" -> stringResource(R.string.details_status_post_production)
    else -> status
}
