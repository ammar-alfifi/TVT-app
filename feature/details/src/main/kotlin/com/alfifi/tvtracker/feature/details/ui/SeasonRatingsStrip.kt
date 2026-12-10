package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * One season of the all-seasons matrix, rotated: episodes run left→right as wide, tappable cells.
 * The same bucket colours and scores as the overview, so a season is literally a zoom of it.
 *
 * [model] carries the title line (with the season average), the empty-season line and the cells.
 */
@Composable
fun SeasonRatingsStrip(
    model: SeasonStripModel,
    onOpenEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Text(
            text = model.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = TvSpacing.md),
        )
        val emptyLabel = model.emptyLabel
        if (emptyLabel != null) {
            Text(
                text = emptyLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvSpacing.md),
            )
            return@Column
        }
        RatingsGrid(
            cells = model.cells,
            onOpenEpisode = onOpenEpisode,
        )
    }
}

@Composable
private fun RatingsGrid(
    cells: List<RatingCellModel>,
    onOpenEpisode: (Int) -> Unit,
) {
    // Episodes run left→right like a timeline, independent of the Arabic UI direction.
    // The grid is lazy (ANIME_SUPPORT Card 6): a 197-episode season composes only its visible
    // rows inside a bounded viewport; every cell stays reachable by scrolling, with no cap.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md),
        ) {
            if (cells.isEmpty()) return@BoxWithConstraints
            val columns = minOf(STRIP_COLUMNS, cells.size)
            val cellWidth = minOf(
                (maxWidth - STRIP_CELL_SPACING * (columns - 1)) / columns,
                STRIP_MAX_CELL_WIDTH,
            )
            val rowCount = (cells.size + columns - 1) / columns
            val totalHeight = STRIP_CELL_HEIGHT * rowCount + STRIP_CELL_SPACING * (rowCount - 1).coerceAtLeast(0)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.height(minOf(totalHeight, STRIP_VIEWPORT_HEIGHT)),
                horizontalArrangement = Arrangement.spacedBy(STRIP_CELL_SPACING),
                verticalArrangement = Arrangement.spacedBy(STRIP_CELL_SPACING),
            ) {
                items(cells, key = { it.episodeNumber }) { cell ->
                    EpisodeRatingCell(
                        cell = cell,
                        onClick = { onOpenEpisode(cell.episodeNumber) },
                        scoreStyle = MaterialTheme.typography.titleLarge,
                        width = cellWidth,
                        height = STRIP_CELL_HEIGHT,
                        cornerRadius = STRIP_CELL_RADIUS,
                    )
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

/** The strip's own viewport: rows beyond it stay reachable by scrolling, never composed early. */
private val STRIP_VIEWPORT_HEIGHT = 600.dp
