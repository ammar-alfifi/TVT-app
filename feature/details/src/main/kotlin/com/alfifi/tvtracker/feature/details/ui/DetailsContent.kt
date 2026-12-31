@file:Suppress("TooManyFunctions") // one cohesive screen: header, sheets and section blocks.

package com.alfifi.tvtracker.feature.details.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentalGuideEntry
import com.alfifi.tvtracker.core.domain.model.ParentalSeverity
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.ProviderOffer
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.alfifi.tvtracker.core.ui.component.rememberPosterUrl
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SpoilerInsights
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The ratings sheet and, inside it, the way back to one episode's own sheet: a scored row opens the
 * rating sheet in place of these ratings, so only one sheet is ever on screen.
 */
@Composable
private fun RatingsSheetHost(
    details: MediaDetails,
    state: DetailsUiState,
    onDismiss: () -> Unit,
    onOpenEpisodeRating: (EpisodeItem) -> Unit,
    onRetryEpisodeRatings: () -> Unit,
    revealedEpisodes: Set<Pair<Int, Int>> = emptySet(),
) {
    DetailsRatingsSheet(
        details = details,
        state = state,
        onDismiss = onDismiss,
        revealedEpisodes = revealedEpisodes,
        onRetryEpisodeRatings = onRetryEpisodeRatings,
        onOpenEpisodeRating = { seasonNumber, episodeNumber ->
            state.seasons[seasonNumber]?.episodes
                ?.firstOrNull { it.episodeNumber == episodeNumber }
                ?.let { episode ->
                    onDismiss()
                    onOpenEpisodeRating(episode)
                }
        },
    )
}

