package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R

/**
 * The share-card preview: the exact bitmap the image share will send, shown scaled down.
 * What the sender sees is what the recipient gets — one renderer, no capture step.
 */
@Composable
internal fun ShareProfileCard(bitmap: Bitmap, modifier: Modifier = Modifier) {
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = modifier
            .width(CARD_PREVIEW_WIDTH)
            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
            .clip(RoundedCornerShape(CARD_CORNER_RADIUS)),
    )
}

/**
 * The one sentence under the name on the exported card: what this profile actually did, in
 * words a friend reads in two seconds. Ratings count even when the watched flag was never
 * set, and a profile that did nothing yet says so plainly instead of printing zeros.
 */
@Composable
internal fun shareCardSentence(state: ProfileUiState): String {
    val watched = state.stats.watched
    val rated = state.stats.rated
    return when {
        watched > 0 && rated > 0 -> stringResource(R.string.share_sentence_both, watched, rated)
        rated > 0 -> pluralStringResource(R.plurals.share_sentence_rated, rated, rated)
        watched > 0 -> pluralStringResource(R.plurals.share_sentence_watched, watched, watched)
        else -> stringResource(R.string.share_sentence_empty)
    }
}

private val CARD_PREVIEW_WIDTH = 320.dp
private val CARD_CORNER_RADIUS = 20.dp
