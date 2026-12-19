package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.ui.component.RatingFeedbackSheet
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.PinnedListDetailUiState
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.PinnedSort
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.RatedCategory
import com.alfifi.tvtracker.feature.library.WatchedCategory
import com.alfifi.tvtracker.feature.library.data.PinnedListViewMode
import com.alfifi.tvtracker.feature.library.toRow

/**
 * One pinned list: the same rows the custom lists draw, backed by the user's own flags.
 *
 * The list has two shapes — the rich rows (default) and the poster grid — and one ordering/filter
 * row. Both shapes read [PinnedListDetailUiState.visible], so switching the shape never changes
 * which works the list holds.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun PinnedListDetailContent(
    state: PinnedListDetailUiState,
    snackbarHostState: SnackbarHostState,
    callbacks: ItemCallbacks,
    onBack: () -> Unit,
    onKindFilter: (MediaKind?) -> Unit,
    onAnimeOnlyToggle: () -> Unit,
    onWatchedCategory: (WatchedCategory) -> Unit,
    onSort: (PinnedSort) -> Unit,
    onViewModeToggle: () -> Unit,
    onOpenRatedCategory: (RatedCategory) -> Unit,
    onEpisodeEdit: (RatedEpisode) -> Unit,
    onEpisodeRemove: (RatedEpisode) -> Unit,
    onEpisodeShare: (RatedEpisode) -> Unit,
    onEntryShare: (LibraryEntry) -> Unit,
    onRatingDismiss: () -> Unit,
    onSavePersonal: (Double?, Boolean, String?) -> Unit,
    onEpisodeRatingDismiss: () -> Unit,
    onSaveEpisodePersonal: (Double?, Boolean, String?) -> Unit,
    onRemoveDismiss: () -> Unit,
    onRemoveConfirm: () -> Unit,
    onEpisodeRemoveDismiss: () -> Unit,
    onEpisodeRemoveConfirm: () -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val category = state.ratedCategory
    val title = when {
        state.isRatedHub -> stringResource(R.string.library_tab_rated)
        category != null -> stringResource(category.titleRes)
        else -> stringResource(state.kind.titleRes())
    }
    // The hub has no shape of its own, and an episode list is fixed rows: a poster grid would
    // hide the S/E pair that identifies each row.
    val showViewToggle = !state.isRated || (category != null && !category.isEpisodes)

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            PinnedListTopBar(
                title = title,
                viewMode = state.viewMode,
                showViewToggle = showViewToggle,
                onBack = onBack,
                onViewModeToggle = onViewModeToggle,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when {
                state.isRatedHub -> when {
                    // Only the title stream gates the hub. Its two counts are already in the state,
                    // and the heavier episode query used to turn the whole card into a spinner.
                    state.loading -> LibraryLoadingState()
                    state.loadError -> LibraryErrorState(onRetry = onRetry)
                    else -> RatedHub(
                        films = state.ratedFilmCount,
                        series = state.ratedSeriesCount,
                        episodes = state.ratedEpisodeCount,
                        onCategoryClick = onOpenRatedCategory,
                        episodesPending = state.episodesLoading,
                    )
                }

                state.isRated && category == RatedCategory.EPISODES -> when {
                    // The episode stream's own failure, which used to be swallowed: the category
                    // then claimed «لم تقيّم حلقات» over data that exists.
                    state.loadError -> LibraryErrorState(onRetry = onRetry)
                    state.episodesLoading -> LibraryLoadingState()
                    else -> {
                        RatedCategoryControls(
                            countLabel = ratedCategoryCount(
                                RatedCategory.EPISODES,
                                state.visibleEpisodes.size,
                            ),
                            sort = state.sort,
                            onSort = onSort,
                            animeOnly = state.animeOnly,
                            onAnimeOnlyToggle = onAnimeOnlyToggle,
                        )
                        RatedEpisodesList(
                            episodes = state.visibleEpisodes,
                            onMediaClick = onMediaClick,
                            onEdit = onEpisodeEdit,
                            onRemove = onEpisodeRemove,
                            onShare = onEpisodeShare,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                state.loadError -> LibraryErrorState(onRetry = onRetry)
                state.loading -> LibraryLoadingState()
                state.isRated && category != null -> {
                    RatedCategoryControls(
                        countLabel = ratedCategoryCount(category, state.visible.size),
                        sort = state.sort,
                        onSort = onSort,
                        animeOnly = state.animeOnly,
                        onAnimeOnlyToggle = onAnimeOnlyToggle,
                    )
                    RatedTitlesBody(
                        state = state,
                        callbacks = callbacks,
                        onMediaClick = onMediaClick,
                        onEntryShare = onEntryShare,
                        modifier = Modifier.weight(1f),
                    )
                }

                // «تمت المشاهدة» is the works, split by kind: films, series, or both.
                state.isWatched -> {
                    PinnedListControls(
                        kindFilter = state.watchedCategory.kind,
                        animeOnly = state.animeOnly,
                        onAnimeOnlyToggle = onAnimeOnlyToggle,
                        sort = state.sort,
                        onKindFilter = { kind -> onWatchedCategory(WatchedCategory.of(kind)) },
                        onSort = onSort,
                    )
                    if (state.loading) {
                        LibraryLoadingState()
                    } else {
                        PinnedListBody(
                            state = state,
                            callbacks = callbacks,
                            onClearFilter = {},
                            onMediaClick = onMediaClick,
                            onExplore = onExplore,
                            onEntryShare = onEntryShare,
                        )
                    }
                }

                else -> {
                    PinnedListControls(
                        kindFilter = state.kindFilter,
                        animeOnly = state.animeOnly,
                        onAnimeOnlyToggle = onAnimeOnlyToggle,
                        sort = state.sort,
                        onKindFilter = onKindFilter,
                        onSort = onSort,
                    )
                    PinnedListBody(
                        state = state,
                        callbacks = callbacks,
                        onClearFilter = {
                            onKindFilter(null)
                            // The anime filter empties the same list: clearing must lift it
                            // too, or the «filtered empty» state has no way out.
                            if (state.animeOnly) onAnimeOnlyToggle()
                        },
                        onMediaClick = onMediaClick,
                        onExplore = onExplore,
                        onEntryShare = onEntryShare,
                    )
                }
            }
        }
    }

    state.ratingTarget?.let { entry ->
        val item = entry.toRow(0, state.kind)
        RatingFeedbackSheet(
            initialRating = item.personalRating,
            initialLiked = item.isLiked,
            initialReview = item.review,
            stateKey = item.key,
            title = item.title,
            onDismiss = onRatingDismiss,
            onSave = { rating, liked, review -> onSavePersonal(rating, liked, review) },
        )
    }

    state.ratingTargetEpisode?.let { episode ->
        val showTitle = episode.showTitle.ifBlank {
            stringResource(R.string.library_rated_episode_show_fallback)
        }
        val code = stringResource(
            R.string.library_continue_last,
            episode.season,
            episode.episode,
        )
        val subtitle = episode.episodeTitle?.takeIf { it.isNotBlank() }
            ?.let { title -> "$code · $title" }
            ?: code
        RatingFeedbackSheet(
            initialRating = episode.rating,
            initialLiked = episode.isLiked,
            initialReview = episode.review,
            stateKey = episode.key,
            title = showTitle,
            subtitle = subtitle,
            onDismiss = onEpisodeRatingDismiss,
            onSave = { rating, liked, review -> onSaveEpisodePersonal(rating, liked, review) },
        )
    }

    state.pendingRemoval?.let { entry ->
        RemoveFromPinnedDialog(
            kind = state.kind,
            title = entry.title,
            onDismiss = onRemoveDismiss,
            onConfirm = onRemoveConfirm,
        )
    }

    state.pendingRemovalEpisode?.let {
        RemoveRatedEpisodeDialog(
            onDismiss = onEpisodeRemoveDismiss,
            onConfirm = onEpisodeRemoveConfirm,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinnedListTopBar(
    title: String,
    viewMode: PinnedListViewMode,
    showViewToggle: Boolean,
    onBack: () -> Unit,
    onViewModeToggle: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.library_editor_back),
                )
            }
        },
        actions = {
            if (showViewToggle) {
                IconButton(onClick = onViewModeToggle) {
                    when (viewMode) {
                        PinnedListViewMode.ROWS -> Icon(
                            imageVector = Icons.Filled.GridView,
                            contentDescription = stringResource(R.string.library_pinned_view_grid),
                        )

                        PinnedListViewMode.GRID -> Icon(
                            imageVector = Icons.AutoMirrored.Filled.ViewList,
                            contentDescription = stringResource(R.string.library_pinned_view_rows),
                        )
                    }
                }
            }
        },
    )
}

/** The kind chips and the ordering menu — one row that wraps instead of overlapping. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinnedListControls(
    kindFilter: MediaKind?,
    animeOnly: Boolean,
    onAnimeOnlyToggle: () -> Unit,
    sort: PinnedSort,
    onKindFilter: (MediaKind?) -> Unit,
    onSort: (PinnedSort) -> Unit,
) {
    // A flow, not a scroll row: at fontScale 2.0 the three chips no longer fit beside the sort
    // menu, and the scroll row's clipped edge sat exactly under that menu, so «مسلسلات» read as
    // half a word. Wrapping moves the menu to a second line instead of over a chip.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        KindChip(
            label = stringResource(R.string.library_kind_all),
            selected = kindFilter == null,
            onClick = { onKindFilter(null) },
        )
        KindChip(
            label = stringResource(R.string.library_kind_movies),
            selected = kindFilter == MediaKind.MOVIE,
            onClick = { onKindFilter(MediaKind.MOVIE) },
        )
        KindChip(
            label = stringResource(R.string.library_kind_series),
            selected = kindFilter == MediaKind.SERIES,
            onClick = { onKindFilter(MediaKind.SERIES) },
        )
        KindChip(
            label = stringResource(R.string.library_anime_only),
            selected = animeOnly,
            onClick = onAnimeOnlyToggle,
        )
        SortMenu(
            options = sortOptions(),
            selectedIndex = PinnedSort.entries.indexOf(sort),
            onSelect = { index -> onSort(PinnedSort.entries[index]) },
            contentDescription = stringResource(R.string.library_sort_menu),
        )
    }
}

@Composable
internal fun KindChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
internal fun sortOptions(): List<String> = PinnedSort.entries.map { sort ->
    stringResource(
        when (sort) {
            PinnedSort.RECENT -> R.string.library_sort_recent
            PinnedSort.TITLE -> R.string.library_sort_title
            PinnedSort.HIGHEST -> R.string.library_sort_highest
            PinnedSort.LOWEST -> R.string.library_sort_lowest
        },
    )
}

/**
 * The films/series category body: the same rich rows and poster grid as a pinned list, but over
 * the one category the screen was opened for. Its own empty state says "rate works", never "this
 * filter hides everything", because a category is not a filter.
 */
