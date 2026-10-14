package com.alfifi.tvtracker.feature.browse.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.browse.BrowseViewModel

/**
 * Public entry point of the browse feature. Hosts the tabs, the filter sheet and the search
 * overlay; media taps navigate to the details screen, people navigate to the person screen.
 */
@Composable
fun BrowseRoute(
    onPersonClick: (Long) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagingData.collectAsLazyPagingItems()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var filterSheetOpen by rememberSaveable { mutableStateOf(false) }

    if (searchOpen) {
        SearchRoute(
            onBack = { searchOpen = false },
            onPersonClick = onPersonClick,
            onMediaClick = onMediaClick,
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
            modifier = modifier,
        )
    }

    if (filterSheetOpen) {
        TvFilterSheet(
            filters = state.filters,
            genres = state.genres,
            providers = state.providers,
            loading = state.metadataLoading,
            onDismiss = { filterSheetOpen = false },
            onApply = { updated ->
                filterSheetOpen = false
                viewModel.onFiltersApplied(updated)
            },
        )
    }
}
