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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/**
 * One episode's score as a solid rating-bucket cell. The matrix feeds it from the side; the
 * season strip feeds it a wide cell with the episode number printed inside.
 */
@Composable
internal fun EpisodeRatingCell(
    rating: RatingValue?,
    seasonNumber: Int,
    episodeNumber: Int,
    onClick: () -> Unit,
    scoreStyle: TextStyle,
    modifier: Modifier = Modifier,
    buckets: List<RatingBucket> = defaultRatingBuckets(),
    width: Dp = 46.dp,
    height: Dp = 38.dp,
    cornerRadius: Dp = 8.dp,
    showEpisodeLabel: Boolean = false,
    myRating: Double? = null,
) {
    val value = rating?.value?.takeIf { it > 0.0 }
    val mine = myRating != null
    // A cell with no community score still shows the score you gave it: "—" next to your own star
    // would claim the episode is unrated.
    val shown = value ?: myRating
    val bucket = bucketFor(value, buckets)
    val contentColor = bucket?.contentColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    val description = stringResource(
        if (value == null) {
            R.string.details_ratings_matrix_cell_unrated
        } else {
            R.string.details_ratings_matrix_cell
        },
        seasonNumber.toString(),
        episodeNumber.toString(),
        formatScore(shown ?: 0.0),
    ) + if (mine) ARABIC_COMMA + stringResource(R.string.details_ratings_cell_yours) else ""

    Surface(
        onClick = onClick,
        color = bucket?.color ?: MaterialTheme.colorScheme.surfaceVariant,
        contentColor = contentColor,
        shape = RoundedCornerShape(cornerRadius),
        modifier = modifier
            .size(width = width, height = height)
            .semantics { contentDescription = description },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (showEpisodeLabel) {
                Text(
                    text = stringResource(R.string.details_episode_code, episodeNumber),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 6.dp, top = 5.dp),
                )
            }
            Text(
                text = shown?.let { formatScore(it) }
                    ?: stringResource(R.string.details_ratings_unrated_short),
                style = scoreStyle,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
            // The cell's colour and score are IMDb's; this star is the only sign the row is also
            // yours, so it stays visible on every band.
            if (mine) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = TvSpacing.xxs, top = TvSpacing.xxs)
                        .size(MINE_STAR_SIZE),
                )
            }
        }
    }
}

/** Separates the cell's announcement from the "yours" addendum. */
private const val ARABIC_COMMA = "، "

/** Small enough to sit in a cell's corner without touching the score. */
private val MINE_STAR_SIZE = 10.dp

/** Western digits everywhere (MODIFICATIONS §4.5) — e.g. `8.25`, `9.0`. */
internal fun formatScore(value: Double): String = String.format(Locale.US, "%.1f", value)
