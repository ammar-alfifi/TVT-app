package com.alfifi.tvtracker.feature.library.ui

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.feature.library.AddItemsViewModel
import com.alfifi.tvtracker.feature.library.CustomListDetailUiState
import com.alfifi.tvtracker.feature.library.CustomListDetailViewModel
import com.alfifi.tvtracker.feature.library.CustomListFeedback
import com.alfifi.tvtracker.feature.library.CustomListWriteEvent
import com.alfifi.tvtracker.feature.library.ItemImageViewModel
import com.alfifi.tvtracker.feature.library.PendingUndo
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Public entry point of the custom-list screen (drag reorder, remove, export, rename).
 *
 * [addItemsViewModel] is acquired here as a composable default parameter (the rule-compliant way)
 * and forwarded to [AddItemsSheet] on purpose, so the sheet and this route share one instance.
 *
 * The undo window lives here rather than in the content: it is a timed side effect of a removal,
 * and only this layer knows how long the platform's snackbar may stay on screen.
 */
@Suppress("ViewModelForwarding")
@Composable
fun CustomListDetailRoute(
    listId: Long,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onEditSmart: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CustomListDetailViewModel = hiltViewModel(),
    addItemsViewModel: AddItemsViewModel = hiltViewModel(),
    itemImageViewModel: ItemImageViewModel = hiltViewModel(),
) {
    LaunchedEffect(listId) { viewModel.load(listId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // A failed write says so here; a successful one gets its own snackbar below, with «تراجع».
    WriteFailedFeedbackSnackbar(state.feedback, snackbarHostState, viewModel::onFeedbackShown)

    PersonalWriteSnackbar(
        viewModel.writeEvents,
        snackbarHostState,
        viewModel::onUndoLike,
        viewModel::onUndoPersonal,
        viewModel::onUndoHide,
    )

    var addItemsOpen by rememberSaveable { mutableStateOf(false) }
    var imageTarget by remember { mutableStateOf<ListItem?>(null) }

    UndoSnackbar(
        pending = state.pendingUndo,
        snackbarHostState = snackbarHostState,
        onUndo = viewModel::onUndoRemoval,
        onDismiss = viewModel::onUndoDismissed,
    )

    ListDetailScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        viewModel = viewModel,
        onBack = onBack,
        onMediaClick = onMediaClick,
        onPersonClick = onPersonClick,
        // A smart list's rules are its content, so editing it opens the rule editor — and so does a
        // definition that needs repair: the manual editor would open it as an empty plain list.
        onEdit = {
            if (state.smartDefinition != null || state.needsRepair) {
                onEditSmart(listId)
            } else {
                onEdit(listId)
            }
        },
        onEditImages = { imageTarget = it },
        onAddItems = { addItemsOpen = true },
        modifier = modifier,
    )

    DetailSheets(
        listId = listId,
        addItemsOpen = addItemsOpen,
        onAddItemsDismiss = { addItemsOpen = false },
        addItemsViewModel = addItemsViewModel,
        imageTarget = imageTarget,
        onImageDismiss = { imageTarget = null },
        itemImageViewModel = itemImageViewModel,
        onSaveImages = { target, primary, primarySource, secondary, secondarySource ->
            viewModel.onSetItemImages(
                item = target,
                primaryPath = primary,
                primarySource = primarySource,
                secondaryPath = secondary,
                secondarySource = secondarySource,
            )
            imageTarget = null
        },
    )
}

/**
 * The two sheets of the screen: adding items and editing a row's images.
 *
 * Kept out of the route so the route body stays a readable list of what the screen *is* — one
 * collectors, one content, two sheets — rather than a second screen of overlays.
 */
@Suppress("ViewModelForwarding") // the two sheets are acquired by the route, as before this split.
@Composable
private fun DetailSheets(
    listId: Long,
    addItemsOpen: Boolean,
    onAddItemsDismiss: () -> Unit,
    addItemsViewModel: AddItemsViewModel,
    imageTarget: ListItem?,
    onImageDismiss: () -> Unit,
    itemImageViewModel: ItemImageViewModel,
    onSaveImages: (ListItem, String?, String?, String?, String?) -> Unit,
) {
    if (addItemsOpen) {
        AddItemsSheet(
            listId = listId,
            onDismiss = onAddItemsDismiss,
            viewModel = addItemsViewModel,
        )
    }

    imageTarget?.let { target ->
        ItemImageSheet(
            item = target,
            viewModel = itemImageViewModel,
            onDismiss = onImageDismiss,
            onSave = { primary, primarySource, secondary, secondarySource ->
                onSaveImages(target, primary, primarySource, secondary, secondarySource)
            },
        )
    }
}

/**
 * The undo of a removal.
 *
 * The removal is already done; the snackbar is the only way back, so its window is exactly five
 * seconds and a timeout means the removal stands.
 */
@Composable
private fun UndoSnackbar(
    pending: PendingUndo?,
    snackbarHostState: SnackbarHostState,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val message = pending?.let {
        if (it.count == 1) {
            stringResource(R.string.library_list_item_removed)
        } else {
            pluralStringResource(R.plurals.library_items_removed_count, it.count, it.count)
        }
    }
    val actionLabel = stringResource(R.string.library_undo)
    // The callbacks are read inside a restarting effect, so they travel as current values.
    val undo = rememberUpdatedState(onUndo)
    val dismiss = rememberUpdatedState(onDismiss)

    LaunchedEffect(pending?.id) {
        val text = message ?: return@LaunchedEffect
        val result = withTimeoutOrNull(UNDO_WINDOW_MS) {
            snackbarHostState.showSnackbar(
                message = text,
                actionLabel = actionLabel,
                duration = SnackbarDuration.Indefinite,
            )
        }
        if (result == SnackbarResult.ActionPerformed) {
            undo.value()
        } else {
            dismiss.value()
        }
    }
}

/** The screen itself, wired to the view model. */
@Suppress("ViewModelForwarding")
@Composable
private fun ListDetailScreen(
    state: CustomListDetailUiState,
    snackbarHostState: SnackbarHostState,
    viewModel: CustomListDetailViewModel,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onEdit: () -> Unit,
    onEditImages: (ListItem) -> Unit,
    onAddItems: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CustomListDetailContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onMove = viewModel::onMove,
        onRemove = viewModel::onRemove,
        onItemClick = { item -> openItem(item, onMediaClick, onPersonClick) },
        onRate = viewModel::onRatingOpen,
        onLike = viewModel::onToggleLike,
        onEditImages = onEditImages,
        onToggleCover = viewModel::onToggleItemCover,
        onHideItem = viewModel::onHideItem,
        onRestoreTarget = viewModel::onRestoreTarget,
        onRestoreEveryTarget = viewModel::onRestoreEveryTarget,
        onAddItems = onAddItems,
        onShare = viewModel::onShare,
        onRevokeLiveLink = viewModel::onRevokeLiveLink,
        onEdit = onEdit,
        onSortModeChange = viewModel::onSortModeChange,
        onTypeFilterChange = viewModel::onTypeFilterChange,
        onQueryChange = viewModel::onQueryChange,
        onStartSelection = viewModel::onStartSelection,
        onToggleSelection = viewModel::onToggleSelection,
        onSelectAll = viewModel::onSelectAll,
        onClearSelection = viewModel::onClearSelection,
        onDelete = viewModel::onDeleteSelected,
        onToggleReorderMode = viewModel::onToggleReorderMode,
        onEnrichMore = viewModel::onEnrichMore,
        onLoadMore = viewModel::onLoadMore,
        onLoadMoreFromCatalog = viewModel::onLoadMoreFromCatalog,
        onRetry = viewModel::refresh,
        onRepair = onEdit,
        onSavePersonal = { item, rating, liked, review ->
            viewModel.onSavePersonal(
                item = item,
                rating = rating,
                isLiked = liked,
                review = review,
                watchedDate = item.watchedDate,
            )
        },
        onRatingDismiss = viewModel::onRatingDismiss,
        onShareDismiss = viewModel::onShareDismiss,
        modifier = modifier,
    )
}

