package com.alfifi.tvtracker.feature.browse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.format.formatShortDate
import com.alfifi.tvtracker.core.domain.format.parseIsoDate
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.isAnime
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.component.rememberPosterUrl
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.browse.R
import com.alfifi.tvtracker.feature.browse.search.SearchUiState
import com.alfifi.tvtracker.feature.browse.search.SearchViewModel
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/** Full-screen multi-search: query field, recent searches and mixed media/person results. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod")
fun SearchRoute(
    onBack: () -> Unit,
    onPersonClick: (Long) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    /** True when search opens inside the Anime category — its own independent search scope. */
    animeOnly: Boolean = false,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.search_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.search_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            SearchField(
                query = state.query,
                onQueryChange = viewModel::onQueryChange,
                onSubmit = viewModel::onSubmit,
                focusRequester = focusRequester,
            )
            if (state.animeOnly) {
                // The Anime tab's search is restricted to anime; without a visible scope marker the
                // same query returning no results from another tab read as a broken search.
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md),
                ) {
                    Text(
                        text = stringResource(R.string.search_anime_scope),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xs),
                    )
                }
            }
            SearchBody(
                state = state,
                history = history,
                onHistorySelect = viewModel::onHistorySelected,
                onClearHistory = viewModel::clearHistory,
                onRetry = viewModel::retry,
                onPersonClick = { personId ->
                    viewModel.onResultSelected()
                    onPersonClick(personId)
                },
                onMediaClick = { media ->
                    viewModel.onResultSelected()
                    onMediaClick(media)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    LaunchedEffect(animeOnly) { viewModel.setAnimeScope(animeOnly) }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchBody(
    state: SearchUiState,
    history: List<String>,
    onHistorySelect: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRetry: () -> Unit,
    onPersonClick: (Long) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.loading && state.results.isEmpty() -> SearchResultsSkeleton(
                loadingDescription = loadingDescription,
                modifier = Modifier.fillMaxSize(),
            )

            state.failed -> TvErrorSection(
                message = stringResource(R.string.search_failed_desc),
                onRetry = onRetry,
            )

            state.results.isNotEmpty() -> LazyColumn(
                contentPadding = PaddingValues(vertical = TvSpacing.xs),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    items = state.results,
                    // TMDB person ids and title ids share a numeric space (a person 1399 and a show
                    // 1399 both exist), and movie ids share theirs with series ids — so the key
                    // carries the kind, or a film+series pair with one id crashes the list.
                    key = { result ->
                        when (result) {
                            is SearchResult.Person -> "person-${result.id}"
                            is SearchResult.Media -> "media-${result.summary.mediaType}-${result.id}"
                        }
                    },
                ) { result ->
                    when (result) {
                        is SearchResult.Person -> SearchPersonRow(
                            result = result,
                            onClick = { onPersonClick(result.summary.id) },
                        )

                        is SearchResult.Media -> SearchMediaRow(
                            summary = result.summary,
                            onClick = { onMediaClick(result.summary) },
                        )
                    }
                }
            }

            state.searched -> TvStateSection(
                title = stringResource(R.string.search_no_results_title),
                description = stringResource(R.string.search_no_results_desc),
                icon = Icons.Filled.SearchOff,
            )

            else -> HistorySection(
                history = history,
                onHistorySelect = onHistorySelect,
                onClearHistory = onClearHistory,
            )
        }
        // A refined query keeps the previous answers on screen; the slim bar says they are
        // being replaced without pushing the list down or blanking it.
        if (state.loading && state.results.isNotEmpty()) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .semantics { contentDescription = loadingDescription },
            )
        }
    }
}

/** Rows shaped like search results while the first answer is on its way. */
@Composable
private fun SearchResultsSkeleton(
    loadingDescription: String,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
    val metaLine = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    ShimmerSweepProvider {
        LazyColumn(
            modifier = modifier.semantics { contentDescription = loadingDescription },
            contentPadding = PaddingValues(vertical = TvSpacing.xs),
        ) {
            items(count = SEARCH_SKELETON_ROWS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .size(width = POSTER_WIDTH, height = POSTER_HEIGHT)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .height(titleLine)
                                .clip(MaterialTheme.shapes.small),
                        )
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.58f)
                                .height(titleLine)
                                .clip(MaterialTheme.shapes.small),
                        )
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.36f)
                                .height(metaLine)
                                .clip(MaterialTheme.shapes.small),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistorySection(
    history: List<String>,
    onHistorySelect: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        if (history.isEmpty()) {
            Text(
                text = stringResource(R.string.search_recent_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.search_recent),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClearHistory) {
                    Text(text = stringResource(R.string.search_history_clear))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                history.forEach { term ->
                    SuggestionChip(
                        onClick = { onHistorySelect(term) },
                        label = { Text(text = term) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchMediaRow(
    summary: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        TvRemoteImage(
            url = rememberPosterUrl(
                mediaType = summary.mediaType,
                mediaId = summary.mediaId,
                posterPath = summary.posterPath,
                size = TmdbImages.LOGO_SIZE,
            ),
            contentDescription = summary.title,
            modifier = Modifier
                .size(width = POSTER_WIDTH, height = POSTER_HEIGHT)
                .clip(RoundedCornerShape(8.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = summary.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SearchMediaMeta(summary = summary)
        }
    }
}

/** The romaji secondary line plus the type/release line and the anime badge (Card 5). */
@Composable
private fun SearchMediaMeta(
    summary: MediaSummary,
) {
    Column {
        // The romaji/original name as a secondary line when the localized title carries nothing
        // the reader can match against (the plan's bilingual fallback).
        val romaji = summary.originalTitle?.takeIf { it.isNotBlank() && it != summary.title }
        if (romaji != null) {
            Text(
                text = romaji,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val typeLabel = stringResource(
            when {
                summary.isAnime() -> R.string.browse_tab_anime
                summary.mediaType == MEDIA_TYPE_MOVIE -> R.string.browse_tab_movies
                else -> R.string.browse_tab_series
            },
        )
        val release = summary.releaseDate?.let { raw ->
            parseIsoDate(raw)?.let(::formatShortDate) ?: raw
        }
        Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
            Text(
                text = if (release == null) typeLabel else "$typeLabel · $release",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SearchPersonRow(
    result: SearchResult.Person,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        TvRemoteImage(
            url = TmdbImages.profile(result.summary.profilePath),
            contentDescription = result.summary.name,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.summary.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.search_person),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(text = stringResource(R.string.search_hint)) },
        leadingIcon = {
            Icon(imageVector = Icons.Filled.Search, contentDescription = null)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.search_clear),
                    )
                }
            }
        },
        singleLine = true,
        // One field shape across the app: `shapes.small` (see docs/DESIGN_SYSTEM.md).
        shape = MaterialTheme.shapes.small,
        // The IME action is what commits a term to the recent searches (SearchViewModel.onSubmit);
        // without it the history stayed empty forever.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                onSubmit()
                keyboard?.hide()
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs)
            .focusRequester(focusRequester),
    )
}

private val POSTER_WIDTH = 48.dp
private val POSTER_HEIGHT = 72.dp
private const val MEDIA_TYPE_MOVIE = "movie"
private const val SEARCH_SKELETON_ROWS = 7
