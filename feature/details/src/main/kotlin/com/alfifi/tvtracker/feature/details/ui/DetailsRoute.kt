package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.RatingFeedbackSheet
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.share.RatingShare
import com.alfifi.tvtracker.core.ui.share.RatingShareDialog
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsRatingShares
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.DetailsViewModel
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.toSummary
import kotlinx.coroutines.launch

/**
 * Public entry point of the details feature. Hosts the collapsible app bar over the backdrop and
 * wires every personal action (watchlist/rating/review + episode progress) to the ViewModel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun DetailsRoute(
    mediaType: String,
    mediaId: Long,
    onBack: () -> Unit,
    onPersonClick: (Long) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DetailsViewModel = hiltViewModel(),
) {
    LaunchedEffect(mediaType, mediaId) { viewModel.load(mediaType, mediaId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    var posterOpen by rememberSaveable { mutableStateOf(false) }
    var shareOpen by rememberSaveable { mutableStateOf(false) }
    var shareSource by remember { mutableStateOf<ShareRatingsSource?>(null) }
    var shareSeasons by remember { mutableStateOf<Set<Int>?>(null) }
    var ratingShare by remember { mutableStateOf<RatingShare?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val posterSavedMessage = stringResource(R.string.details_poster_saved)
    val posterFailedMessage = stringResource(R.string.details_poster_failed)
    val posterResetMessage = stringResource(R.string.details_poster_reset)
    val shareCopiedMessage = stringResource(R.string.details_share_copied)
    val seriesCompletedMessage = stringResource(R.string.details_series_completed_message)
    val seriesUncompletedMessage = stringResource(R.string.details_series_uncompleted_message)
    val seriesBulkFailedMessage = stringResource(R.string.details_series_bulk_failed)
    // Captured in composition: the episode event collector below runs outside composition.
    val resources = LocalResources.current
    val undoLabel = stringResource(R.string.details_undo)
    val writeFailedMessage = stringResource(R.string.details_write_failed)
    val offlineMessage = stringResource(R.string.details_episode_offline)
    val feedbackSavedMessage = stringResource(R.string.details_feedback_saved)
    val watchlistAddedMessage = stringResource(R.string.details_watchlist_added_message)
    val watchlistRemovedMessage = stringResource(R.string.details_watchlist_removed_message)
    val watchedAddedMessage = stringResource(R.string.details_watched_added_message)
    val watchedRemovedMessage = stringResource(R.string.details_watched_removed_message)
    val watchDateUpdatedMessage = stringResource(R.string.details_watch_date_updated)

    LaunchedEffect(viewModel) {
        viewModel.posterEvents.collect { event ->
            snackbarHostState.showSnackbar(
                when (event) {
                    DetailsViewModel.PosterEvent.Saved -> posterSavedMessage
                    DetailsViewModel.PosterEvent.Failed -> posterFailedMessage
                    DetailsViewModel.PosterEvent.Reset -> posterResetMessage
                },
            )
        }
    }

    LaunchedEffect(viewModel, undoLabel) {
        viewModel.episodeEvents.collect { event ->
            when (event) {
                is DetailsViewModel.EpisodeEvent.Changed -> {
                    // Not composable here: the message is resolved from the captured resources.
                    val message = when {
                        event.count == 1 && event.watched -> resources.getString(
                            R.string.details_episode_marked,
                            event.season,
                            event.episode,
                        )

                        event.count == 1 -> resources.getString(
                            R.string.details_episode_unmarked,
                            event.season,
                            event.episode,
                        )

                        event.watched -> resources.getQuantityString(
                            R.plurals.details_season_marked,
                            event.count,
                            event.count,
                            event.season,
                        )

                        else -> resources.getQuantityString(
                            R.plurals.details_season_unmarked,
                            event.count,
                            event.count,
                            event.season,
                        )
                    }
                    val result = snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel = if (event.undoable) undoLabel else null,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.onUndoEpisodeWrite(event.write)
                    }
                }

                is DetailsViewModel.EpisodeEvent.FeedbackSaved -> {
                    val result = snackbarHostState.showSnackbar(
                        message = feedbackSavedMessage,
                        actionLabel = if (event.undoable) undoLabel else null,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onUndoEpisodeFeedback()
                }

                is DetailsViewModel.EpisodeEvent.TitleFeedbackSaved -> {
                    val result = snackbarHostState.showSnackbar(
                        message = feedbackSavedMessage,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onUndoTitleFeedback()
                }

                DetailsViewModel.EpisodeEvent.Failed ->
                    snackbarHostState.showSnackbar(writeFailedMessage)

                DetailsViewModel.EpisodeEvent.Offline ->
                    snackbarHostState.showSnackbar(offlineMessage)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.seriesEvents.collect { event ->
            snackbarHostState.showSnackbar(
                when (event) {
                    DetailsViewModel.SeriesEvent.Completed -> seriesCompletedMessage
                    DetailsViewModel.SeriesEvent.Uncompleted -> seriesUncompletedMessage
                    DetailsViewModel.SeriesEvent.Failed -> seriesBulkFailedMessage
                },
            )
        }
    }

    LaunchedEffect(viewModel, undoLabel) {
        viewModel.titleEvents.collect { event ->
            when (event) {
                is DetailsViewModel.TitleEvent.WatchlistChanged -> {
                    val result = snackbarHostState.showSnackbar(
                        // The flag's previous value names what the toggle just did to it.
                        message = if (event.previous) watchlistRemovedMessage else watchlistAddedMessage,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onUndoWatchlist(event.previous)
                }

                is DetailsViewModel.TitleEvent.WatchStatusChanged -> {
                    val result = snackbarHostState.showSnackbar(
                        message = if (event.previousWatched) {
                            watchedRemovedMessage
                        } else {
                            watchedAddedMessage
                        },
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.onUndoWatchStatus(
                            previousWatched = event.previousWatched,
                            previousWatchedAt = event.previousWatchedAt,
                        )
                    }
                }

                is DetailsViewModel.TitleEvent.EpisodeWatchDateChanged -> {
                    val result = snackbarHostState.showSnackbar(
                        message = watchDateUpdatedMessage,
                        // Only an imported row can lack a date; no write clears a date while
                        // keeping the mark, so an undo button there would do nothing.
                        actionLabel = if (event.previousWatchedAt != null) undoLabel else null,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.onUndoEpisodeWatchDate(
                            episode = event.episode,
                            previousWatchedAt = event.previousWatchedAt,
                        )
                    }
                }

                DetailsViewModel.TitleEvent.Failed ->
                    snackbarHostState.showSnackbar(writeFailedMessage)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        DetailsBody(
            state = state,
            scrollBehavior = scrollBehavior,
            onMediaClick = onMediaClick,
            onPersonClick = onPersonClick,
            onOpenUrl = onOpenUrl,
            onToggleWatchlist = viewModel::onToggleWatchlist,
            onToggleWatchStatus = viewModel::onToggleWatchStatus,
            onOpenRating = viewModel::onOpenTitleRating,
            onAddToList = { state.details?.let { onAddToList(it.toSummary()) } },
            onSelectSeason = viewModel::onSelectSeason,
            onRetrySeason = viewModel::onRetrySeason,
            onToggleEpisodeWatch = viewModel::onToggleEpisodeWatch,
            onWatchUntil = viewModel::onWatchUntil,
            onEpisodeWatchDate = viewModel::onEpisodeWatchDate,
            onMarkSeason = viewModel::onMarkSeasonWatched,
            onMarkSeasonToday = viewModel::onMarkSeasonWatchedToday,
            onMarkNext = viewModel::onMarkNextEpisode,
            onUnmarkSeason = viewModel::onUnmarkSeasonWatched,
            onCompleteSeries = viewModel::onCompleteSeries,
            onUncompleteSeries = viewModel::onUncompleteSeries,
            onFinishSeriesTitle = viewModel::onFinishSeriesTitle,
            onUncompleteSeriesTitleOnly = viewModel::onUncompleteSeriesTitleOnly,
            onSetSpoilerOverride = viewModel::onSetSpoilerOverride,
            onClearSpoilerOverride = viewModel::onClearSpoilerOverride,
            onOpenEpisodeRating = viewModel::onEditEpisodeRating,
            onShareRatings = {
                shareSource = null
                shareSeasons = null
                shareOpen = true
            },
            onShareEpisodeFromRatingsSheet = { season, episode ->
                state.details?.let { details ->
                    ratingShare = DetailsRatingShares.episode(details, state, season, episode)
                }
            },
            onShareSeasonRatings = { source, season ->
                shareSource = source
                shareSeasons = season?.let(::setOf)
                shareOpen = true
            },
            onShareEpisodeRating = { episode ->
                state.details?.let { details ->
                    ratingShare = DetailsRatingShares.episode(details, state, episode)
                }
            },
            onChangePoster = {
                posterOpen = true
                viewModel.loadPosterChoices()
            },
            onRetry = viewModel::onRetry,
            onRetryEpisodeRatings = viewModel::onRetryEpisodeRatings,
        )
        // One boolean read instead of the continuous scroll fraction: the route used to recompose
        // on every frame of a scroll, twice per crossing of the threshold instead.
        val collapsed by remember {
            derivedStateOf { scrollBehavior.state.collapsedFraction > COLLAPSE_THRESHOLD }
        }
        DetailsTopBar(
            title = state.details?.title ?: stringResource(R.string.details_title),
            collapsed = collapsed,
            onBack = onBack,
            onShare = {
                shareSource = null
                shareSeasons = null
                shareOpen = true
            },
            scrollBehavior = scrollBehavior,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        if (posterOpen) {
            state.details?.let { details ->
                ChangePosterSheet(
                    details = details,
                    customPosterUrl = state.customPosterUrl,
                    posterChoices = state.posterChoices,
                    choicesLoading = state.posterChoicesLoading,
                    choicesFailed = state.posterChoicesFailed,
                    onSelect = { url ->
                        posterOpen = false
                        viewModel.onCustomPosterSelected(url)
                    },
                    onRetryChoices = viewModel::retryPosterChoices,
                    onPick = { uri ->
                        posterOpen = false
                        viewModel.onCustomPosterPicked(uri)
                    },
                    onReset = {
                        posterOpen = false
                        viewModel.onClearCustomPoster()
                    },
                    onDismiss = { posterOpen = false },
                )
            }
        }
        if (shareOpen) {
            state.details?.let { details ->
                MediaShareSheet(
                    details = details,
                    state = state,
                    onDismiss = {
                        shareOpen = false
                        shareSource = null
                        shareSeasons = null
                    },
                    onCopySuccess = {
                        shareOpen = false
                        scope.launch { snackbarHostState.showSnackbar(shareCopiedMessage) }
                    },
                    initialSource = shareSource,
                    initialSeasons = shareSeasons,
                )
            }
        }
        ratingShare?.let { share ->
            RatingShareDialog(share = share, onDismiss = { ratingShare = null })
        }
        if (state.titleRatingOpen) {
            state.details?.let { details ->
                RatingFeedbackSheet(
                    initialRating = state.userRating,
                    initialLiked = state.liked,
                    initialReview = state.userState?.review,
                    stateKey = details.mediaId,
                    title = details.title,
                    onDismiss = viewModel::onDismissTitleRating,
                    onSave = viewModel::onSaveTitleFeedback,
                )
            }
        }
        state.ratingSheetEpisode?.let { episode ->
            val episodeState = state.episodeStates[episode.seasonNumber]
                ?.get(episode.episodeNumber)
            RatingFeedbackSheet(
                initialRating = episodeState?.userRating,
                initialLiked = episodeState?.isLiked == true,
                initialReview = episodeState?.review,
                // The row's identity, not TMDB's id: imported episodes can share a placeholder id.
                stateKey = "${episode.seasonNumber}-${episode.episodeNumber}",
                title = episode.name,
                subtitle = stringResource(
                    R.string.details_rating_prompt_episode,
                    episode.seasonNumber,
                    episode.episodeNumber,
                ),
                onDismiss = viewModel::onDismissRatingSheet,
                onSave = { rating, liked, review ->
                    viewModel.onSaveEpisodeFeedback(episode, rating, liked, review)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsBody(
    state: DetailsUiState,
    scrollBehavior: TopAppBarScrollBehavior,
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
    onShareRatings: () -> Unit,
    onShareEpisodeFromRatingsSheet: (Int, Int) -> Unit,
    onShareSeasonRatings: (ShareRatingsSource, Int?) -> Unit,
    onShareEpisodeRating: (EpisodeItem) -> Unit,
    onChangePoster: () -> Unit,
    onRetry: () -> Unit,
    onRetryEpisodeRatings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.details == null && state.loading -> DetailsLoading(
                modifier = Modifier.align(Alignment.Center),
            )

            state.details == null -> TvErrorSection(
                message = stringResource(R.string.details_error),
                onRetry = onRetry,
                modifier = Modifier.align(Alignment.Center),
            )

            else -> PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRetry,
                modifier = Modifier.fillMaxSize(),
            ) {
                DetailsContent(
                    state = state,
                    onMediaClick = onMediaClick,
                    onPersonClick = onPersonClick,
                    onOpenUrl = onOpenUrl,
                    onToggleWatchlist = onToggleWatchlist,
                    onToggleWatchStatus = onToggleWatchStatus,
                    onOpenRating = onOpenRating,
                    onAddToList = onAddToList,
                    onSelectSeason = onSelectSeason,
                    onRetrySeason = onRetrySeason,
                    onToggleEpisodeWatch = onToggleEpisodeWatch,
                    onWatchUntil = onWatchUntil,
                    onEpisodeWatchDate = onEpisodeWatchDate,
                    onMarkSeason = onMarkSeason,
                    onMarkSeasonToday = onMarkSeasonToday,
                    onMarkNext = onMarkNext,
                    onUnmarkSeason = onUnmarkSeason,
                    onCompleteSeries = onCompleteSeries,
                    onUncompleteSeries = onUncompleteSeries,
                    onFinishSeriesTitle = onFinishSeriesTitle,
                    onUncompleteSeriesTitleOnly = onUncompleteSeriesTitleOnly,
                    onSetSpoilerOverride = onSetSpoilerOverride,
                    onClearSpoilerOverride = onClearSpoilerOverride,
                    onOpenEpisodeRating = onOpenEpisodeRating,
                    onShareRatings = onShareRatings,
                    onShareEpisodeFromRatingsSheet = onShareEpisodeFromRatingsSheet,
                    onShareSeasonRatings = onShareSeasonRatings,
                    onShareEpisodeRating = onShareEpisodeRating,
                    onChangePoster = onChangePoster,
                    onRetryEpisodeRatings = onRetryEpisodeRatings,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsTopBar(
    title: String,
    collapsed: Boolean,
    onBack: () -> Unit,
    onShare: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    // The bar's background fades with the continuous fraction, so this read stays here — inside
    // the bar, which has to repaint anyway. The rest of the route no longer sees it.
    val collapsedFraction = scrollBehavior.state.collapsedFraction
    val contentColor = if (collapsed) {
        MaterialTheme.colorScheme.onSurface
    } else {
        Color.White
    }

    LargeTopAppBar(
        title = {
            // The title lives in the content header (poster + logo) while expanded; the app bar
            // carries it only once collapsed.
            if (collapsed) {
                Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.details_back),
                )
            }
        },
        actions = {
            IconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.details_share),
                )
            }
        },
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.largeTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = collapsedFraction),
            scrolledContainerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = contentColor,
            navigationIconContentColor = contentColor,
            actionIconContentColor = contentColor,
        ),
        modifier = modifier,
    )
}

@Composable
private fun DetailsLoading(modifier: Modifier = Modifier) {
    CircularProgressIndicator(modifier = modifier.padding(TvSpacing.lg))
}

private const val COLLAPSE_THRESHOLD = 0.5f
