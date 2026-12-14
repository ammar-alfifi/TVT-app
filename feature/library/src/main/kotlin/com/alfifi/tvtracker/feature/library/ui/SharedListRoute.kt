package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.ImportWebListUiState
import com.alfifi.tvtracker.feature.library.ImportWebListViewModel
import com.alfifi.tvtracker.feature.library.R

/**
 * The destination of `https://shownow.pages.dev/list?data=…` — a list someone shared, opened
 * straight in the app.
 *
 * The link is untrusted input, so nothing is written on its own: the list opens read-only, exactly
 * like the web page, and «حفظ في مكتبتي» is what copies it into the user's library. A bad link
 * still gets an explicit failure with a way out, never an empty screen. A poster tap opens the
 * title it names — the same details page every other grid opens — with the row's own snapshot
 * discarded there in favour of fresh TMDB data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedListRoute(
    payload: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
    viewModel: ImportWebListViewModel = hiltViewModel(),
) {
    LaunchedEffect(payload) { viewModel.onPayloadLoaded(payload, WebImportSource.SHARE_LINK) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The payload carries what the grid draws, so the list appears before any import runs.
    val shared = remember(payload) { decodeSharedList(payload) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = shared?.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.library_shared_list_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.library_editor_back),
                        )
                    }
                },
            )
        },
        bottomBar = {
            // The one deliberate write on this screen: pinned where it is always reachable,
            // never buried after the last poster of a two-hundred-title list.
            if (shared != null && !state.invalid) {
                SharedListBottomBar(state = state, onSave = viewModel::onConfirm, onBack = onBack)
            }
        },
    ) { padding ->
        when {
            // Checked before the grid: a payload that decodes locally but fails to inspect left the
            // grid drawn with a permanently disabled «حفظ» and no message at all.
            state.invalid -> SharedListMessage(
                text = stringResource(R.string.library_shared_list_invalid),
                onBack = onBack,
                modifier = Modifier.padding(padding),
            )

            // A readable payload whose list carries no rows: the local reader refuses empty
            // lists, so without this branch the screen waited forever while checking a payload
            // that had already been accepted.
            shared == null && state.preview != null -> SharedListMessage(
                text = stringResource(R.string.library_shared_list_empty),
                onBack = onBack,
                modifier = Modifier.padding(padding),
            )

            shared != null -> SharedListGrid(
                list = shared,
                onMediaClick = onMediaClick,
                onPersonClick = onPersonClick,
                modifier = Modifier.padding(padding),
            )

            else -> LibraryLoadingState(
                label = stringResource(R.string.library_import_busy_check),
                modifier = Modifier.padding(padding).fillMaxWidth().heightIn(min = 240.dp),
            )
        }
    }
}

/** A payload with nothing to show: the message, and the way out is back. */
@Composable
private fun SharedListMessage(text: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        // Retrying the same static payload can never succeed; the way out is back.
        ImportMessage(text = text)
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
        ) { Text(text = stringResource(R.string.library_import_close)) }
    }
}

/**
 * The pinned action strip: saving is the only thing that writes, so it is always on
 * screen while the list is browsed; after a save the report takes its place above the
 * way back, where the recipient reads what actually landed in their library.
 */
@Composable
private fun SharedListBottomBar(
    state: ImportWebListUiState,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            val report = state.report
            if (report != null) {
                ImportReport(report = report)
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_import_close)) }
            } else {
                // Saving is the only thing that writes: the list is readable without it.
                Button(
                    onClick = onSave,
                    enabled = !state.busy && state.preview != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_import_confirm)) }
            }
        }
    }
}

/** The shared list itself: posters and titles, no personal state, one deliberate save action. */
@Composable
private fun SharedListGrid(
    list: SharedList,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = POSTER_MIN_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = pluralStringResource(R.plurals.library_shared_list_count, list.rows.size, list.rows.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = TvSpacing.xs),
            )
        }
        items(list.rows, key = { it.key }) { row ->
            val summary = row.toSummary()
            val personId = row.personId()
            TvMediaPosterCard(
                media = summary ?: MediaSummary(
                    mediaId = personId ?: 0L,
                    mediaType = "person",
                    title = row.title ?: row.key,
                    originalTitle = null,
                    posterPath = row.posterPath,
                    backdropPath = null,
                    overview = null,
                    releaseDate = row.year?.toString(),
                ),
                onClick = {
                    // A tap opens what the row names; the payload's snapshot is left behind.
                    if (summary != null) onMediaClick(summary) else personId?.let(onPersonClick)
                },
            )
        }
    }
}

private val POSTER_MIN_WIDTH = 104.dp
