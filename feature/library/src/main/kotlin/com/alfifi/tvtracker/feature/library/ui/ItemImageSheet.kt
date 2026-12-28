package com.alfifi.tvtracker.feature.library.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.ui.component.ListItemImage
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.ItemImageViewModel
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The sheet that gives one item its own pictures: a custom poster and the stacked secondary poster.
 *
 * Both slots start from the artwork the item already carries and change only when the user says so,
 * and every picked file is copied into the app's own storage: the picker's grant is temporary, and a
 * list that has to work offline cannot keep a poster that lives outside the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod") // one sheet: two slots, the remote choices and their save/discard rules.
@Composable
internal fun ItemImageSheet(
    item: ListItem,
    viewModel: ItemImageViewModel,
    onDismiss: () -> Unit,
    onSave: (
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) -> Unit,
) {
    // Fully expanded: the two slots and their actions are the whole sheet, and a half-open sheet
    // would hide the save button behind the keyboard.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val optionsState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(item.key) { viewModel.load(item) }

    // A `null` primary path means "fall back to the artwork the item already had", which is what
    // clearing a custom poster has to do; the secondary slot has no fallback of its own.
    var primaryPath by remember(item.key) { mutableStateOf(item.customImagePath) }
    var secondaryPath by remember(item.key) { mutableStateOf(item.secondaryImagePath) }
    // The web's raw value of each slot: set when the picture comes from a URL, cleared for a local
    // pick. The local file is what the app draws; the source is what the web backup can use.
    var primarySource by remember(item.key) { mutableStateOf(item.customImageSource) }
    var secondarySource by remember(item.key) { mutableStateOf(item.secondaryImageSource) }
    var status by remember(item.key) { mutableStateOf<CopyStatus?>(null) }
    var secondaryTarget by remember(item.key) { mutableStateOf(false) }
    var downloadingUrl by remember(item.key) { mutableStateOf<String?>(null) }
    // The web allows a stacked second poster, but only an episode card draws one; every other kind
    // gets a single image slot, and an imported secondary poster is left untouched in the database.
    val supportsSecondary = item.supportsSecondaryImage
    // Every file this sheet writes. A picture that is never saved would otherwise stay on disk
    // forever, and a list that is edited often would grow without bound.
    val createdFiles = remember(item.key) { mutableSetOf<String>() }

    val pickers = rememberImagePickers(
        context = context,
        scope = scope,
        onPick = { stored ->
            status = stored.status
            stored.path?.let { path ->
                createdFiles += path
                if (stored.isSecondary) {
                    secondaryPath = path
                    secondarySource = null
                } else {
                    primaryPath = path
                    primarySource = null
                }
            }
        },
    )

    val chooseRemote: (ImageChoice) -> Unit = { choice ->
        scope.launch {
            downloadingUrl = choice.url
            val stored = storeRemoteImage(context, choice.url)
            status = stored.status
            stored.path?.let { path ->
                createdFiles += path
                if (secondaryTarget) {
                    secondaryPath = path
                    secondarySource = choice.url
                } else {
                    primaryPath = path
                    primarySource = choice.url
                }
            }
            downloadingUrl = null
        }
    }

    // Leaving without saving throws away the copies this sheet made, and saving throws away the
    // pictures the new ones replaced. Both are unlink calls, so they run inline rather than in a
    // scope that dies with the sheet.
    val discard: () -> Unit = {
        createdFiles.forEach { path -> deleteStoredImage(context, path) }
        createdFiles.clear()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = discard, sheetState = sheetState) {
        ImageSheetBody(
            item = item,
            slots = buildList {
                add(
                    ImageSlotState(
                        label = stringResource(R.string.library_item_image_primary),
                        path = primaryPath ?: item.imagePath,
                        canClear = primaryPath != null,
                        onPick = pickers.primary,
                        onClear = {
                            primaryPath = null
                            primarySource = null
                        },
                    ),
                )
                if (supportsSecondary) {
                    add(
                        ImageSlotState(
                            label = stringResource(R.string.library_item_image_secondary),
                            path = secondaryPath,
                            canClear = secondaryPath != null,
                            onPick = pickers.secondary,
                            onClear = {
                                secondaryPath = null
                                secondarySource = null
                            },
                        ),
                    )
                }
            },
            options = optionsState.choices,
            optionsLoading = optionsState.loading,
            optionsFailed = optionsState.failed,
            secondaryTarget = secondaryTarget,
            showSecondaryTarget = supportsSecondary,
            selectedSource = if (secondaryTarget) secondarySource else primarySource,
            onTargetChange = { secondaryTarget = it },
            downloadingUrl = downloadingUrl,
            onChoose = chooseRemote,
            onRetry = { viewModel.retry(item) },
            status = status,
            onDismiss = discard,
            onSave = {
                // Replaced files are deleted by the ViewModel only after the database
                // write lands; deleting here first would strand rows pointing at gone files.
                createdFiles.clear()
                onSave(
                    primaryPath,
                    primarySource,
                    // A non-episode keeps whatever it already carried; there is no slot to change it.
                    if (supportsSecondary) secondaryPath else item.secondaryImagePath,
                    if (supportsSecondary) secondarySource else item.secondaryImageSource,
                )
            },
        )
    }
}

