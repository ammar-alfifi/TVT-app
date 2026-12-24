@file:Suppress("TooManyFunctions") // cohesive share-card variants in one measured grammar

package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.theme.PlexArabic
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint
import kotlin.math.roundToInt

/** Where the artwork sits on the card — the source's Layout → Poster choice. */
internal enum class SharePosterLayout {
    LEFT,
    TOP,
    BACKGROUND,
}

/** How the episode cells arrange: the season matrix, or season blocks whose cells flow. */
internal enum class ShareChartStyle {
    GRID,
    WRAPPED,
}

/** The exported image's theme — the source's Image theme choice. */
internal enum class ShareImageTheme {
    LIGHT,
    DARK,
}

/** The size of the number inside a cell; the cell itself never shrinks, as at the source. */
internal enum class ShareRatingSize(val cellTextSize: Int) {
    SMALL(SMALL_CELL_TEXT_SIZE),
    DEFAULT(DEFAULT_CELL_TEXT_SIZE),
    LARGE(LARGE_CELL_TEXT_SIZE),
}

/**
 * The exported canvas shape: ORIGINAL sizes to the card, the fixed shapes enforce an aspect
 * and stretch the card's layout into any leftover height so it fills the frame.
 */
internal enum class ShareFormat(val aspectRatio: Float?) {
    ORIGINAL(null),
    PORTRAIT(PORTRAIT_ASPECT),
    STORY(STORY_ASPECT),
    SQUARE(SQUARE_ASPECT),
}

private const val PORTRAIT_ASPECT = 4f / 5f
private const val STORY_ASPECT = 9f / 16f
private const val SQUARE_ASPECT = 1f

/**
 * A fixed format's canvas when the natural card is shorter than it: the card is laid out
 * at the full canvas height instead of being letterboxed onto it. [extra] is the height
 * left over after the natural card, so layouts can grow their own hero/spacing with it.
 */
internal data class ShareCardFill(
    val height: Dp,
    val extra: Dp,
)

/** Which ratings the chart draws: the public ones or the owner's own episode ratings. */
enum class ShareRatingsSource {
    PUBLIC,
    MINE,
}

/** Every customisation of the chart card in one value, so the sheet carries a single switch. */
internal data class ShareChartOptions(
    val posterLayout: SharePosterLayout = SharePosterLayout.LEFT,
    val chartStyle: ShareChartStyle = ShareChartStyle.GRID,
    val invert: Boolean = false,
    val showAverages: Boolean = true,
    val ratingSize: ShareRatingSize = ShareRatingSize.DEFAULT,
    val theme: ShareImageTheme = ShareImageTheme.DARK,
) {
    /**
     * The export is read in the chosen image theme — always the dark variant over a photo —
     * applied to the app's own theme family (see `ExportTheme`), never to invented colours.
     */
    val exportDark: Boolean
        get() = posterLayout == SharePosterLayout.BACKGROUND || theme == ShareImageTheme.DARK
}

/**
 * The card's colours, read from the app's colour scheme in the export's mode: the tonal
 * surface a Material card sits on, its ink, the quieter ink, the divider outline, the chip
 * container, and the scheme's primary as the accent (brand tile, star, progress).
 */
internal data class ShareCardPalette(
    val surface: Color,
    val primary: Color,
    val secondary: Color,
    val outline: Color,
    val container: Color,
    val accent: Color,
    val onAccent: Color,
)

/** The palette above, from the scheme `ExportTheme` put in scope. */
@Composable
internal fun shareCardPalette(): ShareCardPalette {
    val scheme = MaterialTheme.colorScheme
    return ShareCardPalette(
        surface = scheme.surfaceContainerLow,
        primary = scheme.onSurface,
        secondary = scheme.onSurfaceVariant,
        outline = scheme.outlineVariant,
        container = scheme.surfaceContainerHigh,
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
    )
}

