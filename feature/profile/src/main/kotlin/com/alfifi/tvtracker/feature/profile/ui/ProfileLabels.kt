package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.feature.profile.R

/**
 * Display names that the payload keeps in one language: the level tier and the guest fallback.
 * The stored value stays as the shared payload expects it; only what the screen draws is localized.
 */
@Composable
fun levelLabel(level: ProfileLevel): String = when (level.id) {
    "legend" -> stringResource(R.string.profile_level_legend)
    "pro" -> stringResource(R.string.profile_level_pro)
    "expert" -> stringResource(R.string.profile_level_expert)
    "amateur" -> stringResource(R.string.profile_level_amateur)
    "beginner" -> stringResource(R.string.profile_level_beginner)
    else -> level.name
}

@Composable
fun profileName(displayName: String): String =
    if (displayName == DEFAULT_PROFILE_NAME) stringResource(R.string.profile_guest) else displayName
