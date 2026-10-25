@file:Suppress("TooManyFunctions") // one cohesive explore screen

package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.TvKindSwitch
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.explore.ExploreUiState
import com.alfifi.tvtracker.feature.explore.R

/**
 * The explore screen.
 *
 * It is the Material 3 translation of Trakt's «Discover» feed: a hero header over the trending
 * backdrop, then one collapsible section per row of posters (trending, new releases, anticipated,
 * popular). The media kind (movies / series) is switched from the chip in the top bar, exactly the
 * role the filter button plays in the original app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExploreContent(
    state: ExploreUiState,
    snackbarHostState: SnackbarHostState,
    onKindSelect: (MediaKind) -> Unit,
    onToggleSection: (ExploreSectionType) -> Unit,
    onSeeAllSection: (ExploreSectionType) -> Unit,
    onSearchClick: () -> Unit,
    onRefresh: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ExploreTopBar(onSearchClick = onSearchClick)
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.sections.isNotEmpty(),
            onRefresh = onRefresh,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when {
                state.loading && state.sections.isEmpty() -> ExploreLoadingState()

                state.failed -> ExploreErrorState(onRetry = onRefresh)

                else -> Column(modifier = Modifier.fillMaxSize()) {
                    TvKindSwitch(kind = state.kind, onKindSelect = onKindSelect)
                    ExploreFeed(
                        state = state,
                        listState = listState,
                        onToggleSection = onToggleSection,
                        onSeeAll = onSeeAllSection,
                        onMediaClick = onMediaClick,
                        onMediaLongClick = onMediaLongClick,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** The scrollable feed: the hero header plus one block per explore section. */
@Composable
private fun ExploreFeed(
    state: ExploreUiState,
    listState: LazyListState,
    onToggleSection: (ExploreSectionType) -> Unit,
    onSeeAll: (ExploreSectionType) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        state = listState,
        verticalArrangement = Arrangement.spacedBy(28.dp),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = HERO_KEY) {
            ExploreHero(hero = state.hero)
        }
        items(items = state.sections, key = { it.type.name }) { section ->
            ExploreSectionBlock(
                section = section,
                onToggleCollapse = onToggleSection,
                onSeeAll = onSeeAll,
                onMediaClick = onMediaClick,
                onMediaLongClick = onMediaLongClick,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreTopBar(
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = {
            Text(
                text = stringResource(R.string.explore_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        actions = {
            IconButton(onClick = onSearchClick) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.explore_search),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

/**
 * The hero header: the backdrop of the top trending title under a scrim, with the title of that
 * title at the bottom — the visual anchor Trakt puts behind its discover header.
 */
@Composable
private fun ExploreHero(hero: MediaSummary?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT),
    ) {
        val backdrop = hero?.backdropPath
        if (!backdrop.isNullOrBlank()) {
            TvRemoteImage(
                url = TmdbImages.backdrop(backdrop),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.4f to MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                        0.72f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                        1f to MaterialTheme.colorScheme.background,
                    ),
                ),
        )
        if (hero != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.explore_hero_kicker),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = hero.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private const val HERO_KEY = "hero"
private val HERO_HEIGHT = 220.dp
private const val KIND_COUNT = 2
