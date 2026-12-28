package com.alfifi.tvtracker.feature.details.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R

/**
 * Replaces the title's artwork with a TMDB poster or a picture from the device. A picked file is
 * copied into app storage by the ViewModel, so the choice survives a restart and reaches every
 * poster surface. The sheet owns the whole choice flow: the picker, the remote choices and their
 * exits.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod")
fun ChangePosterSheet(
    details: MediaDetails,
    customPosterUrl: String?,
    posterChoices: List<ImageChoice>,
    choicesLoading: Boolean,
    choicesFailed: Boolean,
    onSelect: (String) -> Unit,
    onRetryChoices: () -> Unit,
    onPick: (Uri) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onPick(uri)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TvSpacing.lg, vertical = TvSpacing.xs),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.details_change_poster),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.details_change_poster_cancel))
                }
            }
            CoilAsyncPoster(
                path = details.posterPath,
                contentDescription = details.title,
                modifier = Modifier
                    .width(PREVIEW_WIDTH)
                    .aspectRatio(POSTER_ASPECT)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                mediaType = details.mediaType,
                mediaId = details.mediaId,
            )
            Text(
                text = stringResource(R.string.details_change_poster_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.details_poster_from_tmdb),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.fillMaxWidth(),
            )
            PosterChoicesSection(
                choices = posterChoices,
                loading = choicesLoading,
                failed = choicesFailed,
                selectedUrl = customPosterUrl,
                onSelect = onSelect,
                onRetry = onRetryChoices,
            )
            PosterActions(
                hasCustomPoster = customPosterUrl != null,
                onPick = { picker.launch(IMAGE_MIME) },
                onReset = onReset,
            )
        }
    }
}

@Composable
private fun PosterActions(
    hasCustomPoster: Boolean,
    onPick: () -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Button(
            onClick = onPick,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.details_change_poster_pick))
        }
        if (hasCustomPoster) {
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.details_change_poster_reset))
            }
        }
    }
}

@Composable
@Suppress("LongMethod")
private fun PosterChoicesSection(
    choices: List<ImageChoice>,
    loading: Boolean,
    failed: Boolean,
    selectedUrl: String?,
    onSelect: (String) -> Unit,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> ShimmerSweepProvider {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                ) {
                    repeat(POSTER_CHOICE_SKELETONS) {
                        Box(
                            modifier = Modifier
                                .width(CHOICE_WIDTH)
                                .aspectRatio(POSTER_ASPECT)
                                .clip(MaterialTheme.shapes.small),
                        ) {
                            ShimmerBox(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }

            failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.details_poster_choices_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onRetry) {
                    Text(text = stringResource(R.string.details_poster_choices_retry))
                }
            }

            choices.isEmpty() -> Text(
                text = stringResource(R.string.details_poster_choices_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            else -> LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                itemsIndexed(items = choices, key = { _, choice -> choice.url }) { index, choice ->
                    PosterChoice(
                        choice = choice,
                        index = index,
                        selected = choice.url == selectedUrl,
                        onClick = { onSelect(choice.url) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PosterChoice(
    choice: ImageChoice,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = MaterialTheme.shapes.small
    val description = stringResource(R.string.details_poster_choice_desc, index + 1)
    TvRemoteImage(
        url = choice.thumbUrl,
        contentDescription = null,
        modifier = Modifier
            .width(CHOICE_WIDTH)
            .aspectRatio(POSTER_ASPECT)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .semantics {
                this.contentDescription = description
                this.selected = selected
            }
            .clickable(role = Role.RadioButton, onClick = onClick),
    )
}

private val PREVIEW_WIDTH = 132.dp
private val CHOICE_WIDTH = 82.dp
private const val POSTER_CHOICE_SKELETONS = 4
private const val POSTER_ASPECT = 2f / 3f
private const val IMAGE_MIME = "image/*"
