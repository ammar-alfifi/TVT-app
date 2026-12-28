package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R

@Composable
internal fun StatsPage(
    episodes: Int,
    series: Int,
    movies: Int,
    watched: Int,
    rated: Int,
    episodeRatings: Int?,
    modifier: Modifier = Modifier,
    anime: Int? = null,
    pending: Boolean = false,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            StatsChip(
                icon = Icons.Filled.PlayCircle,
                count = episodes.takeUnless { pending },
                unit = stringResource(R.string.profile_unit_episodes),
                modifier = Modifier.weight(1f),
            )
            StatsChip(
                icon = Icons.Filled.Tv,
                count = series.takeUnless { pending },
                unit = stringResource(R.string.profile_unit_series),
                modifier = Modifier.weight(1f),
            )
            StatsChip(
                icon = Icons.Filled.Movie,
                count = movies.takeUnless { pending },
                unit = stringResource(R.string.profile_unit_movies),
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = if (pending) {
                stringResource(R.string.profile_stats_loading)
            } else {
                stringResource(R.string.profile_stats_summary, watched, rated)
            },
            style = MaterialTheme.typography.bodySmall,
            color = LocalContentColor.current.copy(alpha = 0.82f),
        )
        if (anime != null) {
            Text(
                text = stringResource(R.string.profile_stats_anime, anime.toString()),
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.82f),
            )
        }
        if (episodeRatings != null && episodeRatings > 0) {
            Text(
                text = stringResource(R.string.profile_stats_episode_ratings, episodeRatings),
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
internal fun StatsChip(
    icon: ImageVector,
    count: Int?,
    unit: String,
    modifier: Modifier = Modifier,
) {
    val compact = LocalDensity.current.fontScale > COMPACT_FONT_SCALE
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = LocalContentColor.current.copy(alpha = 0.09f),
        contentColor = LocalContentColor.current,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 4.dp else 8.dp,
                vertical = 9.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else TvSpacing.xxs),
        ) {
            if (!compact) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = unit,
                // The number is measured before this flexible label, so a larger system font
                // ellipsizes the label instead of clipping the last digit of the count.
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelSmall,
                color = LocalContentColor.current.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                ShimmerBox(
                    modifier = Modifier
                        .size(width = 22.dp, height = 16.dp)
                        .clip(MaterialTheme.shapes.extraSmall),
                )
            }
        }
    }
}

@Composable
internal fun PagerDots(
    page: Int,
    pageCount: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        // The 48dp boxes are touch targets, not the visible gap. A -26dp overlap restores the
        // original 22dp centre-to-centre spacing of the 6dp dots without shrinking the hit area.
        horizontalArrangement = Arrangement.spacedBy(-26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(
                        onClickLabel = stringResource(
                            if (index == 0) {
                                R.string.profile_stats_this_month
                            } else {
                                R.string.profile_stats_all_time
                            },
                        ),
                    ) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            LocalContentColor.current.copy(
                                alpha = if (page == index) 1f else 0.3f,
                            ),
                        ),
                )
            }
        }
    }
}

/** Above this system font scale the chips drop decorative icons to protect the count. */
private const val COMPACT_FONT_SCALE = 1.1f
