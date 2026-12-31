package com.alfifi.tvtracker.feature.browse.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.browse.BrowseViewModel

/**
 * Public entry point of the browse feature. Hosts the tabs, the filter sheet and the search
 * overlay; media taps navigate to the details screen, people navigate to the person screen.
 *
 * The screen doubles as the drill-down of the explore feed: with a [section] it opens the full
 * grid behind that section (its query is applied instead of the restored one), and [onBack] adds
 * the navigation arrow that returns to the feed.
 */
@Composable
fun BrowseRoute(
    onPersonClick: (Long) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    section: ExploreSectionType? = null,
    kind: MediaKind = MediaKind.MOVIE,
    animeOnly: Boolean = false,
    title: String? = null,
    openSearch: Boolean = false,
    onBack: (() -> Unit)? = null,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagingData.collectAsLazyPagingItems()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchOpen by rememberSaveable { mutableStateOf(openSearch) }
    var filterSheetOpen by rememberSaveable { mutableStateOf(false) }

    // The drill-down query wins over the restored browse query — and it is applied once.
    LaunchedEffect(section, kind, animeOnly) {
        applyGridQuery(viewModel, section, kind, animeOnly)
    }

    if (searchOpen) {
        SearchRoute(
            onBack = {
                if (openSearch) {
                    // The screen was opened *for* the search (from the feed): pop it directly so
                    // the grid underneath is never rendered for a frame — that frame is what the
                    // user saw as "the old explore flashing back".
                    onBack?.invoke()
                } else {
                    searchOpen = false
                }
            },
            onPersonClick = onPersonClick,
            onMediaClick = onMediaClick,
            // The live category is authoritative once the entry query is applied; the entry key
            // still wins on the very first frame before the restore/effect lands.
            animeOnly = state.filters.animeOnly || animeOnly,
            modifier = modifier,
        )
    } else {
        BrowseContent(
            state = state,
            pagingItems = pagingItems,
            snackbarHostState = snackbarHostState,
            onTabSelect = viewModel::onTabSelected,
            onTrendingKindSelect = viewModel::onTrendingKindSelected,
            onRefresh = viewModel::onRefresh,
            onOpenSearch = { searchOpen = true },
            onOpenFilters = { filterSheetOpen = true },
            onMediaClick = onMediaClick,
            onMediaLongClick = onAddToList,
            drillDown = section != null,
            title = title,
            onBack = onBack,
            modifier = modifier,
        )
    }

    if (filterSheetOpen) {
        TvFilterSheet(
            filters = state.filters,
            genres = state.genres,
            providers = state.providers,
            genresFailed = state.genresFailed,
            providersFailed = state.providersFailed,
            loading = state.metadataLoading,
            onRetryMetadata = viewModel::onRetryMetadata,
            onDismiss = { filterSheetOpen = false },
            onApply = { updated ->
                filterSheetOpen = false
                // Filters applied inside an explore drill-down belong to that session only:
                // persisting the section query (mode, sort) leaked it into later browse entries.
                viewModel.onFiltersApplied(updated, persist = section == null)
            },
        )
    }
}

/** Routes one grid entry (section drill-down or the anime scope) into the ViewModel. */
private fun applyGridQuery(
    viewModel: BrowseViewModel,
    section: ExploreSectionType?,
    kind: MediaKind,
    animeOnly: Boolean,
) {
    if (section != null) {
        viewModel.onSectionSelected(section = section, kind = kind, animeOnly = animeOnly)
    } else {
        viewModel.onAnimeScopeSelected(kind = kind, animeOnly = animeOnly)
    }
}
