package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.DetailsViewModel
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.toSummary
import kotlinx.coroutines.launch

/**
 * Public entry point of the details feature. Hosts the collapsible app bar over the backdrop and
 * wires every personal action (watchlist/like/rating/review + episode progress) to the ViewModel.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    var reviewOpen by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val reviewSavedMessage = stringResource(R.string.details_review_saved)
    val tmdbUrl = state.details?.tmdbUrl()

    Box(modifier = modifier.fillMaxSize()) {
        DetailsBody(
            state = state,
            scrollBehavior = scrollBehavior,
            onMediaClick = onMediaClick,
            onPersonClick = onPersonClick,
            onOpenUrl = onOpenUrl,
            onToggleWatchlist = viewModel::onToggleWatchlist,
            onToggleWatchStatus = viewModel::onToggleWatchStatus,
            onToggleLike = viewModel::onToggleLike,
            onToggleSubscription = viewModel::onToggleSubscription,
            onSetRating = viewModel::onSetRating,
            onOpenReview = { reviewOpen = true },
            onAddToList = { state.details?.let { onAddToList(it.toSummary()) } },
            onSelectSeason = viewModel::onSelectSeason,
            onToggleEpisodeWatch = viewModel::onToggleEpisodeWatch,
            onSetEpisodeRating = viewModel::onSetEpisodeRating,
            onRetry = viewModel::onRetry,
        )
        DetailsTopBar(
            title = state.details?.title.orEmpty(),
            collapsedFraction = scrollBehavior.state.collapsedFraction,
            tmdbUrl = tmdbUrl,
            onBack = onBack,
            onOpenUrl = onOpenUrl,
            scrollBehavior = scrollBehavior,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        if (reviewOpen) {
            ReviewDialog(
                initial = state.userState?.review,
                onDismiss = { reviewOpen = false },
                onSave = { text ->
                    reviewOpen = false
                    viewModel.onSetReview(text)
                    scope.launch { snackbarHostState.showSnackbar(reviewSavedMessage) }
                },
            )
        }
    }
}

@Suppress("LongParameterList")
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
    onToggleLike: () -> Unit,
    onToggleSubscription: () -> Unit,
    onSetRating: (Double?) -> Unit,
    onOpenReview: () -> Unit,
    onAddToList: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onToggleEpisodeWatch: (EpisodeItem) -> Unit,
    onSetEpisodeRating: (EpisodeItem, Double?) -> Unit,
    onRetry: () -> Unit,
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

            else -> DetailsContent(
                state = state,
                onMediaClick = onMediaClick,
                onPersonClick = onPersonClick,
                onOpenUrl = onOpenUrl,
                onToggleWatchlist = onToggleWatchlist,
                onToggleWatchStatus = onToggleWatchStatus,
                onToggleLike = onToggleLike,
                onToggleSubscription = onToggleSubscription,
                onSetRating = onSetRating,
                onOpenReview = onOpenReview,
                onAddToList = onAddToList,
                onSelectSeason = onSelectSeason,
                onToggleEpisodeWatch = onToggleEpisodeWatch,
                onSetEpisodeRating = onSetEpisodeRating,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsTopBar(
    title: String,
    collapsedFraction: Float,
    tmdbUrl: String?,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    val contentColor = if (collapsedFraction > COLLAPSE_THRESHOLD) {
        MaterialTheme.colorScheme.onSurface
    } else {
        Color.White
    }

    LargeTopAppBar(
        title = {
            Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            if (tmdbUrl != null) {
                IconButton(onClick = { onOpenUrl(tmdbUrl) }) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.details_open_tmdb),
                    )
                }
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
    CircularProgressIndicator(modifier = modifier.padding(24.dp))
}

/** Simple review editor (a blank value clears the stored review). */
@Composable
fun ReviewDialog(
    initial: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(initial) { mutableStateOf(initial.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.details_review_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(text = stringResource(R.string.details_review_hint)) },
                minLines = MIN_REVIEW_LINES,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) {
                Text(text = stringResource(R.string.details_review_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.details_review_cancel))
            }
        },
    )
}

private fun MediaDetails.tmdbUrl(): String {
    val kind = if (isSeries) "tv" else "movie"
    return "https://www.themoviedb.org/$kind/$mediaId"
}

private const val COLLAPSE_THRESHOLD = 0.5f
private const val MIN_REVIEW_LINES = 4
