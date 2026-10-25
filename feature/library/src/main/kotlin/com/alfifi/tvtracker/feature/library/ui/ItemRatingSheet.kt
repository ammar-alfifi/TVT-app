package com.alfifi.tvtracker.feature.library.ui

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
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.ui.component.LocalRatingScale
import com.alfifi.tvtracker.core.ui.component.RatingStars
import com.alfifi.tvtracker.feature.library.R
import java.util.Locale

/**
 * Personal rating sheet: a like toggle, one 10-point scale drawn as five stars, a short review and
 * the two exits.
 *
 * One control, one value: the stars are the scale (each star is a full 48dp target; tapping its
 * reading-edge third sets the half step), so the rating is never shown three ways at once. Clearing
 * is destructive, so it asks first — and it no longer pulls the like along with it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ItemRatingSheet(
    item: ListItem,
    onDismiss: () -> Unit,
    onSave: (rating: Double?, isLiked: Boolean, review: String?) -> Unit,
) {
    // Partially expanded by default: this is a small edit, not a full-screen destination.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var rating by remember(item.key) { mutableFloatStateOf(item.personalRating?.toFloat() ?: 0f) }
    var liked by remember(item.key) { mutableStateOf(item.isLiked) }
    var review by remember(item.key) { mutableStateOf(item.review.orEmpty()) }
    var confirmClear by remember { mutableStateOf(false) }
    val scale = LocalRatingScale.current

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Screen * 1.5f)
                .padding(bottom = LibrarySpacing.Screen * 1.5f),
            verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            LikeToggle(liked = liked, onToggle = { liked = !liked })

            RatingControl(rating = rating, onRatingChange = { rating = it })

            Text(
                text = stringResource(
                    R.string.library_rating_value,
                    String.format(Locale.US, "%.1f", RatingScale.display(rating.toDouble(), scale)),
                    scale.toString(),
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )

            OutlinedTextField(
                value = review,
                onValueChange = { if (it.length <= MAX_REVIEW) review = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                label = { Text(text = stringResource(R.string.library_rating_review_hint)) },
                supportingText = {
                    Text(
                        text = stringResource(
                            R.string.library_rating_review_counter,
                            review.length,
                            MAX_REVIEW,
                        ),
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_rating_clear_action)) }
                Box(modifier = Modifier.weight(1f))
                Button(
                    onClick = {
                        onSave(
                            RatingScale.normalize(rating.toDouble())?.takeIf { it > 0.0 },
                            liked,
                            review.trim().takeIf { it.isNotEmpty() },
                        )
                    },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_rating_save)) }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(text = stringResource(R.string.library_rating_clear_confirm_title)) },
            text = { Text(text = stringResource(R.string.library_rating_clear_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        // The like survives: clearing a rating is not un-liking the title.
                        onSave(null, liked, null)
                    },
                ) { Text(text = stringResource(R.string.library_rating_clear_action)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(text = stringResource(R.string.library_cancel))
                }
            },
        )
    }
}

/** The like state is a labelled toggle, not a colour change on an icon. */
@Composable
private fun LikeToggle(liked: Boolean, onToggle: () -> Unit) {
    val description = stringResource(R.string.library_rating_like_toggle)
    Row(
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = MinTouchTarget)) {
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
                text = stringResource(R.string.library_rating_liked),
                style = MaterialTheme.typography.labelLarge,
                color = if (liked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(start = LibrarySpacing.Item),
            )
        }
    }
}

/**
 * The one rating control of the sheet: the shared five-star run, its semantics and the
 * accessibility step actions.
 */
@Composable
private fun RatingControl(rating: Float, onRatingChange: (Float) -> Unit) {
    val scale = LocalRatingScale.current
    val step = RatingScale.stepFor(scale).toFloat()
    val valueDescription = stringResource(
        R.string.library_rating_value_desc,
        String.format(Locale.US, "%.1f", RatingScale.display(rating.toDouble(), scale)),
        scale.toString(),
    )
    val increase = stringResource(R.string.library_rating_increase)
    val decrease = stringResource(R.string.library_rating_decrease)
    RatingStars(
        rating = rating.toDouble(),
        onSelect = { onRatingChange(it?.toFloat() ?: 0f) },
        starSize = MinTouchTarget,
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
