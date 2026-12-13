package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.explore.ExploreViewModel
import com.alfifi.tvtracker.feature.explore.RecommendationActions

/**
 * Public entry point of the explore feature.
 *
 * The screen is the Trakt-style «Discover» feed rebuilt with Material 3: a scrollable stack of
 * poster sections (trending, new releases, anticipated, popular) over a hero backdrop.
 * A media tap opens the details screen, a long press opens the quick "add to list" sheet.
 *
 * The section header is the drill-down: «عرض الكل» opens the full grid behind that section
 * ([onSeeAllSection]), and the search action opens the grid with the search overlay
 * ([onSearchClick]).
 *
 * [searchActionModifier] and [kindSwitchModifier] are the shell's first-run tour highlights,
 * applied to the search action and the kind switch; empty everywhere else.
 */
@Composable
fun ExploreRoute(
    onMediaClick: (MediaSummary) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
    onSeeAllSection: (ExploreSectionType, MediaKind, Boolean) -> Unit,
    onSearchClick: (MediaKind, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    searchActionModifier: Modifier = Modifier,
    kindSwitchModifier: Modifier = Modifier,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val recommendationActions = remember(viewModel) {
        RecommendationActions(
            onShowReason = viewModel::onShowReason,
            onHide = viewModel::onHideRecommendation,
            onDismissReason = viewModel::onDismissReason,
            onUndoHide = viewModel::onUndoHide,
            onMessageShown = viewModel::onMessageShown,
        )
    }

    ExploreContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onKindSelect = viewModel::onSegmentSelected,
        onToggleSection = viewModel::onToggleSection,
        onSeeAllSection = { section ->
            // الأنمي — أفلام drills into the movie kind; every other anime section is series.
            val kind = if (section == ExploreSectionType.ANIME_FILMS) {
                MediaKind.MOVIE
            } else {
                state.kind
            }
            onSeeAllSection(section, kind, state.animeOnly)
        },
        onSearchClick = { onSearchClick(state.kind, state.animeOnly) },
        onRefresh = viewModel::refresh,
        onRetryRecommendations = viewModel::onRetryRecommendations,
        onDismissRefreshFailure = viewModel::onRefreshFailureDismissed,
        onMediaClick = onMediaClick,
        onMediaLongClick = onAddToList,
        recommendationActions = recommendationActions,
        modifier = modifier,
        searchActionModifier = searchActionModifier,
        kindSwitchModifier = kindSwitchModifier,
    )
}