/** A tap on an item opens what it points at: a work, or the person behind a character. */
private fun openItem(
    item: ListItem,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
) {
    val summary = item.toSummary()
    if (summary != null) {
        onMediaClick(summary)
        return
    }
    val ref = parseListItemKey(item.itemKey)
    when (ref) {
        is ListItemRef.Person -> onPersonClick(ref.personId)
        is ListItemRef.Character -> onPersonClick(ref.personId)
        else -> Unit
    }
}

/** How long the removal can still be undone. */
private const val UNDO_WINDOW_MS = 5_000L

/**
 * The snackbar text of one feedback. A named helper keeps the route composable short and every
 * feedback's wording next to the others.
 */
private fun feedbackMessage(feedback: CustomListFeedback, resources: Resources): String =
    when (feedback) {
        CustomListFeedback.WriteFailed ->
            resources.getString(R.string.library_pinned_write_failed)
    }

/**
 * A failed write's own snackbar, kept out of the route so the route body stays short and this
 * effect is the one place that clears the feedback after showing it.
 */
@Composable
private fun WriteFailedFeedbackSnackbar(
    feedback: CustomListFeedback?,
    snackbarHostState: SnackbarHostState,
    onShow: () -> Unit,
) {
    val resources = LocalResources.current
    // The callback is read inside a restarting effect, so it travels as a current value.
    val show = rememberUpdatedState(onShow)
    LaunchedEffect(feedback, snackbarHostState, resources) {
        val current = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(feedbackMessage(current, resources))
        show.value()
    }
}

/**
 * The acknowledgment of a personal write, kept out of the route so every save gets its own effect.
 * A removal's snackbar and a save's snackbar must not replace each other.
 */
@Composable
@Suppress("LambdaParameterInRestartableEffect") // the flow itself is the restart key
private fun PersonalWriteSnackbar(
    events: SharedFlow<CustomListWriteEvent>,
    snackbarHostState: SnackbarHostState,
    onUndoLike: (String, Boolean) -> Unit,
    onUndoPersonal: (CustomListWriteEvent.PersonalSaved) -> Unit,
    onUndoHide: (List<com.alfifi.tvtracker.core.domain.model.SmartListTarget>) -> Unit,
) {
    val undoLabel = stringResource(R.string.library_undo)
    val savedMessage = stringResource(R.string.library_personal_saved)
    val likeAddedMessage = stringResource(R.string.library_liked_added)
    val likeRemovedMessage = stringResource(R.string.library_liked_removed)
    LaunchedEffect(events, undoLabel, savedMessage, likeAddedMessage, likeRemovedMessage, snackbarHostState) {
        events.collect { event ->
            val undo = when (event) {
                is CustomListWriteEvent.LikeSaved -> ({ onUndoLike(event.itemKey, event.previousLiked) })
                is CustomListWriteEvent.PersonalSaved -> ({ onUndoPersonal(event) })
                is CustomListWriteEvent.Hidden -> ({ onUndoHide(event.targets) })
                is CustomListWriteEvent.RatingSaved -> null
            }
            val message = if (event is CustomListWriteEvent.LikeSaved) {
                if (event.previousLiked) likeRemovedMessage else likeAddedMessage
            } else {
                savedMessage
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = undo?.let { undoLabel },
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }
}