/**
 * The two file pickers of the sheet.
 *
 * Both do the same thing to a different slot, so they are built once here: the sheet itself is
 * already the longest composable of the file, and the copy has to survive the picker's own lifecycle.
 */
@Composable
private fun rememberImagePickers(
    context: Context,
    scope: CoroutineScope,
    onPick: (PickedImage) -> Unit,
): ImagePickers {
    val primary = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch { onPick(PickedImage(storePickedImage(context, uri), isSecondary = false)) }
        }
    }
    val secondary = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch { onPick(PickedImage(storePickedImage(context, uri), isSecondary = true)) }
        }
    }
    return remember(primary, secondary) {
        ImagePickers(primary = { primary.launch(IMAGE_MIME) }, secondary = { secondary.launch(IMAGE_MIME) })
    }
}

/** The two launch actions of the sheet's slots. */
private class ImagePickers(val primary: () -> Unit, val secondary: () -> Unit)

/** One finished pick, and the slot it belongs to. */
private class PickedImage(val stored: StoredImage, val isSecondary: Boolean) {
    val status: CopyStatus get() = stored.status
    val path: String? get() = stored.path
}

/** The body of the sheet: the two slots, the remote choices, the last copy and the two exits. */
@Suppress("LongMethod") // one sheet body: slots, choices and their exits belong on one screen.
@Composable
private fun ImageSheetBody(
    item: ListItem,
    slots: List<ImageSlotState>,
    options: List<ImageChoice>,
    optionsLoading: Boolean,
    optionsFailed: Boolean,
    secondaryTarget: Boolean,
    showSecondaryTarget: Boolean,
    selectedSource: String?,
    onTargetChange: (Boolean) -> Unit,
    downloadingUrl: String?,
    onChoose: (ImageChoice) -> Unit,
    onRetry: () -> Unit,
    status: CopyStatus?,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = TvSpacing.md * 1.5f)
            .padding(bottom = TvSpacing.md * 1.5f),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.library_item_images_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.library_item_images_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = item.displayTitle(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        slots.forEach { slot -> ImageSlot(slot = slot) }
        RemoteChoices(
            options = options,
            loading = optionsLoading,
            failed = optionsFailed,
            secondaryTarget = secondaryTarget,
            showSecondaryTarget = showSecondaryTarget,
            selectedSource = selectedSource,
            onTargetChange = onTargetChange,
            downloadingUrl = downloadingUrl,
            onChoose = onChoose,
            onRetry = onRetry,
        )
        status?.let { CopyStatusLine(status = it) }
        if (showSecondaryTarget) {
            Text(
                text = stringResource(R.string.library_item_images_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_cancel)) }
            Box(modifier = Modifier.weight(1f))
            Button(
                onClick = onSave,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_editor_save)) }
        }
    }
}

