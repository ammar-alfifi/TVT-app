package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint
import com.alfifi.tvtracker.feature.details.SpoilerInsights

/**
 * Trakt-style ratings sheet: the headline score, the user's own rating, the IMDb episode score
 * distribution and — for series — the season quality curve. Every number is derived from data the
 * app already fetched; there is no placeholder or synthetic value.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
fun DetailsRatingsSheet(
    details: MediaDetails,
    state: DetailsUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenEpisodeRating: ((season: Int, episode: Int) -> Unit)? = null,
    onRetryEpisodeRatings: (() -> Unit)? = null,
    revealedEpisodes: Set<Pair<Int, Int>> = emptySet(),
    onShare: (() -> Unit)? = null,
    onShareEpisode: ((season: Int, episode: Int) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Under spoiler protection the distribution and the season curve are built from watched (or
    // this-visit revealed) episodes only: the unwatched scores never reach the charts. The
    // headline score and my own ratings below are personal/title-level facts and stay.
    val visibleRatings = remember(
        state.episodeRatings,
        state.episodeStates,
        revealedEpisodes,
        state.spoilerProtection,
    ) {
        if (state.spoilerProtection) {
            SpoilerInsights.spoilerSafeRatings(
                state.episodeRatings,
                state.episodeStates,
                revealedEpisodes,
            )
        } else {
            state.episodeRatings
        }
    }
    // One pass over the ratings and the watched rows per change, not per recomposition: the sheet
    // stays open while seasons keep arriving, and every arrival used to rebuild all of this.
    val histogram = remember(details.seasons, visibleRatings) {
        DetailsInsights.ratingHistogram(details.seasons, visibleRatings)
    }
    val ratedEpisodes = histogram.sum()
    // Your own scores live in the same rows as the watched flags, so this needs no new query.
    val myRated = remember(state.episodeStates) {
        state.episodeStates.values
            .flatMap { it.values }
            .filter { it.userRating != null }
            .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
    }
    val seasonPoints = remember(details.seasons, visibleRatings) {
        DetailsInsights.seasonRatingAverages(details.seasons, visibleRatings)
    }
    // The matrix fills one season per request, so the counts above are a snapshot of whatever has
    // arrived. It is shown immediately and labelled with how much of the show it covers: waiting for
    // every season turned the section into a spinner that never ended whenever one request failed.
    val distributionCoverage = remember(details.seasons, state.episodeRatings) {
        val expectedSeasons = details.seasons.filter { it.seasonNumber > 0 }
        val loadedSeasons = expectedSeasons.count { state.episodeRatings[it.seasonNumber] != null }
        if (loadedSeasons < expectedSeasons.size) {
            DistributionCoverage(loadedSeasons = loadedSeasons, expectedSeasons = expectedSeasons.size)
        } else {
            null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = TvSpacing.md,
                end = TvSpacing.md,
                bottom = TvSpacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.md),
        ) {
            item {
                RatingsSheetHeader(onShare = onShare, onDismiss = onDismiss)
            }
            item {
                HeadlineRatingCard(details = details, userRating = state.userRating)
            }
            if (details.isSeries && myRated.isNotEmpty()) {
                item {
                    SectionHeading(
                        text = stringResource(
                            R.string.details_my_episode_ratings,
                            myRated.size.toString(),
                        ),
                    )
                }
                items(myRated, key = { "${it.seasonNumber}-${it.episodeNumber}" }) { episode ->
                    MyRatedEpisodeRow(
                        season = episode.seasonNumber,
                        episodeNumber = episode.episodeNumber,
                        rating = episode.userRating ?: 0.0,
                        onOpen = onOpenEpisodeRating,
                        onShare = onShareEpisode,
                    )
                }
            }
            if (details.isSeries && state.episodeRatingsFailedSeasons.isNotEmpty()) {
                item {
                    EpisodeRatingsFailureRow(onRetry = onRetryEpisodeRatings)
                }
            }
            if (details.isSeries && ratedEpisodes > 0) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                        SectionHeading(text = stringResource(R.string.details_episode_distribution))
                        Text(
                            text = stringResource(
                                R.string.details_episodes_rated,
                                ratedEpisodes,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RatingHistogram(histogram = histogram)
                        if (distributionCoverage != null) {
                            Text(
                                text = stringResource(
                                    R.string.details_episode_distribution_partial,
                                    distributionCoverage.loadedSeasons,
                                    distributionCoverage.expectedSeasons,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (details.isSeries && seasonPoints.size >= 2) {
                item {
                    QualityOverTime(points = seasonPoints)
                }
            }
        }
    }
}

/** The ratings sheet's title row with the share action for the whole title's ratings. */
@Composable
private fun RatingsSheetHeader(onShare: (() -> Unit)?, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.details_rating_sheet),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (onShare != null) {
            IconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.details_share_rating_sheet),
                )
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.details_rating_sheet_close),
            )
        }
    }
}

