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
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toLibraryEntry
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.ImportWebListUiState
import com.alfifi.tvtracker.feature.library.ImportWebListViewModel
import com.alfifi.tvtracker.feature.library.R

/**
 * The destination of `https://shownow.pages.dev/list?data=…` — a list someone shared,
 * opened straight in the app, rebuilt from scratch: the lists' own poster cards in the
 * canonical adaptive grid, and one deliberate write pinned in the bottom bar («استيراد»
 * copies the list into the recipient's library; nothing is written before that tap).
 * A bad link gets an explicit message with a way out, never a blank screen; a poster
 * tap opens the title's real details page (or the person's page).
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
    // The payload itself carries what the grid draws, so the list appears at once.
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
            if (shared != null && !state.invalid) {
                SharedListActions(state = state, onSave = viewModel::onConfirm, onBack = onBack)
            }
        },
    ) { padding ->
        val contentModifier = Modifier.padding(padding)
        when {
            state.invalid -> SharedListMessage(
                text = stringResource(R.string.library_shared_list_invalid),
                onBack = onBack,
                modifier = contentModifier,
            )

            shared == null && state.preview != null -> SharedListMessage(
                text = stringResource(R.string.library_shared_list_empty),
                onBack = onBack,
                modifier = contentModifier,
            )

            shared != null -> SharedListGrid(
                items = shared.rows,
                onMediaClick = onMediaClick,
                onPersonClick = onPersonClick,
                modifier = contentModifier,
            )

            else -> LibraryLoadingState(
                label = stringResource(R.string.library_import_busy_check),
                modifier = contentModifier.fillMaxWidth().heightIn(min = 240.dp),
            )
        }
    }
}

/** Nothing lawful to show: the reason, and the way back. */
@Composable
private fun SharedListMessage(text: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        ImportMessage(text = text)
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.library_import_close))
        }
    }
}

/**
 * The pinned bottom strip: the one deliberate write. Before a save it offers «استيراد»
 * (disabled until the payload has been checked); after it, the import report takes the
 * strip's place above the way back, where the recipient reads what actually landed.
 */
@Composable
private fun SharedListActions(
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
                ) {
                    Text(text = stringResource(R.string.library_import_close))
                }
            } else {
                Button(
                    onClick = onSave,
                    enabled = !state.busy && state.preview != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                ) {
                    Text(text = stringResource(R.string.library_import_confirm))
                }
            }
        }
    }
}

/** The shared list itself: its count, then the titles in the lists' own cards. */
@Composable
private fun SharedListGrid(
    items: List<SharedContentItem>,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = POSTER_MIN_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
            Text(
                text = pluralStringResource(
                    R.plurals.library_shared_list_count,
                    items.size,
                    items.size,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = TvSpacing.xs),
            )
        }
        items(items, key = { item -> item.key }) { item ->
            TvLibraryCard(
                entry = item.toLibraryEntry(),
                onClick = { openSharedListItem(item, onMediaClick, onPersonClick) },
            )
        }
    }
}

/** Opens a shared row where every other grid opens it: details, or the person page. */
private fun openSharedListItem(
    item: SharedContentItem,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
) {
    val personId = item.personId()
    if (personId != null) {
        onPersonClick(personId)
    } else {
        item.toSummary()?.let(onMediaClick)
    }
}

private val POSTER_MIN_WIDTH = 104.dp
