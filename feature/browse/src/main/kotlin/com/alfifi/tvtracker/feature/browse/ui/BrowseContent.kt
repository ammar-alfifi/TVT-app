@file:Suppress("TooManyFunctions") // cohesive browse grid + tab composables

package com.alfifi.tvtracker.feature.browse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvKindSwitch
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.browse.BrowseTab
import com.alfifi.tvtracker.feature.browse.BrowseUiState
import com.alfifi.tvtracker.feature.browse.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseContent(
    state: BrowseUiState,
    pagingItems: LazyPagingItems<MediaSummary>,
    snackbarHostState: SnackbarHostState,
    onTabSelect: (BrowseTab) -> Unit,
    onTrendingKindSelect: (MediaKind) -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFilters: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    drillDown: Boolean,
    title: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            BrowseTopBar(
                state = state,
                drillDown = drillDown,
                title = title,
                onBack = onBack,
                onTabSelect = onTabSelect,
                onOpenSearch = onOpenSearch,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (drillDown) {
                if (!state.filters.animeOnly) {
                    TvKindSwitch(kind = state.filters.kind, onKindSelect = onTrendingKindSelect)
                }
                // Every expansion offers the filter sheet — the IMDb rows too: the mediator
                // applies their genres/year/vote floor locally over the chart (their order
                // stays the ranking's, so the sheet hides sort/providers for those modes).
                ActiveFiltersRow(filters = state.filters, onOpenFilters = onOpenFilters)
            } else if (state.tab == BrowseTab.TRENDING) {
                TvKindSwitch(kind = state.filters.kind, onKindSelect = onTrendingKindSelect)
            } else {
                ActiveFiltersRow(filters = state.filters, onOpenFilters = onOpenFilters)
            }
            // A new tab/scope starts at the top instead of inheriting the previous feed's offset.
            androidx.compose.runtime.key(state.tab, state.filters.kind, state.filters.animeOnly) {
                BrowseGrid(
                    pagingItems = pagingItems,
                    onRefresh = onRefresh,
                    onMediaClick = onMediaClick,
                    onMediaLongClick = onMediaLongClick,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * The app bar of the browse grid: the title (the explore section in a drill-down), the search
 * action, an optional back arrow, and — outside a drill-down — the Movies/Series/Anime/Trending tabs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseTopBar(
    state: BrowseUiState,
    drillDown: Boolean,
    title: String?,
    onBack: (() -> Unit)?,
    onTabSelect: (BrowseTab) -> Unit,
    onOpenSearch: () -> Unit,
) {
    Column {
        TopAppBar(
            title = { Text(text = title ?: stringResource(R.string.browse_title)) },
            navigationIcon = {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.browse_back),
                        )
                    }
                }
            },
            actions = {
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.browse_search),
                    )
                }
            },
        )
        // The drill-down has no tabs: the explore section already defines the query. The three
        // tabs are the app's one segmented control, not a second tab language of their own.
        if (!drillDown) {
            TvSegmentedControl(
                labels = BrowseTab.entries.map { tab -> stringResource(tab.labelRes()) },
                selectedIndex = BrowseTab.entries.indexOf(state.tab),
                onSelect = { index -> onTabSelect(BrowseTab.entries[index]) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            )
        }
    }
}

/** The two modes that list the IMDb universe — their order is fixed by the ranking. */
private fun BrowseMode.isImdbRanking(): Boolean =
    this == BrowseMode.IMDB_VOTED || this == BrowseMode.IMDB_RATED

@Composable
internal fun BrowseTab.labelRes(): Int = when (this) {
    BrowseTab.MOVIES -> R.string.browse_tab_movies
    BrowseTab.SERIES -> R.string.browse_tab_series
    BrowseTab.ANIME -> R.string.browse_tab_anime
    BrowseTab.TRENDING -> R.string.browse_tab_trending
}

@Composable
internal fun SortOption.labelRes(): Int = when (this) {
    SortOption.POPULARITY -> R.string.sort_popularity
    SortOption.RATING -> R.string.sort_rating
    SortOption.NEWEST -> R.string.sort_newest
    SortOption.OLDEST -> R.string.sort_oldest
}

