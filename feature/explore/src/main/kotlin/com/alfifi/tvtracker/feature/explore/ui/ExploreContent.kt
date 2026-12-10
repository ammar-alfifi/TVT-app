@file:Suppress("TooManyFunctions") // one cohesive explore screen

package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.component.rememberShimmerSweep
import com.alfifi.tvtracker.core.ui.component.title
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.ExploreMessage
import com.alfifi.tvtracker.feature.explore.ExploreUiState
import com.alfifi.tvtracker.feature.explore.R
import com.alfifi.tvtracker.feature.explore.RecommendationActions
import com.alfifi.tvtracker.feature.explore.RecommendationUiState

/**
 * The explore screen.
 *
 * It is the Material 3 translation of Trakt's «Discover» feed: a hero header over the trending
 * backdrop, then one collapsible section per row of posters (trending, new releases, anticipated,
 * …). The media kind (movies / series) is switched from the chips under the top bar.
 *
 * The chips live outside the state branches on purpose: they are the one control that must stay
 * reachable while a feed loads, and unmounting them made the whole bar jump on every kind switch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExploreContent(
    state: ExploreUiState,
    snackbarHostState: SnackbarHostState,
    onKindSelect: (MediaKind, Boolean) -> Unit,
    onAnimeCountrySelect: (String?) -> Unit,
    onToggleSection: (ExploreSectionType) -> Unit,
    onSeeAllSection: (ExploreSectionType) -> Unit,
    onSearchClick: () -> Unit,
    onRefresh: () -> Unit,
    onRetryRecommendations: () -> Unit,
    onDismissRefreshFailure: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    recommendationActions: RecommendationActions,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val refreshFailedMessage = stringResource(R.string.explore_refresh_failed)
    val dismissFailure by rememberUpdatedState(onDismissRefreshFailure)

    // A refresh that fails while rows are on screen keeps the rows; the bar reports it instead of
    // blanking the feed the user is reading.
    LaunchedEffect(state.refreshFailed) {
        if (state.refreshFailed) {
            snackbarHostState.showSnackbar(refreshFailedMessage)
            dismissFailure()
        }
    }

    RecommendationMessageEffect(snackbarHostState, state.message, recommendationActions)

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ExploreTopBar(onSearchClick = onSearchClick)
        },
    ) { padding ->
        ExploreBody(
            state = state,
            listState = listState,
            padding = padding,
            onKindSelect = onKindSelect,
            onAnimeCountrySelect = onAnimeCountrySelect,
            onToggleSection = onToggleSection,
            onSeeAllSection = onSeeAllSection,
            onRefresh = onRefresh,
            onRetryRecommendations = onRetryRecommendations,
            onMediaClick = onMediaClick,
            onMediaLongClick = onMediaLongClick,
            recommendationActions = recommendationActions,
        )
    }

    state.reasonSheet?.let { pick ->
        RecommendationReasonSheet(
            recommendation = pick,
            onDismiss = recommendationActions.onDismissReason,
            onHide = { recommendationActions.onHide(pick) },
        )
    }
}

/** Pull-to-refresh, the kind chips and the three feed states — the part that has nothing to announce. */
@Composable
private fun ExploreBody(
    state: ExploreUiState,
    listState: LazyListState,
    padding: PaddingValues,
    onKindSelect: (MediaKind, Boolean) -> Unit,
    onAnimeCountrySelect: (String?) -> Unit,
    onToggleSection: (ExploreSectionType) -> Unit,
    onSeeAllSection: (ExploreSectionType) -> Unit,
    onRefresh: () -> Unit,
    onRetryRecommendations: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    recommendationActions: RecommendationActions,
) {
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .padding(padding)
            .fillMaxSize(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ExploreSegmentSwitch(state = state, onKindSelect = onKindSelect)
            if (state.animeOnly) {
                AnimeCountryChips(state = state, onCountrySelect = onAnimeCountrySelect)
            }
            when {
                state.sections.isNotEmpty() -> ExploreFeed(
                    state = state,
                    listState = listState,
                    onToggleSection = onToggleSection,
                    onSeeAll = onSeeAllSection,
                    onRetry = onRefresh,
                    onRetryRecommendations = onRetryRecommendations,
                    onMediaClick = onMediaClick,
                    onMediaLongClick = onMediaLongClick,
                    onShowReason = recommendationActions.onShowReason,
                    modifier = Modifier.weight(1f),
                )

                state.loading -> ExploreSkeletonFeed(
                    animeOnly = state.animeOnly,
                    recommendations = state.recommendations,
                    onRetryRecommendations = onRetryRecommendations,
                    onMediaClick = onMediaClick,
                    onMediaLongClick = onMediaLongClick,
                    onShowReason = recommendationActions.onShowReason,
                    onSeeAll = onSeeAllSection,
                    modifier = Modifier.weight(1f),
                )

                else -> ExploreErrorState(
                    onRetry = onRefresh,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The three Explore presentations (ANIME_SUPPORT D3): Movies | Series | Anime.
 *
 * The third segment is a presentation scope over the binary kinds, not a third kind: it sets
 * the anime presentation flag (the underlying kind stays Series, which the Anime feed spans).
 * Returning to Movies/Series restores the default anime-free feed exactly as before.
 */
@Composable
private fun ExploreSegmentSwitch(
    state: ExploreUiState,
    onKindSelect: (MediaKind, Boolean) -> Unit,
) {
    TvSegmentedControl(
        labels = listOf(
            stringResource(com.alfifi.tvtracker.core.ui.R.string.kind_movies),
            stringResource(com.alfifi.tvtracker.core.ui.R.string.kind_series),
            stringResource(com.alfifi.tvtracker.core.ui.R.string.kind_anime),
        ),
        selectedIndex = when {
            state.animeOnly -> 2
            state.kind == MediaKind.MOVIE -> 0
            else -> 1
        },
        onSelect = { index ->
            when (index) {
                0 -> onKindSelect(MediaKind.MOVIE, false)
                1 -> onKindSelect(MediaKind.SERIES, false)
                else -> onKindSelect(MediaKind.SERIES, true)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    )
}

/**
 * The Anime tab's origin-country chips (Card 4): All/Japan always; China/Korea appear only
 * while «include donghua» is on — no dead chips. The filter itself is local, over the raw
 * origin stored on each row.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AnimeCountryChips(
    state: ExploreUiState,
    onCountrySelect: (String?) -> Unit,
) {
    val options = buildList {
        add(null to stringResource(com.alfifi.tvtracker.core.ui.R.string.anime_country_all))
        add("JP" to stringResource(com.alfifi.tvtracker.core.ui.R.string.anime_country_japan))
        if (state.includeDonghuaInAnime) {
            add("CN" to stringResource(com.alfifi.tvtracker.core.ui.R.string.anime_country_china))
            add("KR" to stringResource(com.alfifi.tvtracker.core.ui.R.string.anime_country_korea))
        }
    }
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        options.forEach { (country, label) ->
            androidx.compose.material3.FilterChip(
                selected = state.animeCountry == country,
                onClick = { onCountrySelect(country) },
                label = { Text(text = label, maxLines = 1) },
            )
        }
    }
}

/**
 * Reports a hidden pick and owns its undo.
 *
 * The row no longer carries the title, so this snackbar is the only way back without leaving the
 * screen; [SnackbarDuration.Long] buys the time to notice that something disappeared.
 */
@Composable
private fun RecommendationMessageEffect(
    snackbarHostState: SnackbarHostState,
    message: ExploreMessage?,
    actions: RecommendationActions,
) {
    val hiddenMessage = stringResource(R.string.recommendation_hidden)
    val undoLabel = stringResource(R.string.recommendation_undo)
    LaunchedEffect(message) {
        val hidden = message as? ExploreMessage.RecommendationHidden ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = hiddenMessage,
            actionLabel = undoLabel,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            actions.onUndoHide(hidden.mediaType, hidden.mediaId, hidden.kind)
        } else {
            actions.onMessageShown()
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
    onRetry: () -> Unit,
    onRetryRecommendations: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    onShowReason: (Recommendation) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        state = listState,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.lg),
        contentPadding = PaddingValues(bottom = TvSpacing.xl),
    ) {
        item(key = HERO_KEY) {
            ExploreHero(hero = state.hero, onMediaClick = onMediaClick)
        }
        item(key = RECOMMENDATIONS_KEY) {
            ForYouBlock(
                state = state.recommendations,
                onRetry = onRetryRecommendations,
                onMediaClick = onMediaClick,
                onMediaLongClick = onMediaLongClick,
                onShowReason = onShowReason,
            )
        }
        items(items = state.sections, key = { it.type.name }) { section ->
            ExploreSectionBlock(
                section = section,
                onToggleCollapse = onToggleSection,
                onSeeAll = onSeeAll,
                onRetry = onRetry,
                onMediaClick = onMediaClick,
                onMediaLongClick = onMediaLongClick,
            )
        }
    }
}

/**
 * The first-load feed: the same skeleton the sections use, with the real headers already in place.
 *
 * The headers are static strings, so there is no reason to hide them while the rows load — showing
 * them keeps the screen recognisable from the first frame and leaves only the posters to shimmer.
 * Everything shares one sweep, so the feed glints as a single wave.
 */
@Composable
private fun ExploreSkeletonFeed(
    animeOnly: Boolean,
    recommendations: RecommendationUiState,
    onRetryRecommendations: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    onShowReason: (Recommendation) -> Unit,
    onSeeAll: (ExploreSectionType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sweep = rememberShimmerSweep()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.lg),
        contentPadding = PaddingValues(bottom = TvSpacing.xl),
    ) {
        item(key = HERO_KEY) {
            ExploreHeroSkeleton(sweep = sweep)
        }
        item(key = RECOMMENDATIONS_KEY) {
            ForYouBlock(
                state = recommendations,
                onRetry = onRetryRecommendations,
                onMediaClick = onMediaClick,
                onMediaLongClick = onMediaLongClick,
                onShowReason = onShowReason,
            )
        }
        val skeletonTypes = if (animeOnly) {
            com.alfifi.tvtracker.core.domain.model.ANIME_EXPLORE_SECTION_TYPES
        } else {
            ExploreSectionType.entries
        }
        items(items = skeletonTypes, key = { it.name }) { type ->
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                ExploreSectionHeader(
                    title = type.title(),
                    collapsed = false,
                    // The header opens the full grid behind the section even before its preview
                    // arrives, so it stays a live control while the posters shimmer.
                    onSeeAll = { onSeeAll(type) },
                    onToggleCollapse = {},
                )
                ExploreSectionSkeleton(sweep = sweep)
            }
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
            Spacer(modifier = Modifier.width(TvSpacing.xs))
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

/**
 * The hero header: the backdrop of the top trending title under a scrim, with the title of that
 * title at the bottom — the visual anchor Trakt puts behind its discover header.
 *
 * The whole header opens that title: it is the largest target on the first screen, and leaving it
 * inert made the most prominent element of the app do nothing when tapped. The skeleton uses the
 * same height, so nothing moves when the title arrives.
 */
@Composable
private fun ExploreHero(
    hero: MediaSummary?,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(exploreHeroHeight())
            .clickable(
                enabled = hero != null,
                onClickLabel = hero?.title.orEmpty(),
            ) { hero?.let { onMediaClick(it) } },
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
                .background(exploreHeroScrim(MaterialTheme.colorScheme.background)),
        )
        if (hero != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = TvSpacing.md, vertical = TvSpacing.sm),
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
private const val RECOMMENDATIONS_KEY = "recommendations"
