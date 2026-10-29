package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R

/**
 * «تقييم الحلقات»: the account tab's only view of the user's own per-episode scores.
 *
 * The details screen keeps a season's matrix; this section answers the account-level question —
 * how generous the user is with episodes, and which ones they liked most. The rail holds the
 * highest-scored episodes, and the header carries the mean so a glance needs no scrolling.
 *
 * A rating can outlive the watched flag, so the section never filters by "watched": it shows every
 * episode the user scored, exactly like the dashboard counts them.
 */
@Composable
internal fun EpisodeRatingsSection(
    state: ProfileUiState,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val dashboard = state.dashboard
    val average = dashboard.averageEpisodeRating
    ProfileSection(
        title = stringResource(R.string.profile_episodes_title),
        subtitle = average?.let {
            stringResource(
                R.string.profile_episodes_summary,
                formatRating(it),
                dashboard.ratedEpisodes,
            )
        },
    ) {
        when {
            !state.dashboardLoaded -> SkeletonRail()
            dashboard.topRatedEpisodes.isEmpty() -> EmptySection(
                icon = Icons.Filled.Star,
                text = stringResource(R.string.profile_episodes_empty),
            )

            else -> ProfileRail(items = dashboard.topRatedEpisodes, key = { it.key }) { episode ->
                RatedEpisodeCard(episode = episode, onMediaClick = onMediaClick)
            }
        }
    }
}

@Composable
private fun RatedEpisodeCard(
    episode: RatedEpisode,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val media = episode.toSummary()
    ProfilePosterCard(
        media = media,
        caption = episode.episodeTitle?.takeIf { it.isNotBlank() },
        rating = episode.rating,
        bottomBadge = stringResource(R.string.profile_episode_code, episode.season, episode.episode),
        onClick = { onMediaClick(media) },
    )
}
