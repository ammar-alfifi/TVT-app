package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.feature.details.R

/**
 * The show's episode ratings as one solidly-coloured matrix — seasons across the top (S1…Sn),
 * episodes down the side (E1…En), one cell per episode carrying its score in bold. The peaks and
 * dips of a whole series in a single glance (Series Graph's grid language, MODIFICATIONS §4.4).
 * Tapping a season header focuses that season; tapping a cell opens its episode.
 */
@Composable
fun RatingsMatrix(
    seasons: List<SeasonSummary>,
    ratings: Map<Int, Map<Int, RatingValue>>,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
    buckets: List<RatingBucket> = defaultRatingBuckets(),
    myRatings: Map<Int, Map<Int, Double?>> = emptyMap(),
) {
    val columns = seasons.filter { it.seasonNumber > 0 }.sortedBy { it.seasonNumber }
    if (columns.isEmpty()) return
    val rows = columns.maxOf { season ->
        maxOf(season.episodeCount, ratings[season.seasonNumber]?.keys?.maxOrNull() ?: 0)
    }.coerceAtMost(MAX_MATRIX_ROWS)

    // The matrix is a chart, not prose: it always reads left→right (S1 on the left) — like the
    // reference app — even on RTL locales.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier = modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(CELL_SPACING)) {
                Spacer(modifier = Modifier.height(HEADER_HEIGHT))
                for (episode in 1..rows) {
                    EpisodeLabel(episode = episode)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(CELL_SPACING),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            ) {
                columns.forEach { season ->
                    SeasonColumn(
                        season = season,
                        rows = rows,
                        ratings = ratings[season.seasonNumber].orEmpty(),
                        myRatings = myRatings[season.seasonNumber].orEmpty(),
                        buckets = buckets,
                        onSeasonClick = onSeasonClick,
                        onEpisodeClick = onEpisodeClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonColumn(
    season: SeasonSummary,
    rows: Int,
    ratings: Map<Int, RatingValue>,
    myRatings: Map<Int, Double?>,
    buckets: List<RatingBucket>,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CELL_SPACING),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(CELL_WIDTH)
                .height(HEADER_HEIGHT)
                .clickable { onSeasonClick(season.seasonNumber) },
        ) {
            Text(
                text = stringResource(R.string.details_season_code, season.seasonNumber),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        val filled = maxOf(season.episodeCount, ratings.keys.maxOrNull() ?: 0)
        for (episode in 1..rows) {
            if (episode <= filled) {
                EpisodeRatingCell(
                    rating = ratings[episode],
                    seasonNumber = season.seasonNumber,
                    episodeNumber = episode,
                    onClick = { onEpisodeClick(season.seasonNumber, episode) },
                    scoreStyle = MaterialTheme.typography.titleMedium,
                    buckets = buckets,
                    width = CELL_WIDTH,
                    height = CELL_HEIGHT,
                    myRating = myRatings[episode],
                )
            } else {
                // Shorter seasons keep their column aligned with the others.
                Spacer(modifier = Modifier.size(CELL_WIDTH, CELL_HEIGHT))
            }
        }
    }
}

@Composable
private fun EpisodeLabel(episode: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(LABEL_WIDTH)
            .height(CELL_HEIGHT),
    ) {
        Text(
            text = stringResource(R.string.details_episode_code, episode),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// Cells, the episode labels and the empty cells of shorter seasons all take these two values, so a
// label always sits level with its row: one row is exactly CELL_HEIGHT + CELL_SPACING tall.
private val CELL_WIDTH = 46.dp
private val CELL_HEIGHT = 38.dp
private val CELL_SPACING = 6.dp
private val LABEL_WIDTH = 28.dp
private val HEADER_HEIGHT = 24.dp

/** Defensive cap: a matrix taller than this is unreadable anyway. */
private const val MAX_MATRIX_ROWS = 60
