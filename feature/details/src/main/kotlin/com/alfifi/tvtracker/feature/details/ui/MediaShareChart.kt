package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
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
import com.alfifi.tvtracker.feature.details.ShareInsights

/**
 * The share image of the episode ratings, imitating the SeriesGraph web share card measured
 * live (684px sheet, 12px padding, 140px poster column, fixed 52×32 cells with 4×6 gaps, the
 * seven named bands in their exact hexes — 1dp here is their 1px). The sheet grows sideways
 * for long runs instead of shrinking cells, exactly as the source does; only past
 * [MAX_SHARE_COLUMNS] seasons or [MAX_SHARE_ROWS] rows does this card cut, and the dialog
 * says so with the counts shown. Unrated episodes draw nothing, as the source draws them,
 * and the grid closes with the source's per-season average row.
 *
 * The left column ([ShareSeriesLeftColumn]) is shared with the title card: poster, the IMDb
 * score with its vote count, the title, its years, and the brand block.
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongMethod")
@Composable
internal fun ShareChartCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    seasonPoints: List<SeasonRatingPoint>,
    layout: ShareChartLayout,
    modifier: Modifier = Modifier,
    showLegend: Boolean = true,
    showPoster: Boolean = true,
) {
    val columns = seasonPoints.take(layout.shownColumns)
    if (columns.isEmpty() || layout.shownRows <= 0) return
    val episodeNumbers = remember(details.seasons) {
        // effectiveNumbers, like every other consumer: TMDB summaries arrive unsealed
        // (numbers empty), and reading the raw spine here drew an empty chart — rows 0,
        // a blank export — for every series nobody had sealed yet.
        details.seasons.associate { it.seasonNumber to it.effectiveNumbers }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .width(layout.cardWidth)
                .background(SHARE_CARD_SURFACE),
        ) {
            Row(
                modifier = Modifier.padding(SHARE_CARD_PADDING),
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
            ) {
                ShareSeriesLeftColumn(
                    details = details,
                    posterPainter = posterPainter,
                    showPoster = showPoster,
                    includeScores = true,
                )
                Column(modifier = Modifier.weight(1f)) {
                    if (showLegend) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                        ) {
                            SHARE_SITE_BANDS.forEach { band ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(LEGEND_DOT_SIZE)
                                            .background(band.fill, CircleShape),
                                    )
                                    Spacer(modifier = Modifier.width(TvSpacing.xxs))
                                    Text(
                                        text = stringResource(band.labelRes),
                                        style = TextStyle(
                                            fontSize = LEGEND_TEXT_SIZE.sp,
                                            lineHeight = LEGEND_TEXT_LINE_HEIGHT.sp,
                                            color = SHARE_TEXT_PRIMARY,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                    ChartGrid(
                        columns = columns,
                        rows = layout.shownRows,
                        ratings = state.episodeRatings,
                        episodeNumbers = episodeNumbers,
                    )
                }
            }
        }
    }
}

/**
 * The sheet's left column, shared by both share cards: the poster, the star-and-score row,
 * the title, its years and the centered brand block — in the source's exact sizes and margins.
 * [showPoster] and [includeScores] are this app's customization switches riding on top.
 */