@Composable
private fun RatedTitlesBody(
    state: PinnedListDetailUiState,
    callbacks: ItemCallbacks,
    onMediaClick: (MediaSummary) -> Unit,
    onEntryShare: (LibraryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.visible.isEmpty()) {
        LibraryEmptyState(
            title = stringResource(R.string.library_empty_rated_title),
            description = stringResource(R.string.library_empty_rated_desc),
            modifier = modifier,
        )
        return
    }
    when (state.viewMode) {
        PinnedListViewMode.GRID -> PinnedListGrid(
            state = state,
            onMediaClick = onMediaClick,
            onEntryShare = onEntryShare,
            modifier = modifier,
        )

        PinnedListViewMode.ROWS -> ReorderableItemList(
            items = state.rows,
            modes = ListModes(
                reorderEnabled = false,
                flagBacked = true,
                dateLabelRes = R.string.library_row_dated_rated,
            ),
            callbacks = callbacks,
            onMove = { _, _ -> },
            modifier = modifier,
        )
    }
}

@Composable
private fun PinnedListBody(
    state: PinnedListDetailUiState,
    callbacks: ItemCallbacks,
    onClearFilter: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onExplore: () -> Unit,
    onEntryShare: (LibraryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        state.visible.isEmpty() -> PinnedListEmptyState(
            state = state,
            onClearFilter = onClearFilter,
            onExplore = onExplore,
        )

        state.viewMode == PinnedListViewMode.GRID -> PinnedListGrid(
            state = state,
            onMediaClick = onMediaClick,
            onEntryShare = onEntryShare,
            modifier = modifier,
        )

        else -> ReorderableItemList(
            items = state.rows,
            modes = ListModes(
                reorderEnabled = false,
                flagBacked = true,
                dateLabelRes = state.kind.dateLabelRes,
            ),
            callbacks = callbacks,
            onMove = { _, _ -> },
            modifier = modifier,
        )
    }
}

