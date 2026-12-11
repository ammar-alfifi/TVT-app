package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint
import com.alfifi.tvtracker.feature.details.ShareChartStats
import com.alfifi.tvtracker.feature.details.ShareInsights

/**
 * The share image of the episode ratings, drawn with the same language as the in-app matrix:
 * solid rating-band cells, eight-dp corners, five-dp gutters, season headers and episode labels.
 * Under the header it carries the numbers a recommendation is actually traded on — the weighted
 * episode average, the best season, how many episodes are scored and (when the owner rated any)
 * their own average — then the grid, on a quiet dark surface.
 *
 * Size comes from [fitRatingsGrid] under [SHARE_GRID_SPEC] (the same rule as the in-app matrix):
 * the card width is fixed, so many seasons shrink the cells sideways, and a long season's many
 * rows shrink them vertically, all inside [SHARE_GRID_MAX_HEIGHT] — the whole series fits the
 * card instead of being sliced at an arbitrary season/row count. Only a series too large even
 * at the spec's minimums ([ShareChartLayout.truncated]) is cut to what fits, and the dialog
 * says so with the counts actually shown.
 */
@Suppress("LongMethod")
@Composable
internal fun ShareChartCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    seasonPoints: List<SeasonRatingPoint>,
    layout: ShareChartLayout,
    modifier: Modifier = Modifier,
    showStats: Boolean = true,
) {
    val columns = seasonPoints.take(layout.shownColumns)
    if (columns.isEmpty() || layout.shownRows <= 0) return
    val buckets = defaultRatingBuckets
    val episodeNumbers = remember(details.seasons) {
        // effectiveNumbers, like every other consumer: TMDB summaries arrive unsealed
        // (numbers empty), and reading the raw spine here drew an empty chart — rows 0,
        // a blank export — for every series nobody had sealed yet.
        details.seasons.associate { it.seasonNumber to it.effectiveNumbers }
    }
    val startYear = details.releaseDate?.take(YEAR_LENGTH)
    val endYear = details.lastAirDate?.take(YEAR_LENGTH)
        ?: details.seasons.mapNotNull { it.airDate?.take(YEAR_LENGTH) }.maxOrNull()
    val years = listOfNotNull(startYear, endYear?.takeIf { it != startYear })
        .joinToString(YEAR_SEPARATOR)
    val imdb = details.imdbRating
    val meta = listOfNotNull(
        years.takeIf { it.isNotEmpty() },
        imdb?.let {
            stringResource(R.string.details_share_imdb_score, RatingFormat.oneDecimal(it.rating))
        },
        imdb?.votes?.let {
            stringResource(R.string.details_share_chart_rated, compactCount(it))
        },
    ).joinToString(META_SEPARATOR)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .width(SHARE_CHART_WIDTH)
                .height(shareChartHeight(layout, showStats))
                .background(SHARE_CARD_SURFACE),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = CHART_PADDING, vertical = CHART_PADDING),
            ) {
                ChartHeader(buckets = buckets)
                Spacer(modifier = Modifier.height(CHART_BRAND_GAP))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(CHART_POSTER_ROW_HEIGHT),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = posterPainter,
                        contentDescription = details.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(CHART_POSTER_WIDTH)
                            .height(CHART_POSTER_WIDTH * CHART_POSTER_ASPECT)
                            .clip(RoundedCornerShape(CHART_POSTER_CORNER))
                            .background(Color.White.copy(alpha = 0.08f)),
                    )
                    Spacer(modifier = Modifier.width(TvSpacing.sm))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = details.title,
                            style = TextStyle(
                                fontSize = CHART_TITLE_SIZE.sp,
                                lineHeight = CHART_TITLE_LINE_HEIGHT.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textDirection = TextDirection.Content,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(TvSpacing.xxs))
                        Text(
                            text = meta,
                            style = TextStyle(
                                fontSize = CHART_META_SIZE.sp,
                                color = Color.White.copy(alpha = 0.58f),
                                textDirection = TextDirection.Content,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (showStats) {
                    Spacer(modifier = Modifier.height(CHART_META_GAP))
                    ChartStatsStrip(
                        stats = ShareInsights.chartStats(seasonPoints, state.episodeStates),
                    )
                    Spacer(modifier = Modifier.height(CHART_STATS_GAP))
                } else {
                    Spacer(modifier = Modifier.height(CHART_META_GAP))
                }
                ChartMatrix(
                    columns = columns,
                    rows = layout.shownRows,
                    fit = layout.fit,
                    ratings = state.episodeRatings,
                    episodeNumbers = episodeNumbers,
                    buckets = buckets,
                )
            }
        }
    }
}

