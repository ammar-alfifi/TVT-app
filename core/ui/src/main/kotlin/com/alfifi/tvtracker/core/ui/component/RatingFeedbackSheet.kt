package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.ui.R
import java.util.Locale

/**
 * The app's one personal-feedback sheet: a like toggle, one 10-point scale drawn as five stars,
 * a short review and the two exits. A title, an episode and a list item all record the same
 * three values, so they share this form instead of drifting apart.
 *
 * The sheet is a draft: nothing is written until «حفظ», and «إزالة التقييم» asks before dropping
 * the rating and review — the like survives both. The caller keeps only what is domain-specific:
 * the header ([title]/[subtitle]), the identity used to reset the draft ([stateKey]) and the
 * write itself ([onSave]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatingFeedbackSheet(
    initialRating: Double?,
    initialLiked: Boolean,
    initialReview: String?,
    stateKey: Any,
    onDismiss: () -> Unit,
    onSave: (rating: Double?, isLiked: Boolean, review: String?) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
) {
    // Opens expanded: the save button is the point of the sheet, and a half-height sheet put it
    // below the fold.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rating by remember(stateKey) { mutableFloatStateOf(initialRating?.toFloat() ?: 0f) }
    var liked by remember(stateKey) { mutableStateOf(initialLiked) }
    var review by remember(stateKey) { mutableStateOf(initialReview.orEmpty()) }
    var confirmClear by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SHEET_SIDE_PADDING)
                .padding(bottom = SHEET_SIDE_PADDING),
            verticalArrangement = Arrangement.spacedBy(SHEET_ITEM_SPACING),
        ) {
            SheetHeader(title = title, subtitle = subtitle)
            LikeToggle(liked = liked, onToggle = { liked = !liked })
            RatingControl(rating = rating, onRatingChange = { rating = it })
            RatingStepper(rating = rating, onRatingChange = { rating = it })
            ReviewField(review = review, onValueChange = { review = it })
            SheetActions(
                // Nothing stored and nothing typed: clearing would be a no-op the user could
                // still tap and confirm, so the exit is disabled until there is something to drop.
                canClear = rating > 0f || review.isNotBlank(),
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
        ClearRatingDialog(
            onCancel = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                // The favorite flag survives: clearing a rating is not un-favoriting the work.
                onSave(null, liked, null)
            },
        )
    }
}

@Composable
private fun SheetHeader(title: String?, subtitle: String?) {
    val subtitleText = subtitle?.takeIf { it.isNotBlank() }
    val titleText = title?.takeIf { it.isNotBlank() }
    if (subtitleText == null && titleText == null) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        subtitleText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        titleText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The like state is a labelled toggle, not a colour change on an icon. */
@Composable
private fun LikeToggle(liked: Boolean, onToggle: () -> Unit) {
    val description = stringResource(R.string.rating_sheet_like_toggle)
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
                text = stringResource(R.string.rating_sheet_liked),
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
 * The one rating control of the sheet: the shared five-star run at a 48dp target, no tap-to-clear
 * (clearing has its own confirmed exit) and the accessibility step actions.
 */
@Composable
private fun RatingControl(rating: Float, onRatingChange: (Float) -> Unit) {
    val scale = RatingScale.WEB_SCALE
    val step = RatingScale.stepFor(scale).toFloat()
    val valueDescription = ratingValueText(rating)
    val increase = stringResource(R.string.rating_sheet_increase)
    val decrease = stringResource(R.string.rating_sheet_decrease)
    RatingStars(
        rating = rating.toDouble(),
        // A tap on the active value maps to null ("clear"); the sheet has an explicit exit for
        // that, so an accidental re-tap must not wipe the stars.
        onSelect = { value -> value?.let { onRatingChange(it.toFloat()) } },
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

@Composable
private fun ratingValueText(rating: Float): String = if (rating <= 0f) {
    stringResource(R.string.rating_sheet_none)
} else {
    stringResource(
        R.string.rating_sheet_value,
        String.format(
            Locale.US,
            "%.1f",
            RatingScale.display(rating.toDouble(), RatingScale.WEB_SCALE),
        ),
    )
}

/**
 * The value line with its two half-point buttons. The star run is analog — 0.5 of 10 is about
 * 13dp of strip — so the buttons are what makes an exact score reachable by touch.
 */
@Composable
private fun RatingStepper(rating: Float, onRatingChange: (Float) -> Unit) {
    val step = RatingScale.stepFor(RatingScale.WEB_SCALE).toFloat()
    val max = RatingScale.MAX.toFloat()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(STEPPER_SPACING),
    ) {
        // A tonal container: a bare glyph reads as a caption, not as a button.
        IconButton(
            onClick = { onRatingChange((rating - step).coerceAtLeast(0f)) },
            enabled = rating > 0f,
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
            modifier = Modifier.size(MIN_TOUCH_TARGET),
        ) {
            Icon(
                imageVector = Icons.Filled.Remove,
                contentDescription = stringResource(R.string.rating_sheet_decrease),
            )
        }
        Text(
            text = ratingValueText(rating),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        IconButton(
            onClick = { onRatingChange((rating + step).coerceAtMost(max)) },
            enabled = rating < max,
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
            modifier = Modifier.size(MIN_TOUCH_TARGET),
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.rating_sheet_increase),
            )
        }
    }
}

@Composable
private fun ReviewField(review: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = review,
        onValueChange = { if (it.length <= MAX_REVIEW) onValueChange(it) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        maxLines = 4,
        label = { Text(text = stringResource(R.string.rating_sheet_review_hint)) },
        supportingText = {
            Text(
                text = stringResource(
                    R.string.rating_sheet_review_counter,
                    review.length,
                    MAX_REVIEW,
                ),
            )
        },
    )
}

@Composable
private fun SheetActions(canClear: Boolean, onClear: () -> Unit, onSave: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SHEET_ITEM_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onClear,
            enabled = canClear,
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET),
        ) { Text(text = stringResource(R.string.rating_sheet_clear)) }
        Box(modifier = Modifier.weight(1f))
        Button(
            onClick = onSave,
            modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET),
        ) { Text(text = stringResource(R.string.rating_sheet_save)) }
    }
}

@Composable
private fun ClearRatingDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(text = stringResource(R.string.rating_sheet_clear_title)) },
        text = { Text(text = stringResource(R.string.rating_sheet_clear_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.rating_sheet_clear))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(text = stringResource(R.string.rating_sheet_cancel))
            }
        },
    )
}

private const val MAX_REVIEW = 500
private val MIN_TOUCH_TARGET = 48.dp
private val SHEET_SIDE_PADDING = 24.dp
private val SHEET_ITEM_SPACING = 16.dp
private val STEPPER_SPACING = 8.dp