/**
 * The share image of the episode ratings, in the SeriesGraph sheet grammar measured live
 * from its share page (684px sheet, 12px padding, 140px poster column, fixed 52×32 cells
 * with 4×6 gaps, the seven named bands in their exact hexes — 1dp here is their 1px) and
 * its settings: poster left, on top or as the background, grid or wrapped or inverted,
 * season averages on or off, three rating sizes, both themes. The sheet grows for long
 * runs instead of shrinking cells; only past [MAX_SHARE_COLUMNS] seasons or
 * [MAX_SHARE_ROWS] episodes does it cut, and the sheet says so with the counts shown.
 * Unrated episodes draw nothing, as the source draws them. A fixed [ShareFormat] hands the
 * card a [ShareCardFill] so cells, gaps and the hero use the whole canvas instead of
 * letterboxing the natural card onto it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun ShareChartCard(
    details: MediaDetails,
    posterPainter: Painter,
    backdropPainter: Painter?,
    logoPainter: Painter?,
    showPoster: Boolean,
    points: List<SeasonRatingPoint>,
    ratings: Map<Int, Map<Int, Double>>,
    score: ShareCardScore?,
    layout: ShareChartLayout,
    options: ShareChartOptions,
    palette: ShareCardPalette,
    modifier: Modifier = Modifier,
    fill: ShareCardFill? = null,
) {
    val columns = points.take(layout.shownColumns)
    if (columns.isEmpty() || layout.shownRows <= 0) return
    val episodeNumbers = remember(details.seasons) {
        // effectiveNumbers, like every other consumer: TMDB summaries arrive unsealed
        // (numbers empty), and reading the raw spine here drew an empty chart — rows 0,
        // a blank export — for every series nobody had sealed yet.
        details.seasons.associate { it.seasonNumber to it.effectiveNumbers }
    }
    val fillHeightModifier = if (fill != null) Modifier.height(fill.height) else Modifier
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .width(layout.cardWidth)
                .then(fillHeightModifier)
                .background(palette.surface),
        ) {
            when (options.posterLayout) {
                SharePosterLayout.LEFT -> Row(
                    modifier = Modifier
                        .padding(SHARE_CARD_PADDING)
                        .then(if (fill != null) Modifier.fillMaxHeight() else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
                ) {
                    ShareSeriesLeftColumn(
                        details = details,
                        posterPainter = posterPainter,
                        showPoster = showPoster,
                        score = score,
                        palette = palette,
                        fill = fill,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .then(if (fill != null) Modifier.fillMaxHeight() else Modifier),
                    ) {
                        ShareLegend(palette)
                        Spacer(modifier = Modifier.height(LEGEND_CHART_GAP))
                        ChartBody(
                            columns = columns,
                            layout = layout,
                            ratings = ratings,
                            episodeNumbers = episodeNumbers,
                            options = options,
                            palette = palette,
                            modifier = if (fill != null) Modifier.weight(1f).fillMaxWidth() else Modifier,
                            fill = fill != null,
                        )
                    }
                }
                SharePosterLayout.TOP -> {
                    val header = filledTopHeaderSizes(
                        fill = fill,
                        baseBannerHeight = TOP_BANNER_HEIGHT,
                        basePosterWidth = TOP_POSTER_WIDTH,
                        basePosterHeight = TOP_POSTER_HEIGHT,
                    )
                    Column(modifier = if (fill != null) Modifier.fillMaxHeight() else Modifier) {
                        ShareTopHeader(
                            details = details,
                            posterPainter = posterPainter,
                            backdropPainter = backdropPainter,
                            showPoster = showPoster,
                            score = score,
                            palette = palette,
                            fadeBanner = true,
                            bannerHeight = header.bannerHeight,
                            posterWidth = header.posterWidth,
                            posterHeight = header.posterHeight,
                        )
                        Column(
                            modifier = Modifier
                                .padding(SHARE_CARD_PADDING)
                                .then(
                                    if (fill != null) {
                                        Modifier.weight(1f).fillMaxWidth()
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            ShareLegend(palette)
                            Spacer(modifier = Modifier.height(LEGEND_CHART_GAP))
                            ChartBody(
                                columns = columns,
                                layout = layout,
                                ratings = ratings,
                                episodeNumbers = episodeNumbers,
                                options = options,
                                palette = palette,
                                modifier = if (fill != null) Modifier.weight(1f).fillMaxWidth() else Modifier,
                                fill = fill != null,
                            )
                            Spacer(modifier = Modifier.height(TvSpacing.md))
                            ShareBrandBlock(palette)
                            if (fill == null) {
                                Spacer(modifier = Modifier.height(TvSpacing.sm))
                            }
                        }
                    }
                }
                SharePosterLayout.BACKGROUND -> {
                    // The capture measures the card unbounded, where fillMaxSize falls
                    // back to the image's intrinsic height. Measuring the content first
                    // and fixing the photo to that exact size keeps it full-bleed. A fixed
                    // format supplies the exact height, so the photo and the chart can both
                    // fill the whole canvas.
                    Layout(
                        content = {
                            if (backdropPainter != null) {
                                Image(
                                    painter = backdropPainter,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Box(modifier = Modifier.fillMaxSize().background(shareScrim()))
                            Column(
                                modifier = Modifier
                                    .padding(SHARE_CARD_PADDING)
                                    .then(if (fill != null) Modifier.fillMaxSize() else Modifier),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    ShareBrandRow(palette)
                                }
                                // No poster in this layout: the work's logo rides the banner;
                                // the text title stands in only when no logo is showing.
                                Spacer(modifier = Modifier.height(TvSpacing.sm))
                                if (logoPainter?.isShowingImage() == true) {
                                    Image(
                                        painter = logoPainter,
                                        contentDescription = details.title,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .height(BG_LOGO_HEIGHT)
                                            .widthIn(max = BG_LOGO_MAX_WIDTH),
                                    )
                                } else {
                                    Text(
                                        text = details.title,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = palette.primary,
                                            shadow = Shadow(
                                                color = Color.Black.copy(alpha = BG_TEXT_SHADOW_ALPHA),
                                                offset = Offset(0f, BG_TEXT_SHADOW_OFFSET_Y),
                                                blurRadius = BG_TEXT_SHADOW_BLUR,
                                            ),
                                        ),
                                        maxLines = BG_TITLE_LINES,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                shareYears(details)?.let { years ->
                                    Text(
                                        text = years,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = palette.secondary,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                                ShareScoreRow(
                                    score = score,
                                    palette = palette,
                                    textSize = SCORE_TEXT_SIZE,
                                )
                                Spacer(modifier = Modifier.height(TvSpacing.sm))
                                ShareLegend(palette)
                                Spacer(modifier = Modifier.height(LEGEND_CHART_GAP))
                                ChartBody(
                                    columns = columns,
                                    layout = layout,
                                    ratings = ratings,
                                    episodeNumbers = episodeNumbers,
                                    options = options,
                                    palette = palette,
                                    modifier = if (fill != null) Modifier.weight(1f).fillMaxWidth() else Modifier,
                                    fill = fill != null,
                                )
                            }
                        },
                        measurePolicy = { measurables, constraints ->
                            val width = constraints.maxWidth
                            val contentIndex = measurables.lastIndex
                            val targetHeight = fill?.height?.roundToPx()
                            val content = measurables[contentIndex].measure(
                                if (targetHeight != null) {
                                    Constraints.fixed(width, targetHeight)
                                } else {
                                    Constraints(maxWidth = width, maxHeight = Int.MAX_VALUE)
                                },
                            )
                            val height = targetHeight
                                ?: maxOf(content.height, BACKGROUND_MIN_HEIGHT.roundToPx())
                            val layers = (0 until contentIndex).map { index ->
                                measurables[index].measure(Constraints.fixed(width, height))
                            }
                            layout(width, height) {
                                layers.forEach { it.place(0, 0) }
                                content.place(0, 0)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** The TOP banner and poster, grown by a bounded share of the leftover fill height. */
internal data class TopHeaderSizes(
    val bannerHeight: Dp,
    val posterWidth: Dp,
    val posterHeight: Dp,
)

internal fun filledTopHeaderSizes(
    fill: ShareCardFill?,
    baseBannerHeight: Dp,
    basePosterWidth: Dp,
    basePosterHeight: Dp,
): TopHeaderSizes {
    if (fill == null) return TopHeaderSizes(baseBannerHeight, basePosterWidth, basePosterHeight)
    val extra = maxOf(0.dp, fill.extra)
    val bannerExtra = (extra * TOP_FILL_HEADER_SHARE).coerceAtMost(TOP_FILL_HEADER_MAX_EXTRA)
    val banner = baseBannerHeight + bannerExtra
    val scale = (banner.value / baseBannerHeight.value).coerceAtMost(TOP_FILL_POSTER_MAX_SCALE)
    return TopHeaderSizes(banner, basePosterWidth * scale, basePosterHeight * scale)
}