/**
 * Which slice of the series the card draws, and the fitted geometry for exactly that slice.
 * [truncated] is true only when even the minimum cells cannot fit the whole series inside the
 * card's bounds; [shownColumns]/[shownRows] then say what the card (and the dialog's note) shows.
 */
internal data class ShareChartLayout(
    val shownColumns: Int,
    val shownRows: Int,
    val truncated: Boolean,
    val fit: RatingsGridFit,
)

/** The card's grid for a series of [columnCount] seasons × [rowCount] episodes in its longest season. */
internal fun shareChartLayout(columnCount: Int, rowCount: Int): ShareChartLayout {
    val maxWidth = SHARE_CHART_WIDTH - CHART_PADDING * 2f
    val whole = fitRatingsGrid(columnCount, rowCount, maxWidth, SHARE_GRID_MAX_HEIGHT, SHARE_GRID_SPEC)
    if (whole.fits || columnCount <= 0 || rowCount <= 0) {
        return ShareChartLayout(
            shownColumns = columnCount.coerceAtLeast(0),
            shownRows = rowCount.coerceAtLeast(0),
            truncated = false,
            fit = whole,
        )
    }
    val shownColumns = ratingsGridCapacity(
        maxTotal = maxWidth,
        fixed = SHARE_GRID_SPEC.minimumLabelWidth,
        minimumCell = SHARE_GRID_SPEC.minimumCellWidth,
        minimumSpacing = SHARE_GRID_SPEC.minimumSpacing,
    ).coerceIn(1, columnCount)
    val shownRows = ratingsGridCapacity(
        maxTotal = SHARE_GRID_MAX_HEIGHT,
        fixed = SHARE_GRID_SPEC.minimumHeaderHeight,
        minimumCell = SHARE_GRID_SPEC.minimumCellHeight,
        minimumSpacing = SHARE_GRID_SPEC.minimumSpacing,
    ).coerceIn(1, rowCount)
    return ShareChartLayout(
        shownColumns = shownColumns,
        shownRows = shownRows,
        truncated = shownColumns < columnCount || shownRows < rowCount,
        fit = fitRatingsGrid(shownColumns, shownRows, maxWidth, SHARE_GRID_MAX_HEIGHT, SHARE_GRID_SPEC),
    )
}

/** The longest season decides how many episode rows the card needs. No row cap: [shareChartLayout] fits or says so. */
internal fun shareChartRows(
    details: MediaDetails,
    seasonPoints: List<SeasonRatingPoint>,
): Int {
    if (seasonPoints.isEmpty()) return 0
    // The spine's size per season is the row count: a stray rating must not add a row the season
    // does not have, and a short season must not be stretched to the longest one's ratings.
    // effectiveNumbers supplies the dense 1..N fallback before a season is sealed.
    val counts = details.seasons.associate { it.seasonNumber to it.effectiveNumbers.size }
    return seasonPoints.maxOf { point -> counts[point.seasonNumber] ?: 0 }
}

/**
 * Fixed card height for [layout]; the preview and the export share it, fitted grid included.
 * [showStats] reserves the stats strip's row, so toggling it grows the card instead of
 * clipping the grid's last row.
 */
internal fun shareChartHeight(layout: ShareChartLayout, showStats: Boolean = false): Dp {
    val statsBlock = if (showStats) {
        CHART_STATS_HEIGHT + CHART_STATS_GAP
    } else {
        0.dp
    }
    return CHART_PADDING * 2f +
        CHART_BRAND_HEIGHT +
        CHART_BRAND_GAP +
        CHART_POSTER_ROW_HEIGHT +
        CHART_META_GAP +
        statsBlock +
        layout.fit.totalHeight
}

