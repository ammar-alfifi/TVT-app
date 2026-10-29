package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.ui.component.RatingStars
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/**
 * The episode's personal record, built exactly like the list item sheet: a like toggle, one
 * 10-point scale drawn as five stars (each a full 48dp target), a short review and the two exits.
 *
 * The sheet is a draft: nothing is written until «حفظ», so a changed mind costs nothing, and
 * «إزالة التقييم» asks before dropping the rating and review — the like survives both.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeRatingSheet(
    episode: EpisodeItem,
    initialRating: Double?,
    initialLiked: Boolean,
    initialReview: String?,
    onDismiss: () -> Unit,
    onSave: (rating: Double?, isLiked: Boolean, review: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var rating by remember(episode.episodeId) {
        mutableFloatStateOf(initialRating?.toFloat() ?: 0f)
    }
    var liked by remember(episode.episodeId) { mutableStateOf(initialLiked) }
    var review by remember(episode.episodeId) { mutableStateOf(initialReview.orEmpty()) }
    var confirmClear by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SHEET_SIDE_PADDING)
                .padding(bottom = SHEET_SIDE_PADDING),
            verticalArrangement = Arrangement.spacedBy(SHEET_ITEM_SPACING),
        ) {
            EpisodeSheetHeader(episode)
            EpisodeLikeToggle(liked = liked, onToggle = { liked = !liked })
            EpisodeStars(rating = rating, onRatingChange = { rating = it })
            EpisodeRatingValue(rating)
            EpisodeReviewField(review = review, onValueChange = { review = it })
            EpisodeSheetActions(
                onClear = { confirmClear = true },
                onSave = {
                    onSave(
                        RatingScale.normalize(rating.toDouble())?.takeIf { it > 0.0 },
                        liked,
                        review.trim().takeIf { it.isNotEmpty() },
                    )
                },
            )
        }
    }

    if (confirmClear) {
        ClearEpisodeRatingDialog(
            onCancel = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                // The favorite flag survives: clearing a rating is not un-favoriting the episode.
                onSave(null, liked, null)
            },
        )
    }
}

@Composable
private fun EpisodeSheetHeader(episode: EpisodeItem) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(
                R.string.details_rating_prompt_episode,
                episode.seasonNumber,
                episode.episodeNumber,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        episode.name?.takeIf { it.isNotBlank() }?.let { name ->
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EpisodeRatingValue(rating: Float) {
    Text(
        text = stringResource(
            R.string.details_episode_rating_value,
            String.format(
                Locale.US,
                "%.1f",
                RatingScale.display(rating.toDouble(), RatingScale.WEB_SCALE),
            ),
        ),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun EpisodeReviewField(review: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = review,
        onValueChange = { if (it.length <= MAX_REVIEW) onValueChange(it) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        maxLines = 4,
        label = { Text(text = stringResource(R.string.details_episode_review_hint)) },
        supportingText = {
            Text(
                text = stringResource(
                    R.string.details_episode_review_counter,
                    review.length,
                    MAX_REVIEW,
                ),
            )
        },
    )
}

@Composable
private fun EpisodeSheetActions(onClear: () -> Unit, onSave: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SHEET_ITEM_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onClear,
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET),
        ) { Text(text = stringResource(R.string.details_rating_clear)) }
        Box(modifier = Modifier.weight(1f))
        Button(
            onClick = onSave,
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET),
        ) { Text(text = stringResource(R.string.details_episode_save)) }
    }
}

@Composable
private fun ClearEpisodeRatingDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(text = stringResource(R.string.details_episode_clear_title)) },
        text = { Text(text = stringResource(R.string.details_episode_clear_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.details_rating_clear))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(text = stringResource(R.string.details_cancel))
            }
        },
    )
}

/** The like state is a labelled toggle, not a colour change on an icon. */
@Composable
private fun EpisodeLikeToggle(liked: Boolean, onToggle: () -> Unit) {
    val description = stringResource(R.string.details_episode_like_toggle)
    Row(
        modifier = Modifier
            .heightIn(min = MIN_TOUCH_TARGET)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET)) {
            Icon(
                imageVector = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = null,
                tint = if (liked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = stringResource(R.string.details_episode_liked),
                style = MaterialTheme.typography.labelLarge,
                color = if (liked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(start = SHEET_ITEM_SPACING),
            )
        }
    }
}

/**
 * The sheet's star run: the shared control at a 48dp target, no tap-to-clear (clearing has its
 * own confirmed exit) and the same accessibility step actions the list sheet offers.
 */
@Composable
private fun EpisodeStars(rating: Float, onRatingChange: (Float) -> Unit) {
    val scale = RatingScale.WEB_SCALE
    val step = RatingScale.stepFor(scale).toFloat()
    val valueDescription = stringResource(
        R.string.details_episode_rating_value,
        String.format(Locale.US, "%.1f", RatingScale.display(rating.toDouble(), scale)),
    )
    val increase = stringResource(R.string.details_episode_rating_increase)
    val decrease = stringResource(R.string.details_episode_rating_decrease)
    RatingStars(
        rating = rating.toDouble(),
        onSelect = { onRatingChange(it?.toFloat() ?: 0f) },
        starSize = MIN_TOUCH_TARGET,
        showClear = false,
        contentDescription = valueDescription,
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(increase) {
                    onRatingChange((rating + step).coerceAtMost(RatingScale.MAX.toFloat()))
                    true
                },
                CustomAccessibilityAction(decrease) {
                    onRatingChange((rating - step).coerceAtLeast(0f))
                    true
                },
            )
        },
    )
}

private const val MAX_REVIEW = 500
private val MIN_TOUCH_TARGET = 48.dp
private val SHEET_SIDE_PADDING = 24.dp
private val SHEET_ITEM_SPACING = 16.dp