/** Scrollable details body: Trakt-style hero, sections, and the M3 sheets those sections open. */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun DetailsContent(
    state: DetailsUiState,
    topBarBottomPx: State<Float>,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onOpenRating: () -> Unit,
    onAddToList: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onRetrySeason: () -> Unit,
    onToggleEpisodeWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onMarkSeason: (Int, Long) -> Unit,
    onMarkSeasonToday: (Int) -> Unit,
    onMarkNext: () -> Unit,
    onUnmarkSeason: (Int) -> Unit,
    onCompleteSeries: (Long) -> Unit,
    onUncompleteSeries: () -> Unit,
    onFinishSeriesTitle: (Long) -> Unit,
    onUncompleteSeriesTitleOnly: () -> Unit,
    onSetSpoilerOverride: (Boolean) -> Unit,
    onClearSpoilerOverride: () -> Unit,
    onOpenEpisodeRating: (EpisodeItem) -> Unit,
    onChangePoster: () -> Unit,
    onRetryEpisodeRatings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.blocked) {
        BlockedContent(modifier = modifier)
        return
    }
    val details = state.details ?: return
    val listState = rememberLazyListState()
    val tabsTopPx = remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val seasonBottomPx = remember { mutableFloatStateOf(0f) }
    val contentTopPx = remember { mutableFloatStateOf(0f) }
    var seasonTab by rememberSaveable { mutableStateOf(SeasonTab.Episodes) }
    val seasonTabsPinned by remember(details.isSeries, details.seasons.isNotEmpty()) {
        derivedStateOf {
            details.isSeries &&
                details.seasons.isNotEmpty() &&
                // At the very end of the page the trailing sections (cast, media, recommendations)
                // own the screen even if a sliver of the last episode is still visible, so the
                // pinned row lets go instead of covering that next section at the bottom edge.
                listState.canScrollForward &&
                tabsTopPx.floatValue <= topBarBottomPx.value &&
                seasonBottomPx.floatValue > topBarBottomPx.value
        }
    }
    val scope = rememberCoroutineScope()
    val tint = rememberPosterTint(
        rememberPosterUrl(details.mediaType, details.mediaId, details.posterPath),
    )

    // Spoiler replacements are pure functions of the loaded details and watch states, so they
    // are memoized once here and handed to the sections as finished values.
    val (currentWatchedSeason, lastWatchedEpisode, watchedEpisodeStills) =
        rememberSpoilerReplacements(details, state)

    var infoOpen by rememberSaveable { mutableStateOf(false) }
    var ratingsOpen by rememberSaveable { mutableStateOf(false) }
    var actionsOpen by rememberSaveable { mutableStateOf(false) }
    var peopleOpen by rememberSaveable { mutableStateOf(false) }
    var trailerToPlay by rememberSaveable { mutableStateOf<String?>(null) }
    var seriesDateOpen by rememberSaveable { mutableStateOf(false) }
    var seriesUncompleteOpen by rememberSaveable { mutableStateOf(false) }

    // Deliberate spoiler reveals live here (not saveable: a recreation forgets them, by design)
    // so the episode list and the ratings sheet judge richness by the same session's reveals.
    // Turning protection on clears them — a reveal granted under the old setting must not carry.
    var revealedEpisodes by remember { mutableStateOf<Set<Pair<Int, Int>>>(emptySet()) }
    LaunchedEffect(state.spoilerProtection) {
        if (state.spoilerProtection) revealedEpisodes = emptySet()
    }

    val onWatchAction: () -> Unit = {
        when {
            state.bulkWorking -> Unit
            !state.isSeries -> onToggleWatchStatus()
            state.effectivelyWatched -> seriesUncompleteOpen = true
            else -> seriesDateOpen = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { contentTopPx.floatValue = it.positionInWindow().y },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp),
        ) {
            detailsSections(
                details = details,
                state = state,
                seasonTab = seasonTab,
                onSeasonTabChange = { seasonTab = it },
                seasonTabsPinned = seasonTabsPinned,
                onSeasonTabsTop = { tabsTopPx.floatValue = it },
                onSeasonBottom = { seasonBottomPx.floatValue = it },
                tint = tint,
                currentWatchedSeason = currentWatchedSeason,
                lastWatchedEpisode = lastWatchedEpisode,
                watchedEpisodeStills = watchedEpisodeStills,
                onMediaClick = onMediaClick,
                onPersonClick = onPersonClick,
                onOpenUrl = onOpenUrl,
                onToggleWatchlist = onToggleWatchlist,
                onToggleWatchStatus = onWatchAction,
                onOpenRating = onOpenRating,
                onSelectSeason = onSelectSeason,
                onRetrySeason = onRetrySeason,
                onToggleEpisodeWatch = onToggleEpisodeWatch,
                onWatchUntil = onWatchUntil,
                onEpisodeWatchDate = onEpisodeWatchDate,
                onMarkSeason = onMarkSeason,
                onMarkSeasonToday = onMarkSeasonToday,
                onMarkNext = onMarkNext,
                onUnmarkSeason = onUnmarkSeason,
                onOpenEpisodeRating = onOpenEpisodeRating,
                onOpenInfo = { infoOpen = true },
                onOpenRatings = { ratingsOpen = true },
                onOpenActions = { actionsOpen = true },
                onOpenPeople = { peopleOpen = true },
                revealedEpisodes = revealedEpisodes,
                onRevealEpisode = { season, episode ->
                    revealedEpisodes = revealedEpisodes + (season to episode)
                },
                onRevealSeason = { season ->
                    val numbers = state.seasons[season]?.episodes.orEmpty()
                        .map { season to it.episodeNumber }
                    revealedEpisodes = revealedEpisodes + numbers
                },
            )
        }

        if (seasonTabsPinned) {
            SeasonTabsOverlay(
                tab = seasonTab,
                topBarBottomPx = topBarBottomPx,
                contentTopPx = contentTopPx,
                onTab = { nextTab ->
                    if (nextTab != seasonTab) {
                        seasonTab = nextTab
                        // Switching from the pinned row deep in a long season should land on the
                        // top of the chosen section, not in the middle of the previous scroll.
                        val seasonIndex = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.key == "season" }
                            ?.index
                        if (seasonIndex != null) {
                            scope.launch {
                                listState.animateScrollToItem(seasonIndex)
                                listState.animateScrollBy(
                                    -(topBarBottomPx.value - contentTopPx.floatValue),
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        if (infoOpen) {
            DetailsInfoSheet(
                details = details,
                onOpenUrl = onOpenUrl,
                onDismiss = { infoOpen = false },
            )
        }
        if (ratingsOpen) {
            RatingsSheetHost(
                details = details,
                state = state,
                onDismiss = { ratingsOpen = false },
                revealedEpisodes = revealedEpisodes,
                onOpenEpisodeRating = onOpenEpisodeRating,
                onRetryEpisodeRatings = onRetryEpisodeRatings,
            )
        }
        if (actionsOpen) {
            // The sheet's switch shows the resolved choice itself; while the next episode is unaired the
            // full scope may stand down to visuals only, but the choice stays on.
            DetailsActionsSheet(
                hasTrailer = DetailsInsights.trailer(details) != null,
                isSeries = details.isSeries,
                spoilerProtection = state.spoilerVisualProtection,
                hasSpoilerOverride = state.spoilerOverride != null,
                onSpoilerProtectionChange = onSetSpoilerOverride,
                onClearSpoilerOverride = onClearSpoilerOverride,
                onDismiss = { actionsOpen = false },
                onAddToList = {
                    actionsOpen = false
                    onAddToList()
                },
                onPlayTrailer = {
                    actionsOpen = false
                    trailerToPlay = DetailsInsights.trailer(details)?.key
                },
                onChangePoster = {
                    actionsOpen = false
                    onChangePoster()
                },
            )
        }
        if (peopleOpen) {
            PeopleDialog(
                details = details,
                onPersonClick = onPersonClick,
                onDismiss = { peopleOpen = false },
            )
        }
        SeriesFinishDialogs(
            details = details,
            state = state,
            dateOpen = seriesDateOpen,
            uncompleteOpen = seriesUncompleteOpen,
            onDismissDate = { seriesDateOpen = false },
            onDismissUncomplete = { seriesUncompleteOpen = false },
            onCompleteSeries = onCompleteSeries,
            onFinishSeriesTitle = onFinishSeriesTitle,
            onUncompleteSeries = onUncompleteSeries,
            onUncompleteSeriesTitleOnly = onUncompleteSeriesTitleOnly,
        )
        trailerToPlay?.let { key ->
            VideoViewerDialog(
                videoKey = key,
                onDismiss = { trailerToPlay = null },
            )
        }
    }
}

/**
 * The spoiler-safe replacements for the hero and media strip, memoized on every input they
 * read. Inactive while protection is off, when the sections fall back to the title's own art.
 */
@Composable
private fun rememberSpoilerReplacements(
    details: MediaDetails,
    state: DetailsUiState,
): Triple<SeasonSummary?, EpisodeItem?, List<EpisodeItem>> {
    val spoilerActive = state.spoilerProtection && details.isSeries
    val currentWatchedSeason: SeasonSummary? = remember(spoilerActive, details, state.episodeStates) {
        if (spoilerActive) {
            SpoilerInsights.currentWatchedSeason(details, state.episodeStates)
        } else {
            null
        }
    }
    val lastWatchedEpisode: EpisodeItem? =
        remember(spoilerActive, state.seasons, state.episodeStates, currentWatchedSeason?.seasonNumber) {
            if (spoilerActive) {
                SpoilerInsights.lastWatchedEpisode(
                    loadedSeasons = state.seasons.values,
                    states = state.episodeStates,
                    preferredSeason = currentWatchedSeason?.seasonNumber,
                )
            } else {
                null
            }
        }
    val stillsSeason = currentWatchedSeason?.let { state.seasons[it.seasonNumber] }
        ?: state.seasons[state.selectedSeason]
    val watchedEpisodeStills: List<EpisodeItem> =
        remember(spoilerActive, stillsSeason, state.episodeStates) {
            if (spoilerActive) {
                SpoilerInsights.watchedEpisodeStills(stillsSeason, state.episodeStates)
            } else {
                emptyList()
            }
        }
    return Triple(currentWatchedSeason, lastWatchedEpisode, watchedEpisodeStills)
}

/**
 * The finish and undo-finish dialogs together: finishing is title-level unless the user ticks
 * the episodes box, and undoing branches on whether the episodes were ever completed.
 */
@Composable
private fun SeriesFinishDialogs(
    details: MediaDetails,
    state: DetailsUiState,
    dateOpen: Boolean,
    uncompleteOpen: Boolean,
    onDismissDate: () -> Unit,
    onDismissUncomplete: () -> Unit,
    onCompleteSeries: (Long) -> Unit,
    onFinishSeriesTitle: (Long) -> Unit,
    onUncompleteSeries: () -> Unit,
    onUncompleteSeriesTitleOnly: () -> Unit,
) {
    if (dateOpen) {
        SeriesCompletionDialog(
            onDismiss = onDismissDate,
            onConfirm = { watchedAt, markAllEpisodes ->
                onDismissDate()
                if (markAllEpisodes) onCompleteSeries(watchedAt) else onFinishSeriesTitle(watchedAt)
            },
        )
    }
    if (uncompleteOpen) {
        val episodesComplete = details.regularEpisodeTotal().let { total ->
            total > 0 && state.watchedEpisodes >= total
        }
        SeriesUncompleteDialog(
            episodesComplete = episodesComplete,
            onDismiss = onDismissUncomplete,
            onConfirm = {
                onDismissUncomplete()
                // A title-only finish unwinds title-only: recorded episodes keep their dates.
                if (episodesComplete) onUncompleteSeries() else onUncompleteSeriesTitleOnly()
            },
        )
    }
}

@Suppress("LongParameterList", "CyclomaticComplexMethod", "LongMethod")
private fun LazyListScope.detailsSections(
    details: MediaDetails,
    state: DetailsUiState,
    seasonTab: SeasonTab,
    onSeasonTabChange: (SeasonTab) -> Unit,
    seasonTabsPinned: Boolean,
    onSeasonTabsTop: (Float) -> Unit,
    onSeasonBottom: (Float) -> Unit,
    tint: Color?,
    currentWatchedSeason: SeasonSummary?,
    lastWatchedEpisode: EpisodeItem?,
    watchedEpisodeStills: List<EpisodeItem>,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onOpenRating: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onRetrySeason: () -> Unit,
    onToggleEpisodeWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onMarkSeason: (Int, Long) -> Unit,
    onMarkSeasonToday: (Int) -> Unit,
    onMarkNext: () -> Unit,
    onUnmarkSeason: (Int) -> Unit,
    onOpenEpisodeRating: (EpisodeItem) -> Unit,
    onOpenInfo: () -> Unit,
    onOpenRatings: () -> Unit,
    onOpenActions: () -> Unit,
    onOpenPeople: () -> Unit,
    revealedEpisodes: Set<Pair<Int, Int>>,
    onRevealEpisode: (Int, Int) -> Unit,
    onRevealSeason: (Int) -> Unit,
) {
    val spoilerActive = state.spoilerProtection && details.isSeries
    item(key = "hero") {
        DetailsHero(
            details = details,
            state = state,
            tint = tint,
            spoilerPosterPath = currentWatchedSeason?.posterPath,
            spoilerPosterActive = spoilerActive,
            spoilerBackdropUrl = lastWatchedEpisode?.stillPath?.let { TmdbImages.still(it) }
                ?: currentWatchedSeason?.posterPath?.let { TmdbImages.poster(it, TmdbImages.BACKDROP_SIZE) },
            onOpenInfo = onOpenInfo,
            onOpenRatings = onOpenRatings,
            onOpenActions = onOpenActions,
            onToggleWatchlist = onToggleWatchlist,
            onToggleWatchStatus = onToggleWatchStatus,
            onOpenRating = onOpenRating,
            onPersonClick = onPersonClick,
        )
    }
    if (state.bulkWorking) {
        item(key = "bulk") {
            SeriesBulkProgress(
                done = state.bulkDone,
                total = state.bulkTotal,
                uncompleting = state.bulkUncompleting,
                modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            )
        }
    }
    // Under protection the show overview is replaced by the last watched episode's; with none
    // loaded the section is omitted (the tagline and genres in the hero already carry the facts).
    if (!spoilerActive || !lastWatchedEpisode?.overview.isNullOrBlank()) {
        item(key = "overview") {
            OverviewSection(
                details = details,
                replacementOverview = if (spoilerActive) lastWatchedEpisode?.overview else null,
            )
        }
    }
    if (details.providers.isNotEmpty()) {
        item(key = "providers") { ProvidersBlock(providers = details.providers, onOpenProvider = onOpenUrl) }
    }
    if (state.parentsGuide != null || state.parentsGuideImdbId != null) {
        item(key = "parentsGuide") {
            ParentalGuideBlock(
                guide = state.parentsGuide,
                imdbId = state.parentsGuideImdbId,
                onOpenUrl = onOpenUrl,
            )
        }
    }
    if (details.isSeries && details.seasons.isNotEmpty()) {
        item(key = "season") {
            SeasonSection(
                seasons = details.seasons,
                selectedSeason = state.selectedSeason,
                season = state.selectedSeason?.let { state.seasons[it] },
                episodeStates = state.episodeStates,
                tab = seasonTab,
                onTabChange = onSeasonTabChange,
                tabsPinned = seasonTabsPinned,
                onTabsTop = onSeasonTabsTop,
                onSectionBottom = onSeasonBottom,
                loading = state.seasonLoading,
                seasonError = state.seasonError,
                onRetrySeason = onRetrySeason,
                onSelectSeason = onSelectSeason,
                onToggleWatch = onToggleEpisodeWatch,
                onWatchUntil = onWatchUntil,
                onEpisodeWatchDate = onEpisodeWatchDate,
                onMarkSeason = onMarkSeason,
                onMarkSeasonToday = onMarkSeasonToday,
                onMarkNext = onMarkNext,
                onUnmarkSeason = onUnmarkSeason,
                onEditRating = onOpenEpisodeRating,
                nextUp = state.nextUp,
                onOpenNext = { state.nextUp?.let { onSelectSeason(it.seasonNumber) } },
                ratings = state.episodeRatings,
                seasonProgress = state.selectedSeasonProgress,
                spoilerProtection = state.spoilerProtection,
                spoilerVisualProtection = state.spoilerVisualProtection,
                revealedEpisodes = revealedEpisodes,
                onRevealEpisode = onRevealEpisode,
                onRevealSeason = onRevealSeason,
            )
        }
    }
    // Cast is hidden whole while protection is on — the one documented exception to replacement:
    // the aggregate carries no per-season credits, so there is no watched-season cast to show
    // instead, and inventing one from series-level billing would leak later-season characters.
    if (details.cast.isNotEmpty() && !state.spoilerProtection) {
        item(key = "cast") { CastBlock(cast = details.cast, onPersonClick = onPersonClick, onViewAll = onOpenPeople) }
    }
    if (spoilerActive) {
        if (watchedEpisodeStills.isNotEmpty()) {
            item(key = "media") {
                MediaSection(
                    videos = emptyList(),
                    images = watchedEpisodeStills.map { episode ->
                        ImageItem(
                            filePath = episode.stillPath.orEmpty(),
                            width = null,
                            height = null,
                            language = null,
                        )
                    },
                )
            }
        }
    } else if (details.videos.isNotEmpty() || details.images.isNotEmpty()) {
        item(key = "media") { MediaSection(videos = details.videos, images = details.images) }
    }
    if (details.recommendations.isNotEmpty()) {
        item(key = "recommendations") {
            PosterBlock(
                titleRes = R.string.details_recommendations,
                media = details.recommendations,
                onMediaClick = onMediaClick,
            )
        }
    }
}

/**
 * The pinned copy of the three season tabs. It sits exactly below the collapsed app bar while the
 * inline row has scrolled under it, and disappears with the season block (its caller gates it on
 * [seasonTabsPinned]); the season selector stays in normal flow.
 */
@Composable
private fun SeasonTabsOverlay(
    tab: SeasonTab,
    onTab: (SeasonTab) -> Unit,
    topBarBottomPx: State<Float>,
    contentTopPx: State<Float>,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .offset {
                IntOffset(
                    0,
                    (topBarBottomPx.value - contentTopPx.value).roundToInt(),
                )
            },
    ) {
        SeasonViewTabs(tab = tab, onTab = onTab)
    }
}

@Composable
private fun SeriesBulkProgress(
    done: Int,
    total: Int,
    uncompleting: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Text(
                text = when {
                    uncompleting -> stringResource(
                        R.string.details_series_bulk_uncomplete_progress,
                        done,
                        total,
                    )

                    total > 0 -> stringResource(R.string.details_series_bulk_progress, done, total)
                    else -> stringResource(R.string.details_series_bulk_starting)
                },
                style = MaterialTheme.typography.labelLarge,
            )
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ProvidersBlock(
    providers: List<ProviderOffer>,
    onOpenProvider: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_providers))
        ProvidersSection(
            providers = providers,
            // A chip without a valid regional link is disabled — never falls back elsewhere.
            onOpenProvider = { offer -> offer.link?.let(onOpenProvider) },
        )
    }
}

@Composable
private fun CastBlock(
    cast: List<CastMember>,
    onPersonClick: (Long) -> Unit,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(
                text = stringResource(R.string.details_cast),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onViewAll) {
                Text(text = stringResource(R.string.details_view_all))
            }
        }
        CastRow(cast = cast, onPersonClick = onPersonClick)
    }
}