/** The four headline numbers between the poster row and the grid; absent ones simply do not draw. */
@Composable
private fun ChartStatsStrip(stats: ShareChartStats?, modifier: Modifier = Modifier) {
    if (stats == null) return
    val bestSeason = stringResource(
        R.string.details_season_code,
        stats.bestSeasonNumber,
    ) + META_SEPARATOR + RatingFormat.oneDecimal(stats.bestSeasonAverage)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.md),
    ) {
        ChartStat(
            label = stringResource(R.string.details_share_episodes_average),
            value = RatingFormat.oneDecimal(stats.overallAverage),
            modifier = Modifier.weight(1f),
        )
        ChartStat(
            label = stringResource(R.string.details_share_best_season),
            value = bestSeason,
            modifier = Modifier.weight(1f),
        )
        ChartStat(
            label = stringResource(R.string.details_share_rated_episodes),
            value = stats.ratedEpisodes.toString(),
            modifier = Modifier.weight(1f),
        )
        stats.myAverage?.let { mine ->
            ChartStat(
                label = stringResource(R.string.details_share_my_average),
                value = RatingFormat.oneDecimal(mine),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ChartStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
        Text(
            text = label,
            fontSize = CHART_META_SIZE.sp,
            lineHeight = CHART_STAT_LABEL_LINE_HEIGHT.sp,
            color = Color.White.copy(alpha = 0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            fontSize = CHART_STAT_VALUE_SIZE.sp,
            lineHeight = CHART_STAT_VALUE_SIZE.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChartHeader(buckets: List<RatingBucket>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(CHART_BRAND_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(CHART_LOGO_SIZE)
                .clip(RoundedCornerShape(CHART_LOGO_CORNER))
                .background(SHARE_ACCENT_COLOR),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = CHART_LOGO_TEXT,
                fontSize = CHART_LOGO_TEXT_SIZE.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
        Spacer(modifier = Modifier.width(TvSpacing.xs))
        Text(
            text = stringResource(R.string.details_share_card_footer),
            fontSize = CHART_BRAND_TEXT_SIZE.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.92f),
        )
        Spacer(modifier = Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(LEGEND_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            buckets.asReversed().forEach { bucket ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(LEGEND_DOT_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(LEGEND_DOT_SIZE)
                            .background(bucket.color, CircleShape),
                    )
                    Text(
                        text = bucket.label,
                        fontSize = LEGEND_SIZE.sp,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun ChartMatrix(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    fit: RatingsGridFit,
    ratings: Map<Int, Map<Int, RatingValue>>,
    episodeNumbers: Map<Int, List<Int>>,
    buckets: List<RatingBucket>,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(fit.spacingY),
    ) {
        Row(
            modifier = Modifier
                .width(fit.totalWidth)
                .height(fit.headerHeight),
            horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(fit.labelWidth))
            columns.forEach { point ->
                Text(
                    text = stringResource(R.string.details_season_code, point.seasonNumber),
                    modifier = Modifier.width(fit.cellWidth),
                    textAlign = TextAlign.Center,
                    fontSize = (CHART_SEASON_TEXT_SIZE * fit.scaleX).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                )
            }
        }
        // Rows are positions in each season's spine, like the in-app matrix: a season
        // numbered 13..24 draws its cells from those numbers, not from 1..12.
        for (row in 0 until rows) {
            val episode = episodeNumbers[columns.firstOrNull()?.seasonNumber]
                ?.getOrNull(row) ?: (row + 1)
            Row(
                modifier = Modifier
                    .width(fit.totalWidth)
                    .height(fit.cellHeight),
                horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(fit.labelWidth)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.details_episode_code, episode),
                        fontSize = (CHART_EPISODE_TEXT_SIZE * fit.scaleY).sp,
                        color = Color.White.copy(alpha = 0.52f),
                        maxLines = 1,
                    )
                }
                columns.forEach { point ->
                    val numbers = episodeNumbers[point.seasonNumber].orEmpty()
                    val number = numbers.getOrNull(row)
                    val value = number?.let { ratings[point.seasonNumber]?.get(it)?.value }
                        ?.takeIf { it > 0.0 }
                    if (number == null) {
                        // A shorter season ends here; no empty cell is drawn.
                        Spacer(modifier = Modifier.width(fit.cellWidth))
                    } else {
                        val bucket = bucketFor(value, buckets)
                        Box(
                            modifier = Modifier
                                .width(fit.cellWidth)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(fit.cornerRadius))
                                .background(bucket?.color ?: CHART_UNRATED_CELL),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = value?.let { RatingFormat.oneDecimal(it) }
                                    ?: stringResource(R.string.details_ratings_unrated_short),
                                fontSize = (CHART_CELL_TEXT_SIZE * fit.textScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = bucket?.contentColor ?: Color.White.copy(alpha = 0.35f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

// Card geometry: the same 46×38-dp preferred cells, 8-dp corners and 5-dp gutters as
// RatingsMatrix; the fit shrinks them (and the text with them) only past the card's bounds.
internal val SHARE_CHART_WIDTH = 480.dp

/** The grid's bound inside the card: rows shrink to fit it instead of growing the export without limit. */
private val SHARE_GRID_MAX_HEIGHT = 1200.dp

private val CHART_PADDING = 18.dp
private val CHART_BRAND_HEIGHT = 24.dp
private val CHART_BRAND_GAP = 8.dp
private val CHART_POSTER_ROW_HEIGHT = 126.dp
private val CHART_POSTER_WIDTH = 84.dp
private const val CHART_POSTER_ASPECT = 1.5f
private val CHART_POSTER_CORNER = 8.dp
private val CHART_META_GAP = 16.dp
private val CHART_STATS_HEIGHT = 48.dp
private val CHART_STATS_GAP = 12.dp
private const val CHART_STAT_VALUE_SIZE = 15
private const val CHART_STAT_LABEL_LINE_HEIGHT = 16
private val CHART_SEASON_HEIGHT = 24.dp
private val CHART_CELL_HEIGHT = 38.dp
private val CHART_CELL_GAP = 5.dp

/** Header-to-first-row uses the same gap as between rows: 6 dp, as the card always drew it. */
private val CHART_ROW_GAP = 6.dp
private val CHART_CELL_CORNER = 8.dp
private val CHART_EPISODE_LABEL_WIDTH = 30.dp

internal val SHARE_GRID_SPEC = RatingsGridSpec(
    preferredCellWidth = 46.dp,
    preferredCellHeight = CHART_CELL_HEIGHT,
    preferredSpacingX = CHART_CELL_GAP,
    preferredSpacingY = CHART_ROW_GAP,
    preferredLabelWidth = CHART_EPISODE_LABEL_WIDTH,
    preferredHeaderHeight = CHART_SEASON_HEIGHT,
    preferredCornerRadius = CHART_CELL_CORNER,
    minimumCellWidth = 9.dp,
    minimumCellHeight = 6.dp,
    minimumSpacing = 1.dp,
    minimumLabelWidth = 22.dp,
    minimumHeaderHeight = 16.dp,
)
private val CHART_LOGO_SIZE = 24.dp
private val CHART_LOGO_CORNER = 7.dp
private val LEGEND_DOT_SIZE = 6.dp
private val LEGEND_GAP = 8.dp
private val LEGEND_DOT_GAP = 3.dp
private const val CHART_LOGO_TEXT = "TV"
private const val CHART_LOGO_TEXT_SIZE = 8
private const val CHART_BRAND_TEXT_SIZE = 12
private const val CHART_TITLE_SIZE = 28
private const val CHART_TITLE_LINE_HEIGHT = 32
private const val CHART_META_SIZE = 11
private const val CHART_SEASON_TEXT_SIZE = 12
private const val CHART_EPISODE_TEXT_SIZE = 10
private const val CHART_CELL_TEXT_SIZE = 15
private const val LEGEND_SIZE = 8
private const val YEAR_LENGTH = 4
private const val YEAR_SEPARATOR = " – "
private const val META_SEPARATOR = " · "
internal val SHARE_CARD_SURFACE = Color(0xFF141416)
internal val SHARE_CARD_OUTLINE = Color(0xFF2E2E33)

/** The one accent both share cards draw with: the brand tile, the quote bar, the progress fill. */
internal val SHARE_ACCENT_COLOR = Color(0xFF7C4DFF)
private val CHART_UNRATED_CELL = Color(0xFF27272C)
