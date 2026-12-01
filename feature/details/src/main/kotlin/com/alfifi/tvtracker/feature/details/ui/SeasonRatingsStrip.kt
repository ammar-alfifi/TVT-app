package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.R

/**
 * One season of the all-seasons matrix, rotated: episodes run left→right as wide, tappable cells.
 * The same bucket colours and scores as the overview, so a season is literally a zoom of it.
 */
@Composable
fun SeasonRatingsStrip(
    season: SeasonSummary,
    ratings: Map<Int, RatingValue>,
    onOpenEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier,
    myRatings: Map<Int, Double?> = emptyMap(),
) {
    val summary = remember(ratings) { DetailsInsights.seasonRatingSummary(ratings) }
    val episodeCount = maxOf(season.episodeCount, ratings.keys.maxOrNull() ?: 0)
    val seasonLabel = season.name?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.details_season_label, season.seasonNumber.toString())

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Text(
            text = if (summary == null) {
                seasonLabel
            } else {
                stringResource(
                    R.string.details_season_with_average,
                    seasonLabel,
                    formatScore(summary.average),
                )
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = TvSpacing.md),
        )
        if (episodeCount == 0) {
            Text(
                text = stringResource(R.string.details_no_season_ratings),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvSpacing.md),
            )
            return@Column
        }
        RatingsGrid(
            ratings = ratings,
            myRatings = myRatings,
            seasonNumber = season.seasonNumber,
            episodeCount = episodeCount,
            onOpenEpisode = onOpenEpisode,
        )
    }
}

@Composable
private fun RatingsGrid(
    ratings: Map<Int, RatingValue>,
    myRatings: Map<Int, Double?>,
    seasonNumber: Int,
    episodeCount: Int,
    onOpenEpisode: (Int) -> Unit,
) {
    // Episodes run left→right like a timeline, independent of the Arabic UI direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md),
        ) {
            val columns = minOf(STRIP_COLUMNS, episodeCount)
            val cellWidth = minOf(
                (maxWidth - STRIP_CELL_SPACING * (columns - 1)) / columns,
                STRIP_MAX_CELL_WIDTH,
            )
            Column(verticalArrangement = Arrangement.spacedBy(STRIP_CELL_SPACING)) {
                val rows = (1..episodeCount).chunked(columns)
                for (row in rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(STRIP_CELL_SPACING)) {
                        for (episode in row) {
                            EpisodeRatingCell(
                                rating = ratings[episode],
                                seasonNumber = seasonNumber,
                                episodeNumber = episode,
                                onClick = { onOpenEpisode(episode) },
                                scoreStyle = MaterialTheme.typography.titleLarge,
                                width = cellWidth,
                                height = STRIP_CELL_HEIGHT,
                                cornerRadius = STRIP_CELL_RADIUS,
                                showEpisodeLabel = true,
                                myRating = myRatings[episode],
                            )
                        }
                    }
                }
            }
        }
    }
}

private val STRIP_MAX_CELL_WIDTH = 92.dp
private val STRIP_CELL_HEIGHT = 68.dp
private val STRIP_CELL_SPACING = 8.dp
private val STRIP_CELL_RADIUS = 10.dp
private const val STRIP_COLUMNS = 5