@Suppress("LongMethod")
@Composable
internal fun ShareSeriesLeftColumn(
    details: MediaDetails,
    posterPainter: Painter,
    showPoster: Boolean,
    includeScores: Boolean,
    modifier: Modifier = Modifier,
) {
    val startYear = details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
    val endYear = (details.lastAirDate ?: details.seasons.mapNotNull { it.airDate }.maxOrNull())
        ?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() && it != startYear }
    val years = listOfNotNull(startYear, endYear).joinToString(YEAR_SEPARATOR)
    val imdb = details.imdbRating

    Column(modifier = modifier.width(LEFT_COLUMN_WIDTH)) {
        if (showPoster) {
            Image(
                painter = posterPainter,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(POSTER_HEIGHT)
                    .clip(RoundedCornerShape(POSTER_CORNER))
                    .background(Color.White.copy(alpha = POSTER_PLACEHOLDER_ALPHA)),
            )
            Spacer(modifier = Modifier.height(TvSpacing.sm))
        }
        Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
            if (includeScores && imdb != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                    modifier = Modifier.padding(bottom = TvSpacing.xxs),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = SHARE_STAR_COLOR,
                        modifier = Modifier.size(STAR_ICON_SIZE),
                    )
                    Text(
                        text = RatingFormat.oneDecimal(imdb.rating),
                        style = TextStyle(
                            fontSize = SCORE_TEXT_SIZE.sp,
                            lineHeight = SCORE_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SHARE_TEXT_PRIMARY,
                        ),
                        maxLines = 1,
                    )
                    imdb.votes?.let { votes ->
                        Text(
                            text = "(${compactCount(votes)})",
                            style = TextStyle(
                                fontSize = SECONDARY_TEXT_SIZE.sp,
                                lineHeight = SECONDARY_TEXT_LINE_HEIGHT.sp,
                                color = SHARE_TEXT_SECONDARY,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = details.title,
                style = TextStyle(
                    fontSize = TITLE_TEXT_SIZE.sp,
                    lineHeight = TITLE_TEXT_LINE_HEIGHT.sp,
                    fontWeight = FontWeight.Bold,
                    color = SHARE_TEXT_PRIMARY,
                    textDirection = TextDirection.Content,
                ),
                modifier = Modifier.padding(bottom = 2.dp),
            )
            if (years.isNotEmpty()) {
                Text(
                    text = years,
                    style = TextStyle(
                        fontSize = SECONDARY_TEXT_SIZE.sp,
                        lineHeight = SECONDARY_TEXT_LINE_HEIGHT.sp,
                        color = SHARE_TEXT_SECONDARY,
                    ),
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = Modifier.height(TvSpacing.md))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(BRAND_ICON_SIZE)
                        .clip(RoundedCornerShape(BRAND_ICON_CORNER))
                        .background(SHARE_ACCENT_COLOR),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = BRAND_ICON_TEXT,
                        fontSize = BRAND_ICON_TEXT_SIZE.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
                Text(
                    text = stringResource(R.string.details_share_card_footer),
                    style = TextStyle(
                        fontSize = BRAND_NAME_SIZE.sp,
                        lineHeight = BRAND_NAME_LINE_HEIGHT.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SHARE_TEXT_PRIMARY,
                    ),
                    maxLines = 1,
                )
            }
            Text(
                text = shareDomain(details),
                style = TextStyle(
                    fontSize = BRAND_DOMAIN_SIZE.sp,
                    lineHeight = BRAND_DOMAIN_LINE_HEIGHT.sp,
                    color = SHARE_TEXT_SECONDARY,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(TvSpacing.sm))
    }
}

/** The host the shared link points at, shown under the brand name as the source shows its own. */
private fun shareDomain(details: MediaDetails): String =
    ShareInsights.shareLink(details).substringAfter("https://www.").substringBefore("/")

@Suppress("LongMethod")
@Composable
private fun ChartGrid(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    ratings: Map<Int, Map<Int, RatingValue>>,
    episodeNumbers: Map<Int, List<Int>>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CHART_ROW_GAP)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CHART_CELL_GAP_X),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(EPISODE_LABEL_WIDTH + CHART_CELL_GAP_X))
            columns.forEach { point ->
                Box(
                    modifier = Modifier
                        .width(CHART_CELL_WIDTH)
                        .height(HEADER_ROW_HEIGHT),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.details_season_code, point.seasonNumber),
                        style = TextStyle(
                            fontSize = HEADER_TEXT_SIZE.sp,
                            lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = SHARE_TEXT_PRIMARY,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        // Rows are positions in each season's spine, like the in-app matrix: a season
        // numbered 13..24 draws its cells from those numbers, not from 1..12.
        for (row in 0 until rows) {
            val episode = episodeNumbers[columns.firstOrNull()?.seasonNumber]
                ?.getOrNull(row) ?: (row + 1)
            Row(
                horizontalArrangement = Arrangement.spacedBy(CHART_CELL_GAP_X),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(EPISODE_LABEL_WIDTH)
                        .height(CHART_CELL_HEIGHT),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.details_episode_code, episode),
                        style = TextStyle(
                            fontSize = HEADER_TEXT_SIZE.sp,
                            lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = SHARE_TEXT_PRIMARY,
                        ),
                        maxLines = 1,
                    )
                }
                columns.forEach { point ->
                    val numbers = episodeNumbers[point.seasonNumber].orEmpty()
                    val number = numbers.getOrNull(row)
                    val value = number?.let { ratings[point.seasonNumber]?.get(it)?.value }
                        ?.takeIf { it > 0.0 }
                    val band = siteBandFor(value)
                    if (band != null && number != null) {
                        Box(
                            modifier = Modifier
                                .width(CHART_CELL_WIDTH)
                                .height(CHART_CELL_HEIGHT)
                                .clip(RoundedCornerShape(CHART_CELL_CORNER))
                                .background(band.fill),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = RatingFormat.oneDecimal(value ?: 0.0),
                                style = TextStyle(
                                    fontSize = CELL_TEXT_SIZE.sp,
                                    lineHeight = CELL_TEXT_LINE_HEIGHT.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = band.content,
                                ),
                                maxLines = 1,
                            )
                        }
                    } else {
                        // Unrated or beyond this season's spine: the source draws no cell.
                        Spacer(
                            modifier = Modifier
                                .width(CHART_CELL_WIDTH)
                                .height(CHART_CELL_HEIGHT),
                        )
                    }
                }
            }
        }
        // The source closes the grid with each season's average: the number in bold over a
        // 4dp bar in that average's own band colour, 18 below the last row, 6 to the sheet end.
        Spacer(modifier = Modifier.height(AVG_TOP_GAP))
        Row(
            horizontalArrangement = Arrangement.spacedBy(CHART_CELL_GAP_X),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(EPISODE_LABEL_WIDTH)
                    .height(AVG_ROW_HEIGHT),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.details_share_average_label),
                    style = TextStyle(
                        fontSize = AVG_LABEL_SIZE.sp,
                        lineHeight = AVG_LABEL_LINE_HEIGHT.sp,
                        fontWeight = FontWeight.Medium,
                        color = SHARE_TEXT_PRIMARY,
                    ),
                    maxLines = 1,
                )
            }
            columns.forEach { point ->
                Column(
                    modifier = Modifier.width(CHART_CELL_WIDTH),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = RatingFormat.oneDecimal(point.average),
                        style = TextStyle(
                            fontSize = AVG_TEXT_SIZE.sp,
                            lineHeight = AVG_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Bold,
                            color = SHARE_TEXT_PRIMARY,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(TvSpacing.xxs))
                    Box(
                        modifier = Modifier
                            .width(CHART_CELL_WIDTH)
                            .height(AVG_BAR_HEIGHT)
                            .background(siteBandFor(point.average)?.fill ?: Color.Transparent),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(AVG_BOTTOM_GAP))
    }
}