internal fun shareScrim(
    topAlpha: Float = SCRIM_TOP_ALPHA,
    bottomAlpha: Float = SCRIM_BOTTOM_ALPHA,
): Brush = Brush.verticalGradient(
    colors = listOf(
        Color.Black.copy(alpha = topAlpha),
        Color.Black.copy(alpha = bottomAlpha),
    ),
)

@Suppress("LongMethod")
@Composable
private fun ChartBody(
    columns: List<SeasonRatingPoint>,
    layout: ShareChartLayout,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    options: ShareChartOptions,
    palette: ShareCardPalette,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    if (options.chartStyle == ShareChartStyle.WRAPPED) {
        WrappedChart(
            columns = columns,
            rows = layout.shownRows,
            perLine = layout.wrappedPerLine,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            ratingSize = options.ratingSize,
            showAverages = options.showAverages,
            modifier = modifier,
            fill = fill,
        )
    } else {
        ChartGrid(
            columns = columns,
            rows = layout.shownRows,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            cellTextSize = options.ratingSize.cellTextSize,
            showAverages = options.showAverages,
            inverted = options.invert,
            modifier = modifier,
            fill = fill,
        )
    }
}

/** The seven band dots with their names, in descending order — the source's legend. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareLegend(palette: ShareCardPalette) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        SHARE_SITE_BANDS.forEach { band ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = LEGEND_ITEM_PADDING_X),
            ) {
                Box(
                    modifier = Modifier
                        .size(LEGEND_DOT_SIZE)
                        .background(band.fill, CircleShape),
                )
                Spacer(modifier = Modifier.width(TvSpacing.xxs))
                Text(
                    text = stringResource(band.labelRes),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = palette.primary,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The banner-and-poster header of the TOP layout: the backdrop cropped to a strip across
 * the top, the poster overlapping its lower edge, and the score beside it. The title card
 * calls it taller and faded into the surface, without its own title block.
 */
@Suppress("LongMethod")
@Composable
internal fun ShareTopHeader(
    details: MediaDetails,
    posterPainter: Painter,
    backdropPainter: Painter?,
    showPoster: Boolean,
    score: ShareCardScore?,
    palette: ShareCardPalette,
    modifier: Modifier = Modifier,
    bannerHeight: Dp = TOP_BANNER_HEIGHT,
    posterWidth: Dp = TOP_POSTER_WIDTH,
    posterHeight: Dp = TOP_POSTER_HEIGHT,
    showTitleBlock: Boolean = true,
    fadeBanner: Boolean = false,
) {
    val posterTop = bannerHeight - posterHeight / TOP_OVERLAP_DIVISOR
    Box(modifier = modifier.fillMaxWidth().height(posterTop + posterHeight)) {
        if (backdropPainter != null) {
            Image(
                painter = backdropPainter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bannerHeight),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bannerHeight)
                    .background(palette.secondary.copy(alpha = BANNER_PLACEHOLDER_ALPHA)),
            )
        }
        if (fadeBanner) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(y = bannerHeight - TOP_FADE_HEIGHT)
                    .fillMaxWidth()
                    .height(TOP_FADE_HEIGHT)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, palette.surface),
                        ),
                    ),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(y = posterTop)
                .padding(horizontal = SHARE_CARD_PADDING)
                .height(posterHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showPoster) {
                Image(
                    painter = posterPainter,
                    contentDescription = details.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(posterWidth)
                        .height(posterHeight)
                        .clip(MaterialTheme.shapes.small)
                        .background(Color.White.copy(alpha = POSTER_PLACEHOLDER_ALPHA)),
                )
                Spacer(modifier = Modifier.width(TvSpacing.sm))
            }
            Column {
                ShareScoreRow(
                    score = score,
                    palette = palette,
                    textSize = TOP_SCORE_TEXT_SIZE,
                    showOfTen = true,
                )
                if (showTitleBlock) {
                    Text(
                        text = details.title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = palette.primary,
                            textDirection = TextDirection.Content,
                        ),
                        modifier = Modifier.padding(top = TOP_TEXT_GAP),
                        maxLines = TOP_TITLE_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                    shareYears(details).takeIf { it.isNotEmpty() }?.let { years ->
                        Text(
                            text = years,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = palette.secondary,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The sheet's left column, shared by both share cards in the LEFT layout: the poster, the
 * star-and-score row, the title, its years and the centered brand block — in the source's
 * exact sizes and margins.
 */
@Suppress("LongMethod")
@Composable
internal fun ShareSeriesLeftColumn(
    details: MediaDetails,
    posterPainter: Painter,
    showPoster: Boolean,
    score: ShareCardScore?,
    palette: ShareCardPalette,
    modifier: Modifier = Modifier,
    fill: ShareCardFill? = null,
) {
    val posterHeight = if (fill == null) {
        POSTER_HEIGHT
    } else {
        POSTER_HEIGHT +
            (maxOf(0.dp, fill.extra) * LEFT_POSTER_FILL_SHARE).coerceAtMost(LEFT_POSTER_FILL_MAX_EXTRA)
    }
    Column(
        modifier = modifier
            .width(LEFT_COLUMN_WIDTH)
            .then(if (fill != null) Modifier.fillMaxHeight() else Modifier),
    ) {
        if (showPoster) {
            Image(
                painter = posterPainter,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(posterHeight)
                    .clip(MaterialTheme.shapes.small)
                    .background(Color.White.copy(alpha = POSTER_PLACEHOLDER_ALPHA)),
            )
            Spacer(modifier = Modifier.height(TvSpacing.sm))
        }
        Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
            score?.let {
                ShareScoreRow(
                    score = it,
                    palette = palette,
                    textSize = SCORE_TEXT_SIZE,
                    modifier = Modifier.padding(bottom = TvSpacing.xxs),
                )
            }
            Text(
                text = details.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = palette.primary,
                    textDirection = TextDirection.Content,
                ),
                modifier = Modifier.padding(bottom = 2.dp),
            )
            shareYears(details).takeIf { it.isNotEmpty() }?.let { years ->
                Text(
                    text = years,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = palette.secondary,
                    ),
                    maxLines = 1,
                )
            }
        }
        if (fill != null) {
            Spacer(modifier = Modifier.weight(1f))
        } else {
            Spacer(modifier = Modifier.height(TvSpacing.md))
        }
        ShareBrandBlock(palette)
        Spacer(modifier = Modifier.height(TvSpacing.sm))
    }
}

/** The brand, centered as a row: tile and name, with no host under it. */
@Composable
internal fun ShareBrandBlock(
    palette: ShareCardPalette,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        ShareBrandRow(palette)
    }
}

