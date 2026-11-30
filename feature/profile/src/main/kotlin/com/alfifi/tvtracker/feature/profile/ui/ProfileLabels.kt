package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.feature.profile.R

/**
 * Display names resolved from the stable level id, so the UI follows the active locale.
 *
 * A shared link written before the id change carries the old Arabic name; it is not a known id and
 * is shown verbatim, which keeps those links readable instead of blanking the level.
 */
@Composable
fun levelLabel(level: ProfileLevel): String = levelLabel(level.id)

@Composable
fun levelLabel(id: String?): String = when (id) {
    "legend" -> stringResource(R.string.profile_level_legend)
    "pro" -> stringResource(R.string.profile_level_pro)
    "expert" -> stringResource(R.string.profile_level_expert)
    "amateur" -> stringResource(R.string.profile_level_amateur)
    "beginner" -> stringResource(R.string.profile_level_beginner)
    else -> id.orEmpty()
}

@Composable
fun profileName(displayName: String): String =
    if (displayName == DEFAULT_PROFILE_NAME) stringResource(R.string.profile_guest) else displayName
