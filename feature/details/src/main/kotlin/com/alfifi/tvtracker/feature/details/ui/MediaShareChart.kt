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

/**
 * The share image of the episode ratings, drawn with the same language as the in-app matrix:
 * solid rating-band cells, eight-dp corners, five-dp gutters, season headers and episode labels.
 * It is deliberately not a copy of another app's poster: no poster, no averages row, no marketing
 * footer — just the show, its IMDb headline and the grid, on a quiet dark surface.
 */
@Suppress("LongMethod")
@Composable
internal fun ShareChartCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    seasonPoints: List<SeasonRatingPoint>,
    rows: Int,
    modifier: Modifier = Modifier,
) {
    val columns = remember(seasonPoints) { seasonPoints.take(MAX_CHART_SEASONS) }
    if (columns.isEmpty() || rows <= 0) return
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
                .height(shareChartHeight(rows))
                .background(CHART_SURFACE),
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
                        Spacer(modifier = Modifier.height(3.dp))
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
                Spacer(modifier = Modifier.height(CHART_META_GAP))
                ChartMatrix(
                    columns = columns,
                    rows = rows,
                    ratings = state.episodeRatings,
                    episodeNumbers = episodeNumbers,
                    buckets = buckets,
                )
            }
        }
    }
}

/** The longest season decides how many episode rows the card needs. */
internal fun shareChartRows(
    details: MediaDetails,
    seasonPoints: List<SeasonRatingPoint>,
): Int {
    if (seasonPoints.isEmpty()) return 0
    // The spine's size per season is the row count: a stray rating must not add a row the season
    // does not have, and a short season must not be stretched to the longest one's ratings.
    // effectiveNumbers supplies the dense 1..N fallback before a season is sealed.
    val counts = details.seasons.associate { it.seasonNumber to it.effectiveNumbers.size }
    return seasonPoints
        .take(MAX_CHART_SEASONS)
        .maxOf { point -> counts[point.seasonNumber] ?: 0 }
        .coerceAtMost(MAX_CHART_ROWS)
}