/** The brand tile and name in one row — the background layout's top corner. */
@Composable
internal fun ShareBrandRow(palette: ShareCardPalette) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(BRAND_ICON_SIZE)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(palette.accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = BRAND_ICON_TEXT,
                fontSize = BRAND_ICON_TEXT_SIZE.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.onAccent,
                maxLines = 1,
            )
        }
        Text(
            text = stringResource(R.string.details_share_card_footer),
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                color = palette.primary,
            ),
            maxLines = 1,
        )
    }
}

/** True when this painter is actually showing a loaded image (not loading, empty, or failed). */
internal fun Painter.isShowingImage(): Boolean =
    (this as? AsyncImagePainter)?.state is AsyncImagePainter.State.Success

/**
 * Star, score and (for the public IMDb score) vote count; [textSize] differs between the
 * left column and the top header, and the star scales with it so the row reads as one line.
 */
@Composable
internal fun ShareScoreRow(
    score: ShareCardScore?,
    palette: ShareCardPalette,
    textSize: Int,
    modifier: Modifier = Modifier,
    showOfTen: Boolean = false,
) {
    val score = score ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        modifier = modifier,
    ) {
        Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size((textSize * STAR_TEXT_RATIO).dp),
        )
        Text(
            text = if (showOfTen) {
                stringResource(R.string.details_share_score_of_ten, RatingFormat.oneDecimal(score.value))
            } else {
                RatingFormat.oneDecimal(score.value)
            },
            style = TextStyle(
                fontFamily = PlexArabic,
                fontSize = textSize.sp,
                lineHeight = (textSize + SCORE_LINE_EXTRA).sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primary,
            ),
            maxLines = 1,
        )
        score.votes?.let { votes ->
            Text(
                text = "(${compactCount(votes)})",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = palette.secondary,
                ),
                maxLines = 1,
            )
        }
    }
}

/** The years under the title, «2011 - 2016»; a single-year run shows just its year. */
private fun shareYears(details: MediaDetails): String {
    val startYear = details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
    val endYear = (details.lastAirDate ?: details.seasons.mapNotNull { it.airDate }.maxOrNull())
        ?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() && it != startYear }
    return listOfNotNull(startYear, endYear).joinToString(YEAR_SEPARATOR)
}

/** Grid sizes chosen for a fixed-format canvas so the rows and columns reach its edges. */
internal data class ShareFillGridMetrics(
    val cellWidth: Dp,
    val cellHeight: Dp,
    val columnGap: Dp,
    val rowGap: Dp,
    val textScale: Float,
)

/**
 * Fits a grid into the canvas left for it without shrinking a cell below the source's
 * 52×32: cells grow up to [FILL_MAX_CELL_WIDTH]/[FILL_MAX_CELL_HEIGHT], and once they hit
 * that cap the leftover width and height spread into the gaps, so the grid fills the area
 * evenly instead of leaving a blank band. The arithmetic is pure so the tests can assert
 * that the result exactly spans the available box.
 */
internal fun shareFillGridMetrics(
    availableWidth: Dp,
    availableHeight: Dp,
    horizontalCount: Int,
    verticalCount: Int,
    averageColumnWidth: Dp = 0.dp,
    hasAverageRow: Boolean = false,
): ShareFillGridMetrics {
    if (horizontalCount <= 0 || verticalCount <= 0) {
        return ShareFillGridMetrics(
            cellWidth = CHART_CELL_WIDTH,
            cellHeight = CHART_CELL_HEIGHT,
            columnGap = CHART_CELL_GAP_X,
            rowGap = CHART_ROW_GAP,
            textScale = 1f,
        )
    }
    val hasAverageColumn = averageColumnWidth > 0.dp
    val horizontalGaps = horizontalCount + (if (hasAverageColumn) 2 else 1)
    val rawCellWidth = (
        availableWidth - EPISODE_LABEL_WIDTH - averageColumnWidth -
            CHART_CELL_GAP_X * horizontalGaps.toFloat()
        ) / horizontalCount.toFloat()
    val cellWidth = rawCellWidth.coerceIn(CHART_CELL_WIDTH, FILL_MAX_CELL_WIDTH)
    val columnGap = (
        (availableWidth - EPISODE_LABEL_WIDTH - averageColumnWidth - cellWidth * horizontalCount.toFloat()) /
            horizontalGaps.toFloat()
        ).coerceAtLeast(CHART_CELL_GAP_X)
    val averageRowHeight = if (hasAverageRow) AVG_ROW_HEIGHT else 0.dp
    val verticalGaps = verticalCount + (if (hasAverageRow) 1 else 0)
    val rawCellHeight = (
        availableHeight - HEADER_ROW_HEIGHT - averageRowHeight -
            CHART_ROW_GAP * verticalGaps.toFloat()
        ) / verticalCount.toFloat()
    val cellHeight = rawCellHeight.coerceIn(CHART_CELL_HEIGHT, FILL_MAX_CELL_HEIGHT)
    val rowGap = (
        (availableHeight - HEADER_ROW_HEIGHT - averageRowHeight - cellHeight * verticalCount.toFloat()) /
            verticalGaps.toFloat()
        ).coerceAtLeast(CHART_ROW_GAP)
    val textScale = minOf(
        cellWidth.value / CHART_CELL_WIDTH.value,
        cellHeight.value / CHART_CELL_HEIGHT.value,
    ).coerceIn(1f, FILL_TEXT_MAX_SCALE)
    return ShareFillGridMetrics(cellWidth, cellHeight, columnGap, rowGap, textScale)
}

