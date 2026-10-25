package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.RatingStars
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/**
 * The details screen's personal rating control: the shared five-star run with this screen's
 * wording. A title and its episodes share it, so the scale and the fill can never drift apart.
 */
@Composable
internal fun RatingControl(
    rating: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = 38.dp,
) {
    RatingStars(
        rating = rating,
        onSelect = onSelect,
        modifier = modifier,
        starSize = starSize,
        contentDescription = rating?.let { value ->
            stringResource(R.string.details_rating_value, String.format(Locale.US, "%.2f", value))
        } ?: stringResource(R.string.details_rating_none),
        clearContentDescription = stringResource(R.string.details_rating_clear),
    )
}
