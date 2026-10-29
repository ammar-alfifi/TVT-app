package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/**
 * One episode's score as a solid rating-bucket cell. The matrix feeds it from the side; the
 * season strip feeds it a wide cell with the episode number printed inside.
 */
@Suppress("LongParameterList")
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
) {
    val value = rating?.value?.takeIf { it > 0.0 }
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
        formatScore(value ?: 0.0),
    )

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
                text = value?.let { formatScore(it) }
                    ?: stringResource(R.string.details_ratings_unrated_short),
                style = scoreStyle,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/** Western digits everywhere (MODIFICATIONS §4.5) — e.g. `8.25`, `9.0`. */
internal fun formatScore(value: Double): String = String.format(Locale.US, "%.1f", value)
