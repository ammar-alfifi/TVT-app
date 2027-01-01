package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import kotlin.math.roundToInt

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
    // below the fold. Sheet gestures are off: this sheet is an unsaved draft, and a downward
    // drag — scrolling the content back to its top, or a diagonal drag that starts on the stars
    // — used to settle the sheet Hidden and throw the rating, like and review away without a
    // word. The exits stay explicit: Save, the confirmed Clear, system back and a scrim tap.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rating by remember(stateKey) { mutableFloatStateOf(initialRating?.toFloat() ?: 0f) }
    var liked by remember(stateKey) { mutableStateOf(initialLiked) }
    var review by remember(stateKey) { mutableStateOf(initialReview.orEmpty()) }
    var confirmClear by remember(stateKey) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TvSpacing.lg)
                .padding(bottom = TvSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.md),
        ) {
            SheetHeader(title = title, subtitle = subtitle, onDismiss = onDismiss)
            // Every control writes through the one snap, so the draft can never sit off the
            // 0.1 grid whatever gesture produced the value.
            val changeRating: (Float) -> Unit = { value ->
                rating = (RatingScale.normalize(value.toDouble()) ?: 0.0).toFloat()
            }
            RatingSection(
                rating = rating,
                liked = liked,
                onRatingChange = changeRating,
                onToggleLike = { liked = !liked },
            )
            ReviewField(review = review, onValueChange = { review = it })
            SheetActions(
                // Nothing stored and nothing typed: clearing would be a no-op the user could
                // still tap and confirm, so the exit is disabled until there is something to drop.
                canClear = rating > 0f || review.isNotBlank(),
                onClear = { confirmClear = true },
                saveEnabled = rating != (initialRating?.toFloat() ?: 0f) ||
                    liked != initialLiked ||
                    review.trim() != initialReview.orEmpty().trim(),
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
            isLiked = liked,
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
private fun SheetHeader(title: String?, subtitle: String?, onDismiss: () -> Unit) {
    val subtitleText = subtitle?.takeIf { it.isNotBlank() }
    val titleText = title?.takeIf { it.isNotBlank() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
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
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.rating_sheet_close),
            )
        }
    }
}

/**
 * «أعجبني» beside the stars when the width is really there for both, stacked above them when
 * it is not. The beside row shrinks the stars one notch (44dp) to buy the labelled toggle its
 * place; a screen too narrow for that — or text scaled too far up to fit beside them — keeps
 * the full-size stacked layout, which is the same controls in the other order.
 */
@Composable
private fun RatingSection(
    rating: Float,
    liked: Boolean,
    onRatingChange: (Float) -> Unit,
    onToggleLike: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.md)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // The width the beside row needs grows with the text scale: «أعجبني» at a large
            // font is wider, and a fixed threshold let it squeeze into the leftover space
            // and break mid-word across two lines. Scaling the threshold with the font
            // keeps the labelled toggle whole or stacks it — never wraps it.
            val fontScale = LocalDensity.current.fontScale
            val besideStars = maxWidth >= BESIDE_MIN_WIDTH * fontScale &&
                fontScale <= BESIDE_MAX_FONT_SCALE
            if (besideStars) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.md),
                ) {
                    RatingControl(
                        rating = rating,
                        onRatingChange = onRatingChange,
                        starSize = BESIDE_STAR_SIZE,
                    )
                    LikeToggle(liked = liked, onToggle = onToggleLike)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.md)) {
                    LikeToggle(liked = liked, onToggle = onToggleLike)
                    RatingControl(rating = rating, onRatingChange = onRatingChange)
                }
            }
        }
        RatingSlider(rating = rating, onRatingChange = onRatingChange)
        RatingStepper(rating = rating, onRatingChange = onRatingChange)
    }
}

/**
 * The precise instrument of the sheet: a real slider on the 0.1 grid (99 steps between 0 and
 * 10). The star strip is about 2.6dp per tenth, too fine to settle by finger alone; the slider
 * spans the whole sheet width and the stepper below nudges one tenth at a time.
 */
@Composable
private fun RatingSlider(rating: Float, onRatingChange: (Float) -> Unit) {
    val steps = (RatingScale.MAX / RatingScale.STEP).roundToInt() - 1
    val valueDescription = ratingValueText(rating)
    Slider(
        value = rating,
        onValueChange = onRatingChange,
        valueRange = 0f..RatingScale.MAX.toFloat(),
        steps = steps,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = valueDescription },
    )
}

