package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.details.R
import kotlinx.coroutines.delay
import java.util.Locale

/** The full ratings matrix, or the selected season's episode list with watched/rating actions. */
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
    ratings: Map<Int, Map<Int, RatingValue>> = emptyMap(),
) {
    val selectedIndex = seasons.indexOfFirst { it.seasonNumber == selectedSeason }.coerceAtLeast(0)
    var gridMode by rememberSaveable { mutableStateOf(true) }

    /** Episode the matrix dived into — the list scrolls to it and flashes it once composed. */
    var focusEpisode by rememberSaveable { mutableStateOf<Int?>(null) }

    val episodes = season?.episodes.orEmpty()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle(text = stringResource(R.string.details_seasons), modifier = Modifier.weight(1f))
            RatingViewToggle(gridMode = gridMode, onToggle = { gridMode = it })
        }

        if (gridMode) {
            RatingsMatrixBlock(
                seasons = seasons,
                ratings = ratings,
                onSeasonClick = { seasonNumber ->
                    onSelectSeason(seasonNumber)
                    gridMode = false
                },
                onEpisodeClick = { seasonNumber, episodeNumber ->
                    onSelectSeason(seasonNumber)
                    gridMode = false
                    focusEpisode = episodeNumber
                },
            )
            return@Column
        }

        SeasonTabs(seasons = seasons, selectedIndex = selectedIndex, onSelectSeason = onSelectSeason)
        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        SeasonEpisodeList(
            episodes = episodes,
            ratings = selectedSeason?.let { ratings[it] }.orEmpty(),
            episodeStates = episodeStates,
            focusEpisode = focusEpisode,
            onClearFocus = { focusEpisode = null },
            onToggleWatch = onToggleWatch,
            onRateEpisode = onRateEpisode,
        )
    }
}

/** The season's full ratings matrix, colour-coded per episode. */
@Composable
private fun RatingsMatrixBlock(
    seasons: List<SeasonSummary>,
    ratings: Map<Int, Map<Int, RatingValue>>,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RatingsMatrix(
            seasons = seasons,
            ratings = ratings,
            onSeasonClick = onSeasonClick,
            onEpisodeClick = onEpisodeClick,
        )
    }
}

@Composable
private fun SeasonTabs(
    seasons: List<SeasonSummary>,
    selectedIndex: Int,
    onSelectSeason: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    ScrollableTabRow(
        selectedTabIndex = selectedIndex,
        edgePadding = 16.dp,
        containerColor = Color.Transparent,
        modifier = modifier,
    ) {
        seasons.forEachIndexed { index, summary ->
            Tab(
                selected = index == selectedIndex,
                onClick = { onSelectSeason(summary.seasonNumber) },
                text = {
                    Text(
                        text = summary.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(
                                R.string.details_season_label,
                                summary.seasonNumber.toString(),
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@Composable
private fun SeasonEpisodeList(
    episodes: List<EpisodeItem>,
    ratings: Map<Int, RatingValue>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    focusEpisode: Int?,
    onClearFocus: () -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onRateEpisode: (EpisodeItem, Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val requesters = remember(episodes) {
        episodes.associate { episode -> episode.episodeNumber to BringIntoViewRequester() }
    }
    val currentOnClearFocus by rememberUpdatedState(onClearFocus)
    val density = LocalDensity.current
    LaunchedEffect(focusEpisode, episodes) {
        val target = focusEpisode ?: return@LaunchedEffect
        val requester = requesters[target] ?: return@LaunchedEffect
        // Ask for room below the row too, so the dived-into episode lands around the middle of
        // the screen instead of hugging its bottom edge.
        val below = with(density) { DIVE_BELOW_PADDING.toPx() }
        requester.bringIntoView(rect = Rect(0f, 0f, 1f, below))
        delay(FOCUS_HIGHLIGHT_MS)
        currentOnClearFocus()
    }
    Column(modifier = modifier.fillMaxWidth()) {
        episodes.forEach { episode ->
            val state = episodeStates[episode.seasonNumber]?.get(episode.episodeNumber)
            EpisodeRow(
                episode = episode,
                watched = state?.isWatched == true,
                rating = state?.userRating,
                communityRating = ratings[episode.episodeNumber],
                highlighted = episode.episodeNumber == focusEpisode,
                onToggleWatch = { onToggleWatch(episode) },
                onRate = { value -> onRateEpisode(episode, value) },
                modifier = Modifier.bringIntoViewRequester(
                    requesters.getValue(episode.episodeNumber),
                ),
            )
        }
    }
}

/** Switches between the colour-coded grid and the detailed episode list (MODIFICATIONS §4.4). */
@Composable
private fun RatingViewToggle(
    gridMode: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = gridMode,
            onClick = { onToggle(true) },
            label = { Text(text = stringResource(R.string.details_ratings_view_grid)) },
        )
        FilterChip(
            selected = !gridMode,
            onClick = { onToggle(false) },
            label = { Text(text = stringResource(R.string.details_ratings_view_list)) },
        )
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeItem,
    watched: Boolean,
    rating: Double?,
    communityRating: RatingValue?,
    highlighted: Boolean,
    onToggleWatch: () -> Unit,
    onRate: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val highlight by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        label = "episodeHighlight",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(highlight)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EpisodeHeader(
            episode = episode,
            watched = watched,
            rating = rating,
            communityRating = communityRating,
            onToggleWatch = onToggleWatch,
            onRate = onRate,
        )
        episode.overview?.let { overview ->
            ExpandableText(
                text = overview,
                style = MaterialTheme.typography.bodySmall,
                collapsedLines = EPISODE_OVERVIEW_LINES,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                toggleStyle = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun EpisodeHeader(
    episode: EpisodeItem,
    watched: Boolean,
    rating: Double?,
    communityRating: RatingValue?,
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
            communityRating = communityRating,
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
    communityRating: RatingValue?,
    onRate: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(
                R.string.details_episode_label,
                episode.episodeNumber.toString(),
            ) +
                episode.name?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = episode.metaLine(communityRating),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        RatingStars(rating = rating, onSelect = onRate, starSize = EPISODE_STAR_SIZE)
    }
}

/** IMDb episode score when known, otherwise the TMDB score labelled with its source (MODIFICATIONS §1). */
private fun EpisodeItem.metaLine(community: RatingValue?): String = buildList {
    airDate?.let { add(it) }
    runtime?.takeIf { it > 0 }?.let { add("${it}m") }
    when {
        community != null -> add("IMDb " + String.format(Locale.US, "%.1f", community.value))
        voteAverage?.takeIf { it > 0.0 } != null ->
            add("TMDB " + String.format(Locale.US, "%.1f", voteAverage))
    }
}.joinToString(" · ")

private val STILL_WIDTH = 120.dp
private val EPISODE_STAR_SIZE = 24.dp

/** Lines of episode summary shown before the "show more" toggle appears. */
private const val EPISODE_OVERVIEW_LINES = 3

/** How long the dived-into episode keeps its highlight before the list settles back. */
private const val FOCUS_HIGHLIGHT_MS = 2_000L

/** Extra room the dive asks below the target row, so it lands mid-screen. */
private val DIVE_BELOW_PADDING = 320.dp
