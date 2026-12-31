package com.alfifi.tvtracker.feature.library.ui

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.PinnedListDetailViewModel
import com.alfifi.tvtracker.feature.library.PinnedListFeedback
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.PinnedListWriteEvent
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.RatedCategory
import kotlinx.coroutines.flow.SharedFlow

/**
 * Public entry point of one pinned list.
 *
 * Every action is wired to the media-level repository through the view model: the row's rating,
 * like, review and removal are the user's global personal state, not values stored for this list.
 */
@Suppress("LongMethod")
@Composable
fun PinnedListDetailRoute(
    kind: PinnedListKind,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenRatedCategory: (RatedCategory) -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
    category: RatedCategory? = null,
    viewModel: PinnedListDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(kind, category) { viewModel.bind(kind, category) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(state.feedback) {
        val feedback = state.feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(feedbackMessage(feedback, resources))
        viewModel.onFeedbackShown()
    }

    PersonalWriteSnackbar(
        viewModel.writeEvents,
        snackbarHostState,
        viewModel::onUndoLike,
        viewModel::onUndoPersonal,
        viewModel::onUndoEpisodePersonal,
        viewModel::onUndoRemove,
        viewModel::onUndoRemoveEpisode,
    )

    // Rows are keyed by the same key the media row uses, so the callbacks resolve the entry that
    // produced the row without carrying a parallel list through the renderer.
    val entryByKey = remember(state.entries) { state.entries.associateBy { it.key } }
    val callbacks = remember(viewModel, entryByKey, onMediaClick) {
        ItemCallbacks(
            onItemClick = { item -> item.toSummary()?.let(onMediaClick) },
            onRate = { item -> entryByKey[item.key]?.let(viewModel::onRatingOpen) },
            onLike = { item -> entryByKey[item.key]?.let(viewModel::onToggleLike) },
            onRemove = { item -> entryByKey[item.key]?.let(viewModel::onRemove) },
            onEditImages = {},
            onToggleSelection = {},
            onLongPress = {},
            onToggleCover = {},
            onHide = {},
        )
    }

    PinnedListDetailContent(
        state = state,
        snackbarHostState = snackbarHostState,
        callbacks = callbacks,
        onBack = onBack,
        onKindFilter = viewModel::onKindFilter,
        onSort = viewModel::onSort,
        onViewModeToggle = viewModel::onViewModeToggle,
        onOpenRatedCategory = onOpenRatedCategory,
        onEpisodeEdit = viewModel::onEpisodeRatingOpen,
        onEpisodeRemove = viewModel::onRemoveEpisode,
        onRatingDismiss = viewModel::onRatingDismiss,
        onSavePersonal = viewModel::onSavePersonal,
        onEpisodeRatingDismiss = viewModel::onEpisodeRatingDismiss,
        onSaveEpisodePersonal = viewModel::onSaveEpisodePersonal,
        onWatchedCategory = viewModel::onWatchedCategory,
        onRetry = viewModel::onRetry,
        onMediaClick = onMediaClick,
        onExplore = onExplore,
        modifier = modifier,
    )
}

/**
 * The snackbar text of one feedback. A named helper keeps the route composable short and every
 * feedback's wording next to the others.
 */
private fun feedbackMessage(feedback: PinnedListFeedback, resources: Resources): String =
    when (feedback) {
        PinnedListFeedback.WriteFailed ->
            resources.getString(R.string.library_pinned_write_failed)
    }

/**
 * The undo window for a personal write, kept out of the route so every save gets its own effect.
 * A removal's snackbar and a rating's snackbar must not replace each other.
 */
@Composable
@Suppress("LambdaParameterInRestartableEffect") // the flow itself is the restart key
private fun PersonalWriteSnackbar(
    events: SharedFlow<PinnedListWriteEvent>,
    snackbarHostState: SnackbarHostState,
    onUndoLike: (Long, String, Boolean) -> Unit,
    onUndoPersonal: (PinnedListWriteEvent.PersonalSaved) -> Unit,
    onUndoEpisodePersonal: (PinnedListWriteEvent.EpisodePersonalSaved) -> Unit,
    onUndoRemove: (PinnedListWriteEvent.Removed) -> Unit,
    onUndoEpisodeRemove: (PinnedListWriteEvent.EpisodeRemoved) -> Unit,
) {
    val resources = LocalResources.current
    val undoLabel = stringResource(R.string.library_undo)
    val savedMessage = stringResource(R.string.library_personal_saved)
    val likeAddedMessage = stringResource(R.string.library_liked_added)
    val likeRemovedMessage = stringResource(R.string.library_liked_removed)
    LaunchedEffect(
        events,
        undoLabel,
        savedMessage,
        likeAddedMessage,
        likeRemovedMessage,
        snackbarHostState,
    ) {
        events.collect { event ->
            val undo = when (event) {
                is PinnedListWriteEvent.LikeSaved ->
                    ({ onUndoLike(event.mediaId, event.mediaType, event.previousLiked) })
                is PinnedListWriteEvent.PersonalSaved -> ({ onUndoPersonal(event) })
                is PinnedListWriteEvent.EpisodePersonalSaved -> ({ onUndoEpisodePersonal(event) })
                is PinnedListWriteEvent.Removed -> ({ onUndoRemove(event) })
                is PinnedListWriteEvent.EpisodeRemoved -> ({ onUndoEpisodeRemove(event) })
            }
            val message = when (event) {
                is PinnedListWriteEvent.LikeSaved ->
                    if (event.previousLiked) likeRemovedMessage else likeAddedMessage
                is PinnedListWriteEvent.Removed ->
                    resources.getString(R.string.library_pinned_removed, event.entry.title)
                is PinnedListWriteEvent.EpisodeRemoved ->
                    resources.getString(R.string.library_rated_episode_removed)
                else -> savedMessage
            }
            val defaultDuration = SnackbarDuration.Short
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = undoLabel,
                // A removal's only way back is the undo action, so its window must be long
                // enough to read the row and reach the button (likes/saves stay short).
                duration = if (event is PinnedListWriteEvent.Removed ||
                    event is PinnedListWriteEvent.EpisodeRemoved
                ) {
                    SnackbarDuration.Long
                } else {
                    defaultDuration
                },
            )
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }
}
