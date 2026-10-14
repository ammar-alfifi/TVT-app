package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/** Season tabs plus the episode list with watched/rating actions. */
@Composable
fun SeasonSection(
    seasons: List<SeasonSummary>,
    selectedSeason: Int?,
    season: SeasonDetails?,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    loading: Boolean,
    onSelectSeason: (Int) -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onRateEpisode: (EpisodeItem, Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = seasons.indexOfFirst { it.seasonNumber == selectedSeason }.coerceAtLeast(0)

    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_seasons))
        ScrollableTabRow(
            selectedTabIndex = selectedIndex,
            edgePadding = 16.dp,
            containerColor = Color.Transparent,
        ) {
            seasons.forEachIndexed { index, summary ->
                Tab(
                    selected = index == selectedIndex,
                    onClick = { onSelectSeason(summary.seasonNumber) },
                    text = {
                        Text(
                            text = summary.name?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.details_season_label, summary.seasonNumber),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        season?.episodes?.forEach { episode ->
            val state = episodeStates[episode.seasonNumber]?.get(episode.episodeNumber)
            EpisodeRow(
                episode = episode,
                watched = state?.isWatched == true,
                rating = state?.userRating,
                onToggleWatch = { onToggleWatch(episode) },
                onRate = { value -> onRateEpisode(episode, value) },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeItem,
    watched: Boolean,
    rating: Double?,
    onToggleWatch: () -> Unit,
    onRate: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EpisodeHeader(
            episode = episode,
            watched = watched,
            rating = rating,
            onToggleWatch = onToggleWatch,
            onRate = onRate,
        )
        episode.overview?.let { overview ->
            Text(
                text = overview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EpisodeHeader(
    episode: EpisodeItem,
    watched: Boolean,
    rating: Double?,
    onToggleWatch: () -> Unit,
    onRate: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .width(STILL_WIDTH)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            TvRemoteImage(
                url = TmdbImages.still(episode.stillPath),
                contentDescription = episode.name,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        EpisodeInfo(
            episode = episode,
            rating = rating,
            onRate = onRate,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onToggleWatch) {
            Icon(
                imageVector = if (watched) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = stringResource(
                    if (watched) R.string.details_mark_unwatched else R.string.details_mark_watched,
                ),
                tint = if (watched) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                },
            )
        }
    }
}

@Composable
private fun EpisodeInfo(
    episode: EpisodeItem,
    rating: Double?,
    onRate: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.details_episode_label, episode.episodeNumber) +
                episode.name?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = episode.metaLine(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        RatingStars(rating = rating, onSelect = onRate, starSize = EPISODE_STAR_SIZE)
    }
}

private fun EpisodeItem.metaLine(): String = buildList {
    airDate?.let { add(it) }
    runtime?.takeIf { it > 0 }?.let { add("${it}m") }
    voteAverage?.takeIf { it > 0.0 }?.let { add(String.format(Locale.US, "%.1f", it)) }
}.joinToString(" · ")

private val STILL_WIDTH = 120.dp
private val EPISODE_STAR_SIZE = 24.dp