/** The remote choices, with the slot they will replace and the picture being downloaded. */
@Composable
private fun RemoteChoices(
    options: List<ImageChoice>,
    loading: Boolean,
    failed: Boolean,
    secondaryTarget: Boolean,
    showSecondaryTarget: Boolean,
    selectedSource: String?,
    onTargetChange: (Boolean) -> Unit,
    downloadingUrl: String?,
    onChoose: (ImageChoice) -> Unit,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = stringResource(R.string.library_item_images_available),
            style = MaterialTheme.typography.titleSmall,
        )
        if (showSecondaryTarget) {
            Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                FilterChip(
                    selected = !secondaryTarget,
                    onClick = { onTargetChange(false) },
                    label = { Text(text = stringResource(R.string.library_item_image_target_primary)) },
                )
                FilterChip(
                    selected = secondaryTarget,
                    onClick = { onTargetChange(true) },
                    label = { Text(text = stringResource(R.string.library_item_image_target_secondary)) },
                )
            }
        }
        when {
            loading -> ShimmerSweepProvider {
                Row(
                    modifier = Modifier.height(OPTION_HEIGHT),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    repeat(REMOTE_CHOICE_SKELETONS) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(OPTION_WIDTH)
                                .height(OPTION_HEIGHT)
                                .clip(MaterialTheme.shapes.medium),
                        )
                    }
                }
            }

            failed -> RemoteChoicesError(onRetry = onRetry)

            options.isEmpty() -> Text(
                text = stringResource(R.string.library_item_images_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> LazyRow(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                contentPadding = PaddingValues(horizontal = TvSpacing.xxs),
                modifier = Modifier.height(OPTION_HEIGHT),
            ) {
                itemsIndexed(options, key = { _, choice -> choice.url }) { index, choice ->
                    RemoteChoiceCard(
                        choice = choice,
                        index = index,
                        selected = choice.url == selectedSource,
                        downloading = downloadingUrl == choice.url,
                        onClick = { onChoose(choice) },
                    )
                }
            }
        }
    }
}

/** A failed fetch says so and offers the one action that can fix it. */
@Composable
private fun RemoteChoicesError(onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
        Text(
            text = stringResource(R.string.library_episodes_load_error),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) { Text(text = stringResource(R.string.library_retry)) }
    }
}

/** One remote picture; the download spinner sits over the picture it will replace. */
@Composable
private fun RemoteChoiceCard(
    choice: ImageChoice,
    index: Int,
    selected: Boolean,
    downloading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.library_item_image_choice_desc, index + 1)
    Box(
        modifier = modifier
            .width(OPTION_WIDTH)
            .height(OPTION_HEIGHT)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .clickable(enabled = !downloading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        TvRemoteImage(
            url = choice.thumbUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
        if (downloading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/** One image slot: the picture it holds now, and the two actions that change it. */
@Composable
private fun ImageSlot(slot: ImageSlotState, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = slot.label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            ImageThumb(path = slot.path, contentDescription = slot.label)
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                OutlinedButton(
                    onClick = slot.onPick,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_item_image_pick)) }
                TextButton(
                    onClick = slot.onClear,
                    enabled = slot.canClear,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_item_image_clear)) }
            }
        }
    }
}

/** The picture of a slot: the file itself, or an empty frame when there is none. */
@Composable
private fun ImageThumb(
    path: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(THUMB_SIZE)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (path.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Filled.Image,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ListItemImage(
                path = path,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The outcome of the last copy, so a silent failure never reads as a saved picture. */
@Composable
private fun CopyStatusLine(status: CopyStatus, modifier: Modifier = Modifier) {
    val saved = status == CopyStatus.SAVED
    val color = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (saved) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(STATUS_ICON_SIZE),
        )
        Text(
            text = stringResource(status.labelRes()),
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
    }
}

/** What the last copy did, in words. */
private fun CopyStatus.labelRes(): Int = when (this) {
    CopyStatus.SAVED -> R.string.library_item_image_saved
    CopyStatus.FAILED -> R.string.library_item_image_failed
    CopyStatus.TOO_LARGE -> R.string.library_item_image_too_large
}

/** What a slot holds and what the user can do to it. */
private data class ImageSlotState(
    val label: String,
    val path: String?,
    val canClear: Boolean,
    val onPick: () -> Unit,
    val onClear: () -> Unit,
)

/** The outcome of copying a picked picture, as the sheet reports it. */
private enum class CopyStatus { SAVED, FAILED, TOO_LARGE }

private val StoredImage.status: CopyStatus
    get() = when (this) {
        is StoredImage.Ok -> CopyStatus.SAVED
        StoredImage.Failed -> CopyStatus.FAILED
        StoredImage.TooLarge -> CopyStatus.TOO_LARGE
    }

private const val IMAGE_MIME = "image/*"
private val THUMB_SIZE = 96.dp

/** A remote choice keeps the poster frame so a portrait option is never squeezed. */
private val OPTION_WIDTH = 72.dp
private val OPTION_HEIGHT = 108.dp
private const val REMOTE_CHOICE_SKELETONS = 4
private val STATUS_ICON_SIZE = 18.dp
