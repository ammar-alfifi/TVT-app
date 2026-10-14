package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.details.R

/**
 * Compact 5-star rating control on the web's default personal scale (0–5). Tapping the active
 * star clears the rating. Half-star granularity follows with the rating-scale setting (Stage 8).
 */
@Composable
fun RatingStars(
    rating: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = STAR_BUTTON_SIZE,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (index in 1..STAR_COUNT) {
            val filled = (rating ?: 0.0) >= index
            IconButton(
                onClick = { onSelect(if (rating?.toInt() == index) null else index.toDouble()) },
                modifier = Modifier.size(starSize),
            ) {
                Icon(
                    imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = stringResource(R.string.details_rate),
                    tint = if (filled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier.size(starSize * ICON_RATIO),
                )
            }
        }
        if (rating != null) {
            IconButton(
                onClick = { onSelect(null) },
                modifier = Modifier.size(starSize),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.details_rating_clear),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(starSize * ICON_RATIO),
                )
            }
        }
    }
}

private const val STAR_COUNT = 5
private const val ICON_RATIO = 0.72f
private val STAR_BUTTON_SIZE = 34.dp