private fun naturalGridMetrics(): ShareFillGridMetrics = ShareFillGridMetrics(
    cellWidth = CHART_CELL_WIDTH,
    cellHeight = CHART_CELL_HEIGHT,
    columnGap = CHART_CELL_GAP_X,
    rowGap = CHART_ROW_GAP,
    textScale = 1f,
)

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun ChartGrid(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    palette: ShareCardPalette,
    cellTextSize: Int,
    showAverages: Boolean,
    inverted: Boolean,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    if (inverted) {
        InvertedChartGrid(
            columns = columns,
            rows = rows,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            cellTextSize = cellTextSize,
            showAverages = showAverages,
            modifier = modifier,
            fill = fill,
        )
        return
    }
    if (fill) {
        BoxWithConstraints(modifier = modifier) {
            val metrics = shareFillGridMetrics(
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                horizontalCount = columns.size,
                verticalCount = rows,
                hasAverageRow = showAverages,
            )
            StandardChartGrid(
                columns = columns,
                rows = rows,
                ratings = ratings,
                episodeNumbers = episodeNumbers,
                palette = palette,
                cellTextSize = cellTextSize,
                showAverages = showAverages,
                metrics = metrics,
                fill = true,
            )
        }
    } else {
        StandardChartGrid(
            columns = columns,
            rows = rows,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            cellTextSize = cellTextSize,
            showAverages = showAverages,
            metrics = naturalGridMetrics(),
            fill = false,
        )
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun StandardChartGrid(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    palette: ShareCardPalette,
    cellTextSize: Int,
    showAverages: Boolean,
    metrics: ShareFillGridMetrics,
    fill: Boolean,
) {
    val textSize = (cellTextSize * metrics.textScale).roundToInt()
    Column(verticalArrangement = Arrangement.spacedBy(metrics.rowGap)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.columnGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(EPISODE_LABEL_WIDTH + metrics.columnGap))
            columns.forEach { point ->
                Box(
                    modifier = Modifier
                        .width(metrics.cellWidth)
                        .height(HEADER_ROW_HEIGHT),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.details_season_code, point.seasonNumber),
                        style = TextStyle(
                            fontFamily = PlexArabic,
                            fontSize = HEADER_TEXT_SIZE.sp,
                            lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primary,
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
                horizontalArrangement = Arrangement.spacedBy(metrics.columnGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(EPISODE_LABEL_WIDTH)
                        .height(metrics.cellHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.details_episode_code, episode),
                        style = TextStyle(
                            fontFamily = PlexArabic,
                            fontSize = HEADER_TEXT_SIZE.sp,
                            lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primary,
                        ),
                        maxLines = 1,
                    )
                }
                columns.forEach { point ->
                    val numbers = episodeNumbers[point.seasonNumber].orEmpty()
                    val number = numbers.getOrNull(row)
                    val value = number?.let { ratings[point.seasonNumber]?.get(it) }
                        ?.takeIf { it > 0.0 }
                    val band = siteBandFor(value)
                    if (band != null && number != null) {
                        RatingCell(
                            value = value ?: 0.0,
                            band = band,
                            textSize = textSize,
                            width = metrics.cellWidth,
                            height = metrics.cellHeight,
                        )
                    } else {
                        // Unrated or beyond this season's spine: the source draws no cell.
                        Spacer(
                            modifier = Modifier
                                .width(metrics.cellWidth)
                                .height(metrics.cellHeight),
                        )
                    }
                }
            }
        }
        if (showAverages) {
            // The source closes the grid with each season's average: the number in bold over a
            // 4dp bar in that average's own band colour, 18 below the last row, 6 to the end.
            if (!fill) {
                Spacer(modifier = Modifier.height(AVG_TOP_GAP))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(metrics.columnGap),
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
                            fontFamily = PlexArabic,
                            fontSize = AVG_LABEL_SIZE.sp,
                            lineHeight = AVG_LABEL_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primary,
                        ),
                        maxLines = 1,
                    )
                }
                columns.forEach { point ->
                    Column(
                        modifier = Modifier.width(metrics.cellWidth),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AverageValue(point.average, palette)
                        Spacer(modifier = Modifier.height(TvSpacing.xxs))
                        Box(
                            modifier = Modifier
                                .width(metrics.cellWidth)
                                .height(AVG_BAR_HEIGHT)
                                .background(siteBandFor(point.average)?.fill ?: Color.Transparent),
                        )
                    }
                }
            }
            if (!fill) {
                Spacer(modifier = Modifier.height(AVG_BOTTOM_GAP))
            }
        }
    }
}

/** The transposed grid: seasons as rows, episodes as columns, averages as the last column. */
@Suppress("LongMethod")
@Composable
private fun InvertedChartGrid(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    palette: ShareCardPalette,
    cellTextSize: Int,
    showAverages: Boolean,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    if (fill) {
        BoxWithConstraints(modifier = modifier) {
            val metrics = shareFillGridMetrics(
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                horizontalCount = rows,
                verticalCount = columns.size,
                averageColumnWidth = if (showAverages) AVG_COLUMN_WIDTH else 0.dp,
            )
            InvertedGridContent(
                columns = columns,
                rows = rows,
                ratings = ratings,
                episodeNumbers = episodeNumbers,
                palette = palette,
                cellTextSize = cellTextSize,
                showAverages = showAverages,
                metrics = metrics,
            )
        }
    } else {
        InvertedGridContent(
            columns = columns,
            rows = rows,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            cellTextSize = cellTextSize,
            showAverages = showAverages,
            metrics = naturalGridMetrics(),
        )
    }
}

