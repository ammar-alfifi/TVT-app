package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The show's episode ratings as one solidly-coloured matrix — seasons across the top (S1…Sn),
 * episodes down the side (E1…En), one cell per episode carrying its score in bold. The peaks and
 * dips of a whole series in a single glance (Series Graph's grid language, MODIFICATIONS §4.4).
 * Tapping a season header focuses that season; tapping a cell opens its episode.
 *
 * The matrix is a chart, not prose: it always reads left→right (S1 on the left) — like the
 * reference app — even on RTL locales.
 *
 * Size comes from [fitRatingsGrid] under [MATRIX_GRID_SPEC]: the preferred 46×38-dp cells hold
 * while the whole series fits the width bound and [MATRIX_MAX_HEIGHT]. The width bound is the
 * larger of the available width and [MATRIX_MAX_WIDTH], so an ordinary series (Game of Thrones:
 * 8 seasons) keeps its full-size cells and scrolls sideways a little instead of being shrunk to
 * the phone's width; past that bound the cells, spacing and text shrink axis by axis so a long
 * series still fits one screenful of content. Only a series too large even at the spec's
 * minimums keeps the scrolling viewport, now at those minimum cell sizes — rows are still lazy,
 * so only the visible window composes, and no row is ever cut from the model.
 */
@Composable
fun RatingsMatrix(
    model: MatrixModel,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            val maxHeight = if (maxHeight == Dp.Infinity) {
                MATRIX_MAX_HEIGHT
            } else {
                minOf(maxHeight, MATRIX_MAX_HEIGHT)
            }
            MatrixGrid(
                model = model,
                maxWidth = maxOf(maxWidth, MATRIX_MAX_WIDTH),
                maxHeight = maxHeight,
                onSeasonClick = onSeasonClick,
                onEpisodeClick = onEpisodeClick,
            )
        }
    }
}

@Composable
private fun MatrixGrid(
    model: MatrixModel,
    maxWidth: Dp,
    maxHeight: Dp,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
) {
    val fit = fitRatingsGrid(
        countAcross = model.columns.size,
        countDown = model.rowLabels.size,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
        spec = MATRIX_GRID_SPEC,
    )
    val horizontalState = rememberScrollState()
    // Scaled once here, outside the lazy items: a cell only places the style it is given.
    val titleStyle = MaterialTheme.typography.titleMedium
    val scoreStyle = remember(titleStyle, fit.textScale) { titleStyle.scaledBy(fit.textScale) }
    val seasonStyle = MaterialTheme.typography.labelMedium
    val headerStyle = remember(seasonStyle, fit.scaleX) { seasonStyle.scaledBy(fit.scaleX) }
    val episodeStyle = MaterialTheme.typography.labelSmall
    val labelStyle = remember(episodeStyle, fit.scaleY) { episodeStyle.scaledBy(fit.scaleY) }
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .height(minOf(fit.totalHeight, maxHeight)),
        verticalArrangement = Arrangement.spacedBy(fit.spacingY),
    ) {
        item(key = "header") {
            MatrixHeaderRow(
                model = model,
                fit = fit,
                headerStyle = headerStyle,
                horizontalState = horizontalState,
                onSeasonClick = onSeasonClick,
            )
        }
        items(items = model.rowLabels.withIndex().toList(), key = { it.index }) { (index, label) ->
            MatrixRow(
                model = model,
                index = index,
                label = label,
                fit = fit,
                labelStyle = labelStyle,
                scoreStyle = scoreStyle,
                horizontalState = horizontalState,
                onEpisodeClick = onEpisodeClick,
            )
        }
    }
}

@Composable
private fun MatrixRow(
    model: MatrixModel,
    index: Int,
    label: String,
    fit: RatingsGridFit,
    labelStyle: TextStyle,
    scoreStyle: TextStyle,
    horizontalState: androidx.compose.foundation.ScrollState,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
    ) {
        EpisodeLabel(label = label, fit = fit, labelStyle = labelStyle)
        Row(
            horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
            modifier = Modifier.horizontalScroll(horizontalState),
        ) {
            model.columns.forEach { column ->
                val cell = column.cells.getOrNull(index)
                if (cell != null && cell.present) {
                    EpisodeRatingCell(
                        cell = cell,
                        onClick = { onEpisodeClick(column.seasonNumber, cell.episodeNumber) },
                        scoreStyle = scoreStyle,
                        width = fit.cellWidth,
                        height = fit.cellHeight,
                        cornerRadius = fit.cornerRadius,
                        fontScale = fit.textScale,
                    )
                } else {
                    Spacer(modifier = Modifier.size(fit.cellWidth, fit.cellHeight))
                }
            }
        }
    }
}

@Composable
private fun MatrixHeaderRow(
    model: MatrixModel,
    fit: RatingsGridFit,
    headerStyle: TextStyle,
    horizontalState: androidx.compose.foundation.ScrollState,
    onSeasonClick: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
    ) {
        Spacer(modifier = Modifier.width(fit.labelWidth))
        Row(
            horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
            modifier = Modifier.horizontalScroll(horizontalState),
        ) {
            model.columns.forEach { column ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(fit.cellWidth)
                        .height(fit.headerHeight)
                        .clickable { onSeasonClick(column.seasonNumber) },
                ) {
                    Text(
                        text = column.label,
                        style = headerStyle,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeLabel(label: String, fit: RatingsGridFit, labelStyle: TextStyle, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(fit.labelWidth)
            .height(fit.cellHeight),
    ) {
        Text(
            text = label,
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The same typography at a fitted size; an unspecified size (never in Material defaults) is kept. */
private fun TextStyle.scaledBy(scale: Float): TextStyle =
    if (scale == 1f || fontSize == androidx.compose.ui.unit.TextUnit.Unspecified) {
        this
    } else {
        copy(fontSize = fontSize * scale)
    }

// Cells, the episode labels and the empty cells of shorter seasons all take the fitted sizes, so
// a label always sits level with its row: one row is exactly cellHeight + spacingY tall.
internal val MATRIX_GRID_SPEC = RatingsGridSpec(
    preferredCellWidth = 46.dp,
    preferredCellHeight = 38.dp,
    preferredSpacingX = 6.dp,
    preferredSpacingY = 6.dp,
    preferredLabelWidth = 28.dp,
    preferredHeaderHeight = 24.dp,
    preferredCornerRadius = 8.dp,
    minimumCellWidth = 12.dp,
    minimumCellHeight = 12.dp,
    minimumSpacing = 2.dp,
    minimumLabelWidth = 20.dp,
    minimumHeaderHeight = 16.dp,
)

/**
 * The width a series may occupy at full cell size before shrinking starts: wider than a phone
 * screen, so ordinary series are never shrunk to fit one — they scroll sideways at 46-dp cells
 * instead. On a wider screen the available width wins and nothing scrolls.
 */
private val MATRIX_MAX_WIDTH = 600.dp

/**
 * The height bound a whole series must fit within before its rows shrink: large enough that
 * ordinary series keep full-size rows, and the cap of the scroll viewport when even the
 * minimum cells cannot fit inside it.
 */
private val MATRIX_MAX_HEIGHT = 960.dp