/**
 * Which slice of the series the card draws and how wide the sheet becomes for it.
 * [truncated] is true only past this app's caps ([MAX_SHARE_COLUMNS]/[MAX_SHARE_ROWS]);
 * the source grows unbounded, so the caps — and the dialog's note naming the counts shown —
 * are this app's addition for export sanity, never a shrink: cells keep the source's size.
 */
internal data class ShareChartLayout(
    val shownColumns: Int,
    val shownRows: Int,
    val truncated: Boolean,
    val cardWidth: Dp,
)

/** The card for a series of [columnCount] seasons × [rowCount] episodes in its longest season. */
internal fun shareChartLayout(columnCount: Int, rowCount: Int): ShareChartLayout {
    val shownColumns = columnCount.coerceIn(0, MAX_SHARE_COLUMNS)
    val shownRows = rowCount.coerceIn(0, MAX_SHARE_ROWS)
    val needed = CHART_BASE_WIDTH + (CHART_CELL_WIDTH + CHART_CELL_GAP_X) * shownColumns - CHART_CELL_GAP_X
    return ShareChartLayout(
        shownColumns = shownColumns,
        shownRows = shownRows,
        truncated = shownColumns < columnCount || shownRows < rowCount,
        cardWidth = maxOf(SHARE_CARD_MIN_WIDTH, needed),
    )
}

/** The longest season decides how many episode rows the card needs; the layout caps what draws. */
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

/** One named band of the source's legend, in its exact hexes (thresholds match the app's bands). */
internal data class SiteBand(
    val fill: Color,
    val content: Color,
    val minInclusive: Double,
    val labelRes: Int,
)

internal val SHARE_SITE_BANDS: List<SiteBand> = listOf(
    SiteBand(Color(0xFF1DA1F2), Color.White, 9.7, R.string.details_share_band_absolute),
    SiteBand(Color(0xFF186A3B), Color.White, 9.0, R.string.details_share_band_awesome),
    SiteBand(Color(0xFF28B463), Color.Black, 8.0, R.string.details_share_band_great),
    SiteBand(Color(0xFFF4D03F), Color.Black, 7.0, R.string.details_share_band_good),
    SiteBand(Color(0xFFF39C12), Color.Black, 6.0, R.string.details_share_band_average),
    SiteBand(Color(0xFFE74C3C), Color.White, 5.0, R.string.details_share_band_bad),
    SiteBand(Color(0xFF633974), Color.White, 0.0, R.string.details_share_band_garbage),
)