@Suppress("LongMethod")
@Composable
private fun InvertedGridContent(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    palette: ShareCardPalette,
    cellTextSize: Int,
    showAverages: Boolean,
    metrics: ShareFillGridMetrics,
) {
    val textSize = (cellTextSize * metrics.textScale).roundToInt()
    Column(verticalArrangement = Arrangement.spacedBy(metrics.rowGap)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.columnGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(EPISODE_LABEL_WIDTH + metrics.columnGap))
            for (col in 0 until rows) {
                val episode = episodeNumbers[columns.firstOrNull()?.seasonNumber]
                    ?.getOrNull(col) ?: (col + 1)
                Box(
                    modifier = Modifier
                        .width(metrics.cellWidth)
                        .height(HEADER_ROW_HEIGHT),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.details_episode_code, episode),
                        style = TextStyle(
                            fontFamily = PlexArabic,
                            fontSize = HEADER_TEXT_SIZE.sp,
                            lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primary,
                        ),
                        maxLines = 1,
                    )
                }
            }
            if (showAverages) {
                Box(
                    modifier = Modifier
                        .width(AVG_COLUMN_WIDTH)
                        .height(HEADER_ROW_HEIGHT),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = stringResource(R.string.details_share_average_label),
                        style = TextStyle(
                            fontFamily = PlexArabic,
                            fontSize = AVG_LABEL_SIZE.sp,
                            lineHeight = AVG_LABEL_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primary,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        columns.forEach { point ->
            val numbers = episodeNumbers[point.seasonNumber].orEmpty()
            Row(
                horizontalArrangement = Arrangement.spacedBy(metrics.columnGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(EPISODE_LABEL_WIDTH)
                        .height(metrics.cellHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.details_season_code, point.seasonNumber),
                        style = TextStyle(
                            fontFamily = PlexArabic,
                            fontSize = HEADER_TEXT_SIZE.sp,
                            lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primary,
                        ),
                        maxLines = 1,
                    )
                }
                for (col in 0 until rows) {
                    val number = numbers.getOrNull(col)
                    val value = number?.let { ratings[point.seasonNumber]?.get(it) }
                        ?.takeIf { it > 0.0 }
                    val band = siteBandFor(value)
                    if (band != null && number != null) {
                        RatingCell(
                            value = value ?: 0.0,
                            band = band,
                            textSize = textSize,
                            width = metrics.cellWidth,
                            height = metrics.cellHeight,
                        )
                    } else {
                        Spacer(
                            modifier = Modifier
                                .width(metrics.cellWidth)
                                .height(metrics.cellHeight),
                        )
                    }
                }
                if (showAverages) {
                    Column(
                        modifier = Modifier.width(AVG_COLUMN_WIDTH),
                        horizontalAlignment = Alignment.End,
                    ) {
                        AverageValue(point.average, palette)
                        Spacer(modifier = Modifier.height(TvSpacing.xxs))
                        Box(
                            modifier = Modifier
                                .width(metrics.cellWidth)
                                .height(AVG_BAR_HEIGHT)
                                .background(siteBandFor(point.average)?.fill ?: Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}

/** One numbered cell in its band colour; the number's size follows the rating-size choice. */
@Composable
private fun RatingCell(
    value: Double,
    band: SiteBand,
    textSize: Int,
    width: Dp = CHART_CELL_WIDTH,
    height: Dp = CHART_CELL_HEIGHT,
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(band.fill),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = RatingFormat.oneDecimal(value),
            style = TextStyle(
                fontFamily = PlexArabic,
                fontSize = textSize.sp,
                lineHeight = (textSize + CELL_LINE_EXTRA).sp,
                fontWeight = FontWeight.Bold,
                color = band.content,
            ),
            maxLines = 1,
        )
    }
}

/** A season average as plain bold type, shared by the average row and column. */
@Composable
private fun AverageValue(average: Double, palette: ShareCardPalette) {
    Text(
        text = RatingFormat.oneDecimal(average),
        style = TextStyle(
            fontFamily = PlexArabic,
            fontSize = AVG_TEXT_SIZE.sp,
            lineHeight = AVG_TEXT_LINE_HEIGHT.sp,
            fontWeight = FontWeight.Bold,
            color = palette.primary,
        ),
        maxLines = 1,
    )
}

/** The wrapped chart's cell/text sizes after a fixed format scales the flow to its canvas. */
private data class WrappedSizes(
    val cellWidth: Dp,
    val cellHeight: Dp,
    val cellGap: Dp,
    val headerGap: Dp,
    val blockGap: Dp,
    val cellTextSize: Int,
    val labelTextSize: Int,
    val headerTextSize: Int,
)

private fun naturalWrappedSizes(cellTextSize: Int): WrappedSizes = WrappedSizes(
    cellWidth = WRAPPED_CELL_WIDTH,
    cellHeight = WRAPPED_CELL_HEIGHT,
    cellGap = WRAPPED_CELL_GAP,
    headerGap = WRAPPED_HEADER_GAP,
    blockGap = WRAPPED_BLOCK_GAP,
    cellTextSize = cellTextSize,
    labelTextSize = WRAPPED_LABEL_SIZE,
    headerTextSize = HEADER_TEXT_SIZE,
)

/**
 * Season blocks whose episode cells flow left to right and wrap, the source's Wrapped
 * chart: a larger cell carrying its episode number in the corner, seasons stacked. A
 * fixed format scales cells and type up to fill the canvas height and spreads the blocks
 * across it, keeping the blocks square to their own proportions where the width allows.
 */
@Suppress("LongMethod")
@Composable
private fun WrappedChart(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    perLine: Int,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    palette: ShareCardPalette,
    ratingSize: ShareRatingSize,
    showAverages: Boolean,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    val cellTextSize = WRAPPED_CELL_TEXT_SIZE + (ratingSize.cellTextSize - DEFAULT_CELL_TEXT_SIZE)
    if (!fill) {
        WrappedChartContent(
            columns = columns,
            rows = rows,
            perLine = perLine,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            showAverages = showAverages,
            sizes = naturalWrappedSizes(cellTextSize),
            spreadBlocks = false,
        )
        return
    }
    BoxWithConstraints(modifier = modifier) {
        val perLineCount = perLine.coerceAtLeast(1)
        val blocks = columns.map { point ->
            val count = minOf(episodeNumbers[point.seasonNumber].orEmpty().size, rows)
            val lines = if (count == 0) 0 else (count + perLineCount - 1) / perLineCount
            lines to count
        }
        val widestLineCells = minOf(
            perLineCount,
            blocks.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1,
        )
        val naturalWidth = WRAPPED_CELL_WIDTH * widestLineCells.toFloat() +
            WRAPPED_CELL_GAP * (widestLineCells - 1).coerceAtLeast(0).toFloat()
        val blockHeights = blocks.map { (lines, _) ->
            WRAPPED_HEADER_LINE_HEIGHT +
                if (lines > 0) {
                    WRAPPED_HEADER_GAP +
                        WRAPPED_CELL_HEIGHT * lines.toFloat() +
                        WRAPPED_CELL_GAP * (lines - 1).coerceAtLeast(0).toFloat()
                } else {
                    0.dp
                }
        }
        val naturalHeight = blockHeights.fold(0.dp) { acc, value -> acc + value } +
            WRAPPED_BLOCK_GAP * (blockHeights.size - 1).coerceAtLeast(0).toFloat()
        val scaleX = if (naturalWidth > 0.dp) {
            (maxWidth.value / naturalWidth.value).coerceIn(1f, FILL_WRAPPED_MAX_WIDTH_SCALE)
        } else {
            1f
        }
        val scaleY = if (naturalHeight > 0.dp) {
            (maxHeight.value / naturalHeight.value).coerceIn(1f, FILL_WRAPPED_MAX_HEIGHT_SCALE)
        } else {
            1f
        }
        val textScale = minOf(scaleX, scaleY).coerceAtMost(FILL_WRAPPED_MAX_TEXT_SCALE)
        WrappedChartContent(
            columns = columns,
            rows = rows,
            perLine = perLine,
            ratings = ratings,
            episodeNumbers = episodeNumbers,
            palette = palette,
            showAverages = showAverages,
            sizes = WrappedSizes(
                cellWidth = WRAPPED_CELL_WIDTH * scaleX,
                cellHeight = WRAPPED_CELL_HEIGHT * scaleY,
                cellGap = WRAPPED_CELL_GAP * scaleX,
                headerGap = WRAPPED_HEADER_GAP * scaleY,
                blockGap = WRAPPED_BLOCK_GAP,
                cellTextSize = (cellTextSize * textScale).roundToInt(),
                labelTextSize = (WRAPPED_LABEL_SIZE * textScale).roundToInt(),
                headerTextSize = (HEADER_TEXT_SIZE * textScale).roundToInt(),
            ),
            spreadBlocks = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Suppress("LongMethod")
@Composable
private fun WrappedChartContent(
    columns: List<SeasonRatingPoint>,
    rows: Int,
    perLine: Int,
    ratings: Map<Int, Map<Int, Double>>,
    episodeNumbers: Map<Int, List<Int>>,
    palette: ShareCardPalette,
    showAverages: Boolean,
    sizes: WrappedSizes,
    spreadBlocks: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = if (spreadBlocks) {
            Arrangement.SpaceEvenly
        } else {
            Arrangement.spacedBy(sizes.blockGap)
        },
    ) {
        columns.forEach { point ->
            val numbers = episodeNumbers[point.seasonNumber].orEmpty()
            val count = minOf(numbers.size, rows)
            Column(verticalArrangement = Arrangement.spacedBy(sizes.headerGap)) {
                Text(
                    text = if (showAverages) {
                        stringResource(
                            R.string.details_share_season_block_avg,
                            point.seasonNumber,
                            RatingFormat.oneDecimal(point.average),
                        )
                    } else {
                        stringResource(R.string.details_share_season_block, point.seasonNumber)
                    },
                    style = TextStyle(
                        fontFamily = PlexArabic,
                        fontSize = sizes.headerTextSize.sp,
                        lineHeight = HEADER_TEXT_LINE_HEIGHT.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primary,
                    ),
                    maxLines = 1,
                )
                val safePerLine = perLine.coerceAtLeast(1)
                for (lineStart in 0 until count step safePerLine) {
                    Row(horizontalArrangement = Arrangement.spacedBy(sizes.cellGap)) {
                        for (pos in lineStart until minOf(lineStart + safePerLine, count)) {
                            val number = numbers.getOrNull(pos)
                            val value = number?.let { ratings[point.seasonNumber]?.get(it) }
                                ?.takeIf { it > 0.0 }
                            val band = siteBandFor(value)
                            if (band != null && number != null) {
                                Box(
                                    modifier = Modifier
                                        .width(sizes.cellWidth)
                                        .height(sizes.cellHeight)
                                        .clip(MaterialTheme.shapes.small)
                                        .background(band.fill),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.details_episode_code, number),
                                        style = TextStyle(
                                            fontFamily = PlexArabic,
                                            fontSize = sizes.labelTextSize.sp,
                                            lineHeight = WRAPPED_LABEL_LINE_HEIGHT.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = band.content.copy(alpha = WRAPPED_LABEL_ALPHA),
                                        ),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(TvSpacing.xxs),
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = RatingFormat.oneDecimal(value ?: 0.0),
                                        style = TextStyle(
                                            fontFamily = PlexArabic,
                                            fontSize = sizes.cellTextSize.sp,
                                            lineHeight = (sizes.cellTextSize + CELL_LINE_EXTRA).sp,
                                            fontWeight = FontWeight.Bold,
                                            color = band.content,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            } else {
                                Spacer(
                                    modifier = Modifier
                                        .width(sizes.cellWidth)
                                        .height(sizes.cellHeight),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Which slice of the series the card draws and how wide the sheet becomes for it.
 * [truncated] is true only past this app's caps ([MAX_SHARE_COLUMNS]/[MAX_SHARE_ROWS]);
 * the source grows unbounded, so the caps — and the sheet's note naming the counts shown —
 * are this app's addition for export sanity, never a shrink: cells keep their size.
 * The inverted grid counts episodes as columns; the wrapped chart flows [wrappedPerLine]
 * cells per line inside a widened sheet.
 */
internal data class ShareChartLayout(
    val shownColumns: Int,
    val shownRows: Int,
    val truncated: Boolean,
    val cardWidth: Dp,
    val wrappedPerLine: Int,
)

/** The card for a series of [columnCount] seasons × [rowCount] episodes in its longest season. */
@Suppress("CyclomaticComplexMethod")
internal fun shareChartLayout(
    columnCount: Int,
    rowCount: Int,
    posterLayout: SharePosterLayout = SharePosterLayout.LEFT,
    chartStyle: ShareChartStyle = ShareChartStyle.GRID,
    invert: Boolean = false,
    showAverages: Boolean = true,
): ShareChartLayout {
    val shownColumns = columnCount.coerceIn(0, MAX_SHARE_COLUMNS)
    val shownRows = rowCount.coerceIn(0, MAX_SHARE_ROWS)
    val perLine = if (chartStyle == ShareChartStyle.WRAPPED) {
        minOf(WRAPPED_MAX_PER_LINE, shownRows).coerceAtLeast(1)
    } else {
        0
    }
    val cellSpan = if (invert && chartStyle == ShareChartStyle.GRID) shownRows else shownColumns
    val avgExtra = if (invert && showAverages && chartStyle == ShareChartStyle.GRID) {
        AVG_COLUMN_WIDTH + CHART_CELL_GAP_X
    } else {
        0.dp
    }
    val cellsWidth = (CHART_CELL_WIDTH + CHART_CELL_GAP_X) * cellSpan - CHART_CELL_GAP_X
    val cardWidth = when {
        chartStyle == ShareChartStyle.WRAPPED -> when (posterLayout) {
            SharePosterLayout.LEFT -> WRAPPED_LEFT_BASE + WRAPPED_PITCH * perLine
            SharePosterLayout.TOP -> maxOf(TOP_CARD_MIN_WIDTH, WRAPPED_INNER_BASE + WRAPPED_PITCH * perLine)
            SharePosterLayout.BACKGROUND -> maxOf(
                BACKGROUND_CARD_MIN_WIDTH,
                WRAPPED_INNER_BASE + WRAPPED_PITCH * perLine,
            )
        }
        posterLayout == SharePosterLayout.LEFT ->
            maxOf(SHARE_CARD_MIN_WIDTH, LEFT_GRID_BASE + cellsWidth + avgExtra)
        posterLayout == SharePosterLayout.TOP ->
            maxOf(TOP_CARD_MIN_WIDTH, INNER_GRID_BASE + cellsWidth + avgExtra)
        else -> maxOf(BACKGROUND_CARD_MIN_WIDTH, INNER_GRID_BASE + cellsWidth + avgExtra)
    }
    return ShareChartLayout(
        shownColumns = shownColumns,
        shownRows = shownRows,
        truncated = shownColumns < columnCount || shownRows < rowCount,
        cardWidth = cardWidth,
        wrappedPerLine = perLine,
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

internal val SHARE_CARD_PADDING = 12.dp
internal val COLUMN_GAP = 20.dp
private val LEFT_COLUMN_WIDTH = 140.dp
private val POSTER_HEIGHT = 210.dp
private const val POSTER_PLACEHOLDER_ALPHA = 0.08f
private val BRAND_ICON_SIZE = 20.dp
private const val LEFT_POSTER_FILL_SHARE = 0.12f
private val LEFT_POSTER_FILL_MAX_EXTRA = 60.dp
private const val BRAND_ICON_TEXT = "TV"
private const val BRAND_ICON_TEXT_SIZE = 8

private val TOP_CARD_MIN_WIDTH = 400.dp
private val BACKGROUND_CARD_MIN_WIDTH = 640.dp
private val BACKGROUND_MIN_HEIGHT = 360.dp
private val BG_LOGO_HEIGHT = 44.dp
private val BG_LOGO_MAX_WIDTH = 280.dp
private val TOP_BANNER_HEIGHT = 100.dp
private val TOP_POSTER_WIDTH = 80.dp
private val TOP_POSTER_HEIGHT = 120.dp
private val TOP_FADE_HEIGHT = 72.dp
private const val TOP_FILL_HEADER_SHARE = 0.35f
private val TOP_FILL_HEADER_MAX_EXTRA = 180.dp
private const val TOP_FILL_POSTER_MAX_SCALE = 1.7f
private const val TOP_OVERLAP_DIVISOR = 3
private val TOP_TEXT_GAP = 2.dp
private const val TOP_TITLE_LINES = 2
private const val BANNER_PLACEHOLDER_ALPHA = 0.22f
private const val SCRIM_TOP_ALPHA = 0.45f
private const val SCRIM_BOTTOM_ALPHA = 0.72f

private val CHART_CELL_WIDTH = 52.dp
private val CHART_CELL_HEIGHT = 32.dp
private val CHART_CELL_GAP_X = 4.dp
private val CHART_ROW_GAP = 6.dp
private val FILL_MAX_CELL_WIDTH = 72.dp
private val FILL_MAX_CELL_HEIGHT = 64.dp
private const val FILL_TEXT_MAX_SCALE = 1.5f
private val EPISODE_LABEL_WIDTH = 36.dp
private val HEADER_ROW_HEIGHT = 20.dp
private val AVG_TOP_GAP = 18.dp
private val AVG_BOTTOM_GAP = 6.dp
private val AVG_ROW_HEIGHT = 29.dp
private val AVG_BAR_HEIGHT = 4.dp
private val AVG_COLUMN_WIDTH = 106.dp
private const val AVG_LABEL_SIZE = 10
private const val AVG_LABEL_LINE_HEIGHT = 12
private const val AVG_TEXT_SIZE = 18
private const val AVG_TEXT_LINE_HEIGHT = 21
private val LEFT_GRID_BASE =
    SHARE_CARD_PADDING * 2 + LEFT_COLUMN_WIDTH + COLUMN_GAP + EPISODE_LABEL_WIDTH + CHART_CELL_GAP_X
private val INNER_GRID_BASE = SHARE_CARD_PADDING * 2 + EPISODE_LABEL_WIDTH + CHART_CELL_GAP_X

private val WRAPPED_CELL_WIDTH = 60.dp
private val WRAPPED_CELL_HEIGHT = 54.dp
private val WRAPPED_CELL_GAP = 6.dp
private val WRAPPED_PITCH = WRAPPED_CELL_WIDTH + WRAPPED_CELL_GAP
private val WRAPPED_BLOCK_GAP = 16.dp
private val WRAPPED_HEADER_GAP = 6.dp
private val WRAPPED_HEADER_LINE_HEIGHT = 20.dp
private const val FILL_WRAPPED_MAX_WIDTH_SCALE = 1.5f
private const val FILL_WRAPPED_MAX_HEIGHT_SCALE = 2.2f
private const val FILL_WRAPPED_MAX_TEXT_SCALE = 1.5f
private val WRAPPED_LEFT_BASE =
    SHARE_CARD_PADDING * 2 + LEFT_COLUMN_WIDTH + COLUMN_GAP + SHARE_CARD_PADDING * 2 - CHART_ROW_GAP
private val WRAPPED_INNER_BASE = SHARE_CARD_PADDING * 4 - CHART_ROW_GAP
private const val WRAPPED_MAX_PER_LINE = 10
private const val WRAPPED_CELL_TEXT_SIZE = 28
private const val WRAPPED_LABEL_SIZE = 9
private const val WRAPPED_LABEL_LINE_HEIGHT = 11
private const val WRAPPED_LABEL_ALPHA = 0.85f

private const val MAX_SHARE_COLUMNS = 16
private const val MAX_SHARE_ROWS = 31

private val LEGEND_DOT_SIZE = 12.dp
private val LEGEND_ITEM_PADDING_X = 6.dp
private val LEGEND_CHART_GAP = 20.dp
private const val BG_TITLE_LINES = 2
private const val BG_TEXT_SHADOW_ALPHA = 0.55f
private const val BG_TEXT_SHADOW_OFFSET_Y = 2f
private const val BG_TEXT_SHADOW_BLUR = 6f

/** The score star's edge as a share of its number's text size, so the row stays balanced. */
private const val STAR_TEXT_RATIO = 0.9f
private const val SCORE_TEXT_SIZE = 20
private const val SCORE_LINE_EXTRA = 4
private const val CELL_LINE_EXTRA = 5
private const val TOP_SCORE_TEXT_SIZE = 17
private const val HEADER_TEXT_SIZE = 14
private const val HEADER_TEXT_LINE_HEIGHT = 17
private const val DEFAULT_CELL_TEXT_SIZE = 23
private const val SMALL_CELL_TEXT_SIZE = 21

// 25, not 27: at 27 the digits nearly touch a 52dp cell's edges in the large preview.
private const val LARGE_CELL_TEXT_SIZE = 25
private const val YEAR_LENGTH = 4
private const val YEAR_SEPARATOR = " - "
