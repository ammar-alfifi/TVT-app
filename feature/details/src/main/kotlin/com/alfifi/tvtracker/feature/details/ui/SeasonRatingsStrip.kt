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
import androidx.compose.runtime.remember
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
    // Cell size comes from fitRatingsGrid under STRIP_GRID_SPEC (the same rule as the matrix):
    // a long season's rows shrink inside STRIP_MAX_HEIGHT so the whole season shows at once.
    // Only a season too large even at the minimum row height keeps a scrolling viewport — the
    // grid stays lazy, so only its visible rows compose and every cell stays reachable.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md),
        ) {
            if (cells.isEmpty()) return@BoxWithConstraints
            val columns = minOf(STRIP_COLUMNS, cells.size)
            val rowCount = (cells.size + columns - 1) / columns
            val fit = fitRatingsGrid(
                countAcross = columns,
                countDown = rowCount,
                maxWidth = maxWidth,
                maxHeight = STRIP_MAX_HEIGHT,
                spec = STRIP_GRID_SPEC,
            )
            val titleStyle = MaterialTheme.typography.titleLarge
            val scoreStyle = remember(titleStyle, fit.textScale) {
                if (fit.textScale == 1f) titleStyle else titleStyle.copy(fontSize = titleStyle.fontSize * fit.textScale)
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.height(minOf(fit.totalHeight, STRIP_MAX_HEIGHT)),
                horizontalArrangement = Arrangement.spacedBy(fit.spacingX),
                verticalArrangement = Arrangement.spacedBy(fit.spacingY),
            ) {
                items(cells, key = { it.episodeNumber }) { cell ->
                    EpisodeRatingCell(
                        cell = cell,
                        onClick = { onOpenEpisode(cell.episodeNumber) },
                        scoreStyle = scoreStyle,
                        width = fit.cellWidth,
                        height = fit.cellHeight,
                        cornerRadius = fit.cornerRadius,
                        fontScale = fit.textScale,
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

internal val STRIP_GRID_SPEC = RatingsGridSpec(
    preferredCellWidth = STRIP_MAX_CELL_WIDTH,
    preferredCellHeight = STRIP_CELL_HEIGHT,
    preferredSpacingX = STRIP_CELL_SPACING,
    preferredSpacingY = STRIP_CELL_SPACING,
    preferredLabelWidth = 0.dp,
    preferredHeaderHeight = 0.dp,
    preferredCornerRadius = STRIP_CELL_RADIUS,
    minimumCellWidth = 48.dp,
    minimumCellHeight = 30.dp,
    minimumSpacing = 3.dp,
    minimumLabelWidth = 0.dp,
    minimumHeaderHeight = 0.dp,
)

/** The strip's bound: rows shrink to fit inside it; beyond the minimums it caps the viewport. */
private val STRIP_MAX_HEIGHT = 960.dp