/** The band a score falls in, or null when unrated — the source draws no cell for those. */
internal fun siteBandFor(value: Double?): SiteBand? {
    if (value == null || value <= 0.0 || !value.isFinite()) return null
    return SHARE_SITE_BANDS.firstOrNull { value >= it.minInclusive }
}

// Sheet geometry measured from the source: 684 wide, 12 padding, 140 poster column, 20 column
// gap, 52×32 cells at 4×6 gaps, 36-wide episode labels, 4px corners — all 1dp = their 1px.
internal val SHARE_CARD_MIN_WIDTH = 684.dp
internal val SHARE_CARD_SURFACE = Color(0xFF111111)
internal val SHARE_TEXT_PRIMARY = Color(0xFFFFFFFF)
internal val SHARE_TEXT_SECONDARY = Color(0xFFA0A0A0)
internal val SHARE_STAR_COLOR = Color(0xFFFFA500)

/** The one accent both share cards draw with: the brand tile and the progress fill. */
internal val SHARE_ACCENT_COLOR = Color(0xFF7C4DFF)

internal val SHARE_CARD_PADDING = 12.dp
internal val COLUMN_GAP = 20.dp
private val LEFT_COLUMN_WIDTH = 140.dp
private val POSTER_HEIGHT = 210.dp
private val POSTER_CORNER = 8.dp
private const val POSTER_PLACEHOLDER_ALPHA = 0.08f
private val STAR_ICON_SIZE = 14.dp
private val BRAND_ICON_SIZE = 20.dp
private val BRAND_ICON_CORNER = 4.5.dp
private const val BRAND_ICON_TEXT = "TV"
private const val BRAND_ICON_TEXT_SIZE = 8

private val CHART_CELL_WIDTH = 52.dp
private val CHART_CELL_HEIGHT = 32.dp
private val CHART_CELL_GAP_X = 4.dp
private val CHART_ROW_GAP = 6.dp
private val CHART_CELL_CORNER = 4.dp
private val EPISODE_LABEL_WIDTH = 36.dp
private val HEADER_ROW_HEIGHT = 20.dp
private val AVG_TOP_GAP = 18.dp
private val AVG_BOTTOM_GAP = 6.dp
private val AVG_ROW_HEIGHT = 29.dp
private val AVG_BAR_HEIGHT = 4.dp
private const val AVG_LABEL_SIZE = 10
private const val AVG_LABEL_LINE_HEIGHT = 12
private const val AVG_TEXT_SIZE = 18
private const val AVG_TEXT_LINE_HEIGHT = 21
private val CHART_BASE_WIDTH =
    SHARE_CARD_PADDING * 2 + LEFT_COLUMN_WIDTH + COLUMN_GAP + EPISODE_LABEL_WIDTH + CHART_CELL_GAP_X

private const val MAX_SHARE_COLUMNS = 16
private const val MAX_SHARE_ROWS = 31

private val LEGEND_DOT_SIZE = 12.dp
private const val LEGEND_TEXT_SIZE = 14
private const val LEGEND_TEXT_LINE_HEIGHT = 17
private const val SCORE_TEXT_SIZE = 20
private const val SCORE_TEXT_LINE_HEIGHT = 24
private const val SECONDARY_TEXT_SIZE = 14
private const val SECONDARY_TEXT_LINE_HEIGHT = 17
private const val TITLE_TEXT_SIZE = 24
private const val TITLE_TEXT_LINE_HEIGHT = 29
private const val BRAND_NAME_SIZE = 15
private const val BRAND_NAME_LINE_HEIGHT = 19
private const val BRAND_DOMAIN_SIZE = 13
private const val BRAND_DOMAIN_LINE_HEIGHT = 16
private const val HEADER_TEXT_SIZE = 14
private const val HEADER_TEXT_LINE_HEIGHT = 17
private const val CELL_TEXT_SIZE = 23
private const val CELL_TEXT_LINE_HEIGHT = 28
private const val YEAR_LENGTH = 4
private const val YEAR_SEPARATOR = " - "
