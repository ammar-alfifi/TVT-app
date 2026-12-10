package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The show's episode ratings as one solidly-coloured matrix — seasons across the top (S1…Sn),
 * episodes down the side (E1…En), one cell per episode carrying its score in bold. The peaks and
 * dips of a whole series in a single glance (Series Graph's grid language, MODIFICATIONS §4.4).
 * Tapping a season header focuses that season; tapping a cell opens its episode.
 *
 * Rows are lazy (ANIME_SUPPORT Card 6): the old eager column composed every cell of every
 * season at once and the model silently capped the matrix at 60 rows. Now only the visible
 * window composes, every episode is reachable by scrolling, and no row is ever cut.
 * The matrix is a chart, not prose: it always reads left→right (S1 on the left) — like the
 * reference app — even on RTL locales.
 */
@Composable
fun RatingsMatrix(
    model: MatrixModel,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val horizontalState = rememberScrollState()
        val totalHeight = HEADER_HEIGHT + (CELL_HEIGHT + CELL_SPACING) * model.rowLabels.size
        LazyColumn(
            modifier = modifier
                .fillMaxWidth()
                .height(minOf(totalHeight, MATRIX_VIEWPORT_HEIGHT)),
            verticalArrangement = Arrangement.spacedBy(CELL_SPACING),
        ) {
            item(key = "header") {
                MatrixHeaderRow(
                    model = model,
                    horizontalState = horizontalState,
                    onSeasonClick = onSeasonClick,
                )
            }
            items(items = model.rowLabels.withIndex().toList(), key = { it.index }) { (index, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EpisodeLabel(label = label)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CELL_SPACING),
                        modifier = Modifier.horizontalScroll(horizontalState),
                    ) {
                        model.columns.forEach { column ->
                            val cell = column.cells.getOrNull(index)
                            if (cell != null && cell.present) {
                                EpisodeRatingCell(
                                    cell = cell,
                                    onClick = { onEpisodeClick(column.seasonNumber, cell.episodeNumber) },
                                    scoreStyle = MaterialTheme.typography.titleMedium,
                                    width = CELL_WIDTH,
                                    height = CELL_HEIGHT,
                                )
                            } else {
                                Spacer(modifier = Modifier.size(CELL_WIDTH, CELL_HEIGHT))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixHeaderRow(
    model: MatrixModel,
    horizontalState: androidx.compose.foundation.ScrollState,
    onSeasonClick: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(modifier = Modifier.width(LABEL_WIDTH))
        Row(
            horizontalArrangement = Arrangement.spacedBy(CELL_SPACING),
            modifier = Modifier.horizontalScroll(horizontalState),
        ) {
            model.columns.forEach { column ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(CELL_WIDTH)
                        .height(HEADER_HEIGHT)
                        .clickable { onSeasonClick(column.seasonNumber) },
                ) {
                    Text(
                        text = column.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeLabel(label: String, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(LABEL_WIDTH)
            .height(CELL_HEIGHT),
    ) {
        Text(
            text = label,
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

/** The matrix's own viewport: rows beyond it stay reachable by scrolling, never composed early. */
private val MATRIX_VIEWPORT_HEIGHT = 600.dp