/** The wording of the one date a pinned list shows: added, watched or rated (none when liked). */
private val PinnedListKind.dateLabelRes: Int?
    get() = when (this) {
        PinnedListKind.WATCHLIST -> R.string.library_row_dated_added
        PinnedListKind.WATCHED -> R.string.library_row_dated_watched
        PinnedListKind.RATED -> R.string.library_row_dated_rated
        PinnedListKind.LIKED -> null
    }

@Composable
private fun PinnedListGrid(
    state: PinnedListDetailUiState,
    onMediaClick: (MediaSummary) -> Unit,
    onEntryShare: (LibraryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = PINNED_CARD_MIN_WIDTH),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvSpacing.md,
            end = TvSpacing.md,
            top = TvSpacing.xs,
            bottom = TvSpacing.lg,
        ),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        items(state.visible, key = { entry -> entry.key }) { entry ->
            val shareable = entry.userRating != null || !entry.review.isNullOrBlank()
            TvLibraryCard(
                entry = entry,
                onClick = { onMediaClick(entry.toSummary()) },
                onShare = if (shareable) {
                    { onEntryShare(entry) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun PinnedListEmptyState(
    state: PinnedListDetailUiState,
    onClearFilter: () -> Unit,
    onExplore: () -> Unit,
) {
    if (state.filteredEmpty) {
        LibraryEmptyState(
            title = stringResource(R.string.library_empty_filtered_title),
            description = stringResource(R.string.library_empty_filtered_desc),
            actionLabel = stringResource(R.string.library_empty_filtered_action),
            onAction = onClearFilter,
        )
    } else {
        val (titleRes, descRes) = when (state.kind) {
            PinnedListKind.WATCHLIST ->
                R.string.library_empty_watchlist_title to R.string.library_empty_watchlist_desc

            PinnedListKind.WATCHED ->
                R.string.library_empty_watched_title to R.string.library_empty_watched_desc

            PinnedListKind.RATED ->
                R.string.library_empty_rated_title to R.string.library_empty_rated_desc

            PinnedListKind.LIKED ->
                R.string.library_empty_liked_title to R.string.library_empty_liked_desc
        }
        // The same shape every other empty surface uses: icon, title, description, and the step
        // that fills the list. Without them this screen's empty state was the one place where
        // "nothing here" was only a sentence.
        LibraryEmptyState(
            title = stringResource(titleRes),
            description = stringResource(descRes),
            actionLabel = stringResource(R.string.library_empty_explore),
            onAction = onExplore,
            icon = when (state.kind) {
                PinnedListKind.WATCHLIST -> Icons.Filled.Bookmark
                PinnedListKind.WATCHED -> Icons.Filled.CheckCircle
                PinnedListKind.RATED -> Icons.Filled.Star
                PinnedListKind.LIKED -> Icons.Filled.Favorite
            },
        )
    }
}

@Composable
private fun RemoveFromPinnedDialog(
    kind: PinnedListKind,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val description = stringResource(
        when (kind) {
            PinnedListKind.WATCHLIST -> R.string.library_pinned_remove_watchlist
            PinnedListKind.WATCHED -> R.string.library_pinned_remove_watched
            PinnedListKind.RATED -> R.string.library_pinned_remove_rated
            PinnedListKind.LIKED -> R.string.library_pinned_remove_liked
        },
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_pinned_remove_title, title)) },
        text = { Text(text = description) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.library_remove_item),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    )
}

@Composable
private fun PinnedListKind.titleRes(): Int = when (this) {
    PinnedListKind.WATCHLIST -> R.string.library_tab_watchlist
    PinnedListKind.WATCHED -> R.string.library_tab_watched
    PinnedListKind.RATED -> R.string.library_tab_rated
    PinnedListKind.LIKED -> R.string.library_tab_liked
}

/** 2:3 posters stay legible at 3 columns on a 393dp phone and at 6+ on a tablet. */
private val PINNED_CARD_MIN_WIDTH = 104.dp
