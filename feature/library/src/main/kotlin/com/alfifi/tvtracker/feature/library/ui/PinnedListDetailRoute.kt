package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.PinnedListDetailViewModel
import com.alfifi.tvtracker.feature.library.PinnedListFeedback
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.RatedCategory

/**
 * Public entry point of one pinned list.
 *
 * Every action is wired to the media-level repository through the view model: the row's rating,
 * like, review and removal are the user's global personal state, not values stored for this list.
 */
@Composable
fun PinnedListDetailRoute(
    kind: PinnedListKind,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenRatedCategory: (RatedCategory) -> Unit,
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
        val message = when (feedback) {
            is PinnedListFeedback.Removed ->
                resources.getString(R.string.library_pinned_removed, feedback.title)

            PinnedListFeedback.EpisodeRemoved ->
                resources.getString(R.string.library_rated_episode_removed)
        }
        snackbarHostState.showSnackbar(message)
        viewModel.onFeedbackShown()
    }

    // Rows are keyed by the same key the media row uses, so the callbacks resolve the entry that
    // produced the row without carrying a parallel list through the renderer.
    val entryByKey = remember(state.entries) { state.entries.associateBy { it.key } }
    val callbacks = remember(viewModel, entryByKey, onMediaClick) {
        ItemCallbacks(
            onItemClick = { item -> item.toSummary()?.let(onMediaClick) },
            onRate = { item -> entryByKey[item.key]?.let(viewModel::onRatingOpen) },
            onLike = { item -> entryByKey[item.key]?.let(viewModel::onToggleLike) },
            onRemove = { item -> entryByKey[item.key]?.let(viewModel::onRemoveRequest) },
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
        onWatchedCategory = viewModel::onWatchedCategory,
        onEpisodeDateOpen = viewModel::onEpisodeDateOpen,
        onEpisodeDateDismiss = viewModel::onEpisodeDateDismiss,
        onEpisodeDateChange = viewModel::onEpisodeDateChange,
        onWatchedEpisodeRemove = viewModel::onWatchedEpisodeRemove,
        onSort = viewModel::onSort,
        onViewModeToggle = viewModel::onViewModeToggle,
        onOpenRatedCategory = onOpenRatedCategory,
        onEpisodeEdit = viewModel::onEpisodeRatingOpen,
        onEpisodeRemove = viewModel::onEpisodeRemoveRequest,
        onRatingDismiss = viewModel::onRatingDismiss,
        onSavePersonal = viewModel::onSavePersonal,
        onEpisodeRatingDismiss = viewModel::onEpisodeRatingDismiss,
        onSaveEpisodePersonal = viewModel::onSaveEpisodePersonal,
        onRemoveDismiss = viewModel::onRemoveDismiss,
        onRemoveConfirm = viewModel::onRemoveConfirm,
        onEpisodeRemoveDismiss = viewModel::onEpisodeRemoveDismiss,
        onEpisodeRemoveConfirm = viewModel::onEpisodeRemoveConfirm,
        onRetry = viewModel::onRetry,
        onMediaClick = onMediaClick,
        modifier = modifier,
    )
}