@Composable
private fun ActiveFiltersRow(
    filters: BrowseFilters,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = filters.hasActiveFilters,
            onClick = onOpenFilters,
            label = { Text(text = stringResource(R.string.browse_filters)) },
            leadingIcon = {
                Icon(imageVector = Icons.Filled.Tune, contentDescription = null)
            },
        )
        Spacer(modifier = Modifier.width(TvSpacing.xs))
        Text(
            text = filters.summary(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BrowseFilters.summary(): String {
    if (!hasActiveFilters) return stringResource(R.string.browse_no_filters)
    val selectedYear = year
    val parts = buildList {
        if (includedGenres.isNotEmpty()) {
            add(stringResource(R.string.browse_summary_genres, includedGenres.size))
        }
        if (selectedYear != null) add(stringResource(R.string.browse_summary_year, selectedYear))
        // The IMDb modes' order is the ranking itself, never the sheet's sort.
        if (!mode.isImdbRanking()) add(stringResource(sort.labelRes()))
        if (providerIds.isNotEmpty()) {
            add(stringResource(R.string.browse_summary_providers, providerIds.size))
        }
        if (minImdbVotes != BrowseFilters.DEFAULT_MIN_IMDB_VOTES) {
            add(
                pluralStringResource(
                    R.plurals.browse_summary_votes,
                    minImdbVotes,
                    minImdbVotes,
                ),
            )
        }
    }
    return parts.joinToString(separator = " · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseGrid(
    pagingItems: LazyPagingItems<MediaSummary>,
    onRefresh: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val refreshState = pagingItems.loadState.refresh
    PullToRefreshBox(
        isRefreshing = refreshState is LoadState.Loading,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        when {
            refreshState is LoadState.Error && pagingItems.itemCount == 0 -> TvErrorSection(
                message = stringResource(R.string.browse_error),
                onRetry = { pagingItems.retry() },
            )

            refreshState is LoadState.Loading && pagingItems.itemCount == 0 -> BrowseSkeletonGrid(
                modifier = Modifier.fillMaxSize(),
            )

            pagingItems.itemCount == 0 -> TvStateSection(
                title = stringResource(R.string.browse_empty_title),
                description = stringResource(R.string.browse_empty_desc),
            )

            else -> Column(modifier = Modifier.fillMaxSize()) {
                // Without this, a failed refresh over a warm cache looked exactly like a fresh feed.
                if (refreshState is LoadState.Error) {
                    StaleContentBanner(onRetry = { pagingItems.retry() })
                }
                BrowsePosterGrid(
                    pagingItems = pagingItems,
                    onMediaClick = onMediaClick,
                    onMediaLongClick = onMediaLongClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** A failed refresh must not pose as fresh content: name the cached feed and offer a retry. */
@Composable
private fun StaleContentBanner(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.browse_refresh_error),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(text = stringResource(R.string.browse_retry))
            }
        }
    }
}

@Composable
private fun BrowsePosterGrid(
    pagingItems: LazyPagingItems<MediaSummary>,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    BoxWithAdaptiveColumns(modifier = modifier) { columns ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = TvSpacing.sm, vertical = TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(
                count = pagingItems.itemCount,
                key = pagingItems.itemKey { media -> media.mediaId },
            ) { index ->
                val media = pagingItems[index]
                if (media != null) {
                    TvMediaPosterCard(
                        media = media,
                        onClick = { onMediaClick(media) },
                        onLongClick = { onMediaLongClick(media) },
                    )
                } else {
                    PosterPlaceholder()
                }
            }
            if (pagingItems.loadState.append is LoadState.Loading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(TvSpacing.md),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.semantics { contentDescription = loadingDescription }
                        )
                    }
                }
            }
            if (pagingItems.loadState.append is LoadState.Error) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    AppendErrorFooter(onRetry = { pagingItems.retry() })
                }
            }
        }
    }
}

@Composable
private fun AppendErrorFooter(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(TvSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.browse_footer_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onRetry) {
            Text(text = stringResource(R.string.browse_retry))
        }
    }
}

/** Poster-shaped skeletons shown on the very first load, so the grid never pops in abruptly. */
@Composable
private fun BrowseSkeletonGrid(modifier: Modifier = Modifier) {
    BoxWithAdaptiveColumns(modifier = modifier) { columns ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = TvSpacing.sm, vertical = TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            userScrollEnabled = false,
            modifier = Modifier.fillMaxSize(),
        ) {
            items(count = SKELETON_CARD_COUNT) { _ ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(POSTER_ASPECT_RATIO)
                        .clip(MaterialTheme.shapes.medium),
                ) {
                    ShimmerBox(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun PosterPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(POSTER_ASPECT_RATIO)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
private fun BoxWithAdaptiveColumns(
    modifier: Modifier = Modifier,
    content: @Composable (columns: Int) -> Unit,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier) {
        content(columnsFor(maxWidth))
    }
}

private fun columnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> COLUMNS_MEDIUM
    else -> COLUMNS_EXPANDED
}

private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val COLUMNS_COMPACT = 3
private const val COLUMNS_MEDIUM = 5
private const val COLUMNS_EXPANDED = 7
private const val POSTER_ASPECT_RATIO = 2f / 3f
private const val SKELETON_CARD_COUNT = 12
