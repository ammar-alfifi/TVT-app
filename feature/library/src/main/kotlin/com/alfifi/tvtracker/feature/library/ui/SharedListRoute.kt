package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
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
 * still gets an explicit failure with a way out, never an empty screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedListRoute(
    payload: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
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
    ) { padding ->
        when {
            // Checked before the grid: a payload that decodes locally but fails to inspect left the
            // grid drawn with a permanently disabled «حفظ» and no message at all.
            state.invalid -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(TvSpacing.md),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                ImportMessage(text = stringResource(R.string.library_shared_list_invalid))
                // Retrying the same static payload can never succeed; the way out is back.
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_import_close)) }
            }

            shared != null -> SharedListGrid(
                list = shared,
                state = state,
                onSave = viewModel::onConfirm,
                onBack = onBack,
                modifier = Modifier.padding(padding),
            )

            else -> LibraryLoadingState(
                label = stringResource(R.string.library_import_busy_check),
                modifier = Modifier.padding(padding).fillMaxWidth().heightIn(min = 240.dp),
            )
        }
    }
}

/** The shared list itself: posters and titles, no personal state, one deliberate save action. */
@Composable
private fun SharedListGrid(
    list: SharedList,
    state: ImportWebListUiState,
    onSave: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.library_shared_list_count, list.rows.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = TvSpacing.xs),
            )
        }
        items(list.rows, key = { it.key }) { row -> SharedListCard(row = row) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier.padding(top = TvSpacing.sm),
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
}

@Composable
private fun SharedListCard(row: SharedListRow) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(10.dp),
    ) {
        Column {
            TvRemoteImage(
                url = TmdbImages.poster(row.poster),
                contentDescription = row.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(POSTER_ASPECT)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Text(
                text = row.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            )
            row.year?.let { year ->
                Text(
                    text = year.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
                )
            }
        }
    }
}

private const val POSTER_ASPECT = 2f / 3f