@Composable
private fun PosterBlock(
    @StringRes titleRes: Int,
    media: List<MediaSummary>,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(titleRes))
        PosterRow(media = media, onMediaClick = onMediaClick)
    }
}

@Composable
private fun OverviewSection(
    details: MediaDetails,
    modifier: Modifier = Modifier,
    replacementOverview: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.details_overview),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        ExpandableText(
            text = replacementOverview ?: details.overview ?: stringResource(R.string.details_no_overview),
            style = MaterialTheme.typography.bodyMedium,
            collapsedLines = OVERVIEW_COLLAPSED_LINES,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** IMDb parents guide, collapsed to one row until opened (MODIFICATIONS §5.2). */
@Composable
private fun ParentalGuideBlock(
    guide: ParentsGuide?,
    imdbId: String?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = TvSpacing.md, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.details_parental_guide),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            guide?.entries
                ?.maxByOrNull { entry -> entry.severity }
                ?.let { worst -> SeverityBadge(severity = worst.severity) }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(R.string.details_parental_expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!expanded) return@Column
        if (guide != null) {
            guide.entries.forEach { entry -> ParentalGuideRow(entry = entry) }
        } else if (imdbId != null) {
            // Graceful fallback: the external IMDb page instead of an empty section.
            TextButton(
                onClick = { onOpenUrl("$IMDB_TITLE_URL$imdbId/parentalguide/") },
                modifier = Modifier.padding(horizontal = TvSpacing.xs),
            ) {
                Text(text = stringResource(R.string.details_parental_guide_imdb))
            }
        }
    }
}