/** One of the owner's scored episodes, with its own text-share exit beside the tap-to-edit row. */
@Composable
private fun MyRatedEpisodeRow(
    season: Int,
    episodeNumber: Int,
    rating: Double,
    onOpen: ((Int, Int) -> Unit)?,
    onShare: ((Int, Int) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RATING_ROW_MIN_HEIGHT)
            .clickable(
                enabled = onOpen != null,
                role = Role.Button,
                onClick = { onOpen?.invoke(season, episodeNumber) },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.details_rating_prompt_episode, season, episodeNumber),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = RatingFormat.oneDecimal(rating),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        if (onShare != null) {
            IconButton(onClick = { onShare(season, episodeNumber) }) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(
                        R.string.details_share_episode_rating_desc,
                        season,
                        episodeNumber,
                    ),
                )
            }
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun HeadlineRatingCard(details: MediaDetails, userRating: Double?, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.details_imdb_rating),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    details.imdbRating?.let { rating ->
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = RatingFormat.oneDecimal(rating.rating),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                            )
                            // An unknown count (Cinemeta reports none) is not "0 صوت"; hide the line.
                            rating.votes?.takeIf { it > 0 }?.let { votes ->
                                Text(
                                    text = stringResource(
                                        R.string.details_rating_votes,
                                        compactCount(votes),
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = TvSpacing.xs),
                                )
                            }
                        }
                    } ?: Text(
                        text = stringResource(R.string.details_rating_none),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.details_my_rating),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                if (userRating != null) {
                    Text(
                        text = RatingFormat.oneDecimal(userRating),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.StarOutline,
                        contentDescription = stringResource(R.string.details_rating_none),
                        tint = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

@Composable
private fun RatingHistogram(histogram: List<Int>, modifier: Modifier = Modifier) {
    val max = histogram.maxOrNull()?.coerceAtLeast(1) ?: 1
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
        histogram.forEachIndexed { index, count ->
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Text(
                    text = (index + 1).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(18.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(12.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(50),
                        ),
                ) {
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(count.toFloat() / max)
                                .height(12.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(50),
                                ),
                        )
                    }
                }
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(32.dp),
                )
            }
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun QualityOverTime(
    points: List<SeasonRatingPoint>,
    modifier: Modifier = Modifier,
) {
    val peak = points.maxByOrNull { it.average }
    val low = points.minByOrNull { it.average }
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.22f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val pointCoreColor = MaterialTheme.colorScheme.surface
    val minValue = (points.minOf { it.average } - 0.6).coerceAtLeast(0.0)
    val maxValue = (points.maxOf { it.average } + 0.6).coerceAtMost(10.0)
    val span = (maxValue - minValue).takeIf { it > 0.01 } ?: 1.0

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        SectionHeading(text = stringResource(R.string.details_quality_over_time))
        if (peak != null && low != null) {
            Text(
                text = stringResource(
                    R.string.details_quality_peak,
                    stringResource(R.string.details_season_label, peak.seasonNumber.toString()),
                    DetailsInsights.formatSeasonAverage(peak.average),
                ) + " · " + stringResource(
                    R.string.details_quality_low,
                    stringResource(R.string.details_season_label, low.seasonNumber.toString()),
                    DetailsInsights.formatSeasonAverage(low.average),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Seasons read left-to-right like a timeline, independent of the Arabic UI direction.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                ) {
                    val stepX = size.width / (points.size - 1).coerceAtLeast(1)

                    fun y(value: Double): Float =
                        (size.height - ((value - minValue) / span * size.height)).toFloat()

                    val line = Path()
                    val area = Path()
                    points.forEachIndexed { index, point ->
                        val x = stepX * index
                        val pointY = y(point.average)
                        if (index == 0) {
                            line.moveTo(x, pointY)
                            area.moveTo(x, size.height)
                            area.lineTo(x, pointY)
                        } else {
                            line.lineTo(x, pointY)
                            area.lineTo(x, pointY)
                        }
                    }
                    area.lineTo(size.width, size.height)
                    area.close()

                    drawPath(path = area, color = fillColor)
                    drawPath(path = line, color = lineColor, style = Stroke(width = 3.dp.toPx()))
                    points.forEachIndexed { index, point ->
                        val center = Offset(stepX * index, y(point.average))
                        drawLine(
                            color = gridColor,
                            start = Offset(center.x, size.height),
                            end = Offset(center.x, size.height - 6.dp.toPx()),
                            strokeWidth = 2.dp.toPx(),
                        )
                        drawCircle(color = lineColor, radius = 4.dp.toPx(), center = center)
                        drawCircle(color = pointCoreColor, radius = 2.dp.toPx(), center = center)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    points.forEach { point ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.details_season_code, point.seasonNumber),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = DetailsInsights.formatSeasonAverage(point.average),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The scored-episode rows are a shortcut back into the sheet, so they get a real target. */
private val RATING_ROW_MIN_HEIGHT = 48.dp

/**
 * A season the store could not answer is announced here instead of staying silent «—» rows: the
 * message says the ratings did not load, and the button sends the failed seasons out again.
 */
@Composable
private fun EpisodeRatingsFailureRow(onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = RATING_ROW_MIN_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.details_episode_ratings_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { onRetry?.invoke() },
            modifier = Modifier.heightIn(min = RATING_ROW_MIN_HEIGHT),
        ) {
            Text(text = stringResource(R.string.details_poster_choices_retry))
        }
    }
}

@Composable
private fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier,
    )
}

/** How much of the show the episode distribution covers, computed once per change. */
private data class DistributionCoverage(val loadedSeasons: Int, val expectedSeasons: Int)
