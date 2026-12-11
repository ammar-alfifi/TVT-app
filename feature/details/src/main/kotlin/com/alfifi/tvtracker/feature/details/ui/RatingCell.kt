package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * One episode's score as a solid rating-bucket cell. The matrix feeds it from the side; the
 * season strip feeds it a wide cell with the episode number printed inside.
 *
 * Everything it shows is already decided by [RatingCellModel] — this function only places the
 * values, so measuring/placing a cell costs no formatting, no `stringResource` and no band scan.
 * [fontScale] is the grid fit's text scale: a shrunk grid shrinks the in-cell label and star with
 * it, so they never outgrow the cell around them. The score itself arrives already scaled in
 * [scoreStyle].
 */
@Composable
internal fun EpisodeRatingCell(
    cell: RatingCellModel,
    onClick: () -> Unit,
    scoreStyle: TextStyle,
    modifier: Modifier = Modifier,
    width: Dp = 46.dp,
    height: Dp = 38.dp,
    cornerRadius: Dp = 8.dp,
    fontScale: Float = 1f,
) {
    val contentColor = cell.band?.contentColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall
    val scaledLabelStyle = if (fontScale == 1f) {
        labelStyle
    } else {
        labelStyle.copy(fontSize = labelStyle.fontSize * fontScale)
    }

    Surface(
        onClick = onClick,
        color = cell.band?.color ?: MaterialTheme.colorScheme.surfaceVariant,
        contentColor = contentColor,
        shape = RoundedCornerShape(cornerRadius),
        modifier = modifier
            .size(width = width, height = height)
            .semantics { contentDescription = cell.description },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            cell.episodeLabel?.let { label ->
                Text(
                    text = label,
                    style = scaledLabelStyle,
                    color = contentColor.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = EPISODE_LABEL_PADDING * fontScale,
                            top = EPISODE_LABEL_PADDING * fontScale,
                        ),
                )
            }
            Text(
                text = cell.scoreText,
                style = scoreStyle,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
            // The cell's colour and score are IMDb's; this star is the only sign the row is also
            // yours, so it stays visible on every band.
            if (cell.mine) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = TvSpacing.xxs, top = TvSpacing.xxs)
                        .size((MINE_STAR_SIZE * fontScale).coerceAtLeast(MIN_MINE_STAR_SIZE)),
                )
            }
        }
    }
}

/** Small enough to sit in a cell's corner without touching the score. */
private val MINE_STAR_SIZE = 10.dp
private val MIN_MINE_STAR_SIZE = 6.dp
private val EPISODE_LABEL_PADDING = 6.dp