/** The like state is a labelled toggle, not a colour change on an icon. */
@Composable
private fun LikeToggle(liked: Boolean, onToggle: () -> Unit) {
    val description = stringResource(R.string.rating_sheet_like_toggle)
    val likedState = stringResource(R.string.rating_sheet_like_state_on)
    val notLikedState = stringResource(R.string.rating_sheet_like_state_off)
    Row(
        modifier = Modifier.heightIn(min = TvSpacing.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onToggle,
            modifier = Modifier
                .heightIn(min = TvSpacing.touchTarget)
                .semantics {
                    contentDescription = description
                    stateDescription = if (liked) likedState else notLikedState
                    selected = liked
                },
        ) {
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
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = TvSpacing.md),
            )
        }
    }
}

/**
 * The one rating control of the sheet: the shared five-star run, no tap-to-clear (clearing has
 * its own confirmed exit). Screen-reader adjustment comes from [RatingStars]' own
 * progress-range semantics (`SetProgress` on the 0.1 grid); this control adds no custom
 * increase/decrease actions on top — they duplicated that native path.
 */
@Composable
private fun RatingControl(
    rating: Float,
    onRatingChange: (Float) -> Unit,
    starSize: Dp = TvSpacing.touchTarget,
) {
    val valueDescription = ratingValueText(rating)
    RatingStars(
        rating = rating.toDouble(),
        // A tap on the active value maps to null ("clear"); the sheet has an explicit exit for
        // that, so an accidental re-tap must not wipe the stars.
        onSelect = { value -> value?.let { onRatingChange(it.toFloat()) } },
        starSize = starSize,
        showClear = false,
        contentDescription = valueDescription,
    )
}

@Composable
private fun ratingValueText(rating: Float): String = if (rating <= 0f) {
    stringResource(R.string.rating_sheet_none)
} else {
    stringResource(
        R.string.rating_sheet_value,
        RatingFormat.oneDecimal(RatingScale.display(rating.toDouble(), RatingScale.WEB_SCALE)),
    )
}

/**
 * The value line with its two tenth-point buttons. The star run is analog — 0.1 of 10 is about
 * 2.6dp of strip — so the buttons (and the slider above) are what makes an exact score reachable
 * by touch.
 */
@Composable
private fun RatingStepper(rating: Float, onRatingChange: (Float) -> Unit) {
    val step = RatingScale.stepFor(RatingScale.WEB_SCALE).toFloat()
    val max = RatingScale.MAX.toFloat()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        // A tonal container: a bare glyph reads as a caption, not as a button.
        IconButton(
            onClick = { onRatingChange((rating - step).coerceAtLeast(0f)) },
            enabled = rating > 0f,
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
            modifier = Modifier.size(TvSpacing.touchTarget),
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
            modifier = Modifier.size(TvSpacing.touchTarget),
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
        onValueChange = { onValueChange(it.take(MAX_REVIEW)) },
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
private fun SheetActions(
    canClear: Boolean,
    onClear: () -> Unit,
    saveEnabled: Boolean,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onClear,
            enabled = canClear,
            modifier = Modifier.heightIn(min = TvSpacing.touchTarget),
        ) { Text(text = stringResource(R.string.rating_sheet_clear)) }
        Box(modifier = Modifier.weight(1f))
        Button(
            onClick = onSave,
            enabled = saveEnabled,
            modifier = Modifier.heightIn(min = TvSpacing.touchTarget),
        ) { Text(text = stringResource(R.string.rating_sheet_save)) }
    }
}

@Composable
private fun ClearRatingDialog(
    isLiked: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(text = stringResource(R.string.rating_sheet_clear_title)) },
        text = {
            Text(
                text = stringResource(
                    if (isLiked) R.string.rating_sheet_clear_text else R.string.rating_sheet_clear_text_not_liked,
                ),
            )
        },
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

// «أعجبني» stands beside the stars only above this content width (five 44dp stars + the labelled
// toggle + spacing), scaled by the font scale, and only while scaled text fits beside them.
private val BESIDE_MIN_WIDTH = 340.dp
private val BESIDE_STAR_SIZE = 44.dp
private const val BESIDE_MAX_FONT_SCALE = 1.3f