@Composable
private fun ParentalGuideRow(entry: ParentalGuideEntry, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Text(
                text = parentalLabel(entry.label),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            SeverityBadge(severity = entry.severity)
        }
        entry.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The proxy sends a stable category key; the wording lives in resources. */
@Composable
private fun parentalLabel(key: String): String = when (key) {
    "sex_nudity" -> stringResource(R.string.details_parental_sex_nudity)
    "violence_gore" -> stringResource(R.string.details_parental_violence_gore)
    "profanity" -> stringResource(R.string.details_parental_profanity)
    "alcohol_drugs" -> stringResource(R.string.details_parental_alcohol_drugs)
    "frightening" -> stringResource(R.string.details_parental_frightening)
    else -> key
}

@Composable
private fun SeverityBadge(severity: ParentalSeverity, modifier: Modifier = Modifier) {
    val container = when (severity) {
        ParentalSeverity.NONE -> MaterialTheme.colorScheme.surfaceVariant
        ParentalSeverity.MILD -> MaterialTheme.colorScheme.secondaryContainer
        ParentalSeverity.MODERATE -> MaterialTheme.colorScheme.tertiaryContainer
        ParentalSeverity.SEVERE -> MaterialTheme.colorScheme.errorContainer
    }
    val content = when (severity) {
        ParentalSeverity.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
        ParentalSeverity.MILD -> MaterialTheme.colorScheme.onSecondaryContainer
        ParentalSeverity.MODERATE -> MaterialTheme.colorScheme.onTertiaryContainer
        ParentalSeverity.SEVERE -> MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(severity.labelRes()),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = TvSpacing.xs, vertical = 2.dp),
        )
    }
}

private fun ParentalSeverity.labelRes(): Int = when (this) {
    ParentalSeverity.NONE -> R.string.details_parental_severity_none
    ParentalSeverity.MILD -> R.string.details_parental_severity_mild
    ParentalSeverity.MODERATE -> R.string.details_parental_severity_moderate
    ParentalSeverity.SEVERE -> R.string.details_parental_severity_severe
}

@Composable
private fun BlockedContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(TvSpacing.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.details_blocked_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.details_blocked_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = TvSpacing.xs),
        )
    }
}

private const val OVERVIEW_COLLAPSED_LINES = 4
private const val IMDB_TITLE_URL = "https://www.imdb.com/title/"