/** Fixed card height for [rows] episode rows; the preview and the export share it. */
internal fun shareChartHeight(rows: Int): Dp {
    val episodeRows = CHART_CELL_HEIGHT * rows.toFloat() +
        CHART_CELL_GAP * (rows - 1).coerceAtLeast(0).toFloat()
    return CHART_PADDING * 2f +
        CHART_BRAND_HEIGHT +
        CHART_BRAND_GAP +
        CHART_POSTER_ROW_HEIGHT +
        CHART_META_GAP +
        CHART_SEASON_HEIGHT +
        CHART_SEASON_GAP +
        episodeRows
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
                .background(CHART_LOGO_COLOR),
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
    ratings: Map<Int, Map<Int, RatingValue>>,
    episodeNumbers: Map<Int, List<Int>>,
    buckets: List<RatingBucket>,
) {
    val gap = CHART_CELL_GAP
    val available = SHARE_CHART_WIDTH - CHART_PADDING * 2f -
        CHART_EPISODE_LABEL_WIDTH - gap * columns.size.toFloat()
    val cellWidth = (available / columns.size.toFloat()).coerceAtMost(CHART_MAX_CELL_WIDTH)
    val matrixWidth = CHART_EPISODE_LABEL_WIDTH +
        cellWidth * columns.size.toFloat() +
        gap * columns.size.toFloat()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .width(matrixWidth)
                .height(CHART_SEASON_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(CHART_EPISODE_LABEL_WIDTH))
            columns.forEach { point ->
                Text(
                    text = stringResource(R.string.details_season_code, point.seasonNumber),
                    modifier = Modifier.width(cellWidth),
                    textAlign = TextAlign.Center,
                    fontSize = CHART_SEASON_TEXT_SIZE.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.9f),
                )
            }
        }
        Spacer(modifier = Modifier.height(CHART_SEASON_GAP))
        Column(
            modifier = Modifier.width(matrixWidth),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            // Rows are positions in each season's spine, like the in-app matrix: a season
            // numbered 13..24 draws its cells from those numbers, not from 1..12.
            for (row in 0 until rows) {
                val episode = episodeNumbers[columns.firstOrNull()?.seasonNumber]
                    ?.getOrNull(row) ?: (row + 1)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(CHART_CELL_HEIGHT),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(CHART_EPISODE_LABEL_WIDTH)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = stringResource(R.string.details_episode_code, episode),
                            fontSize = CHART_EPISODE_TEXT_SIZE.sp,
                            color = Color.White.copy(alpha = 0.52f),
                        )
                    }
                    columns.forEach { point ->
                        val numbers = episodeNumbers[point.seasonNumber].orEmpty()
                        val number = numbers.getOrNull(row)
                        val value = number?.let { ratings[point.seasonNumber]?.get(it)?.value }
                            ?.takeIf { it > 0.0 }
                        if (number == null) {
                            // A shorter season ends here; no empty cell is drawn.
                            Spacer(modifier = Modifier.width(cellWidth))
                        } else {
                            val bucket = bucketFor(value, buckets)
                            Box(
                                modifier = Modifier
                                    .width(cellWidth)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(CHART_CELL_CORNER))
                                    .background(bucket?.color ?: CHART_UNRATED_CELL),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = value?.let { RatingFormat.oneDecimal(it) }
                                        ?: stringResource(R.string.details_ratings_unrated_short),
                                    fontSize = CHART_CELL_TEXT_SIZE.sp,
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
}

// Card geometry: the same 46×38-dp cells, 8-dp corners and 5-dp gutters as RatingsMatrix.
internal val SHARE_CHART_WIDTH = 480.dp
private val CHART_PADDING = 18.dp
private val CHART_BRAND_HEIGHT = 24.dp
private val CHART_BRAND_GAP = 8.dp
private val CHART_POSTER_ROW_HEIGHT = 96.dp
private val CHART_POSTER_WIDTH = 64.dp
private const val CHART_POSTER_ASPECT = 1.5f
private val CHART_POSTER_CORNER = 6.dp
private val CHART_META_GAP = 12.dp
private val CHART_SEASON_HEIGHT = 24.dp
private val CHART_SEASON_GAP = 6.dp
private val CHART_CELL_HEIGHT = 38.dp
private val CHART_CELL_GAP = 5.dp
private val CHART_CELL_CORNER = 8.dp
private val CHART_EPISODE_LABEL_WIDTH = 30.dp
private val CHART_MAX_CELL_WIDTH = 46.dp
private val CHART_LOGO_SIZE = 24.dp
private val CHART_LOGO_CORNER = 7.dp
private val LEGEND_DOT_SIZE = 6.dp
private val LEGEND_GAP = 8.dp
private val LEGEND_DOT_GAP = 3.dp
private const val CHART_LOGO_TEXT = "TV"
private const val CHART_LOGO_TEXT_SIZE = 8
private const val CHART_BRAND_TEXT_SIZE = 12
private const val CHART_TITLE_SIZE = 24
private const val CHART_TITLE_LINE_HEIGHT = 27
private const val CHART_META_SIZE = 9
private const val CHART_SEASON_TEXT_SIZE = 12
private const val CHART_EPISODE_TEXT_SIZE = 10
private const val CHART_CELL_TEXT_SIZE = 15
private const val LEGEND_SIZE = 8
internal const val MAX_CHART_SEASONS = 12
internal const val MAX_CHART_ROWS = 24
private const val YEAR_LENGTH = 4
private const val YEAR_SEPARATOR = " – "
private const val META_SEPARATOR = " · "
private val CHART_SURFACE = Color(0xFF141416)
private val CHART_LOGO_COLOR = Color(0xFF7C4DFF)
private val CHART_UNRATED_CELL = Color(0xFF27272C)
