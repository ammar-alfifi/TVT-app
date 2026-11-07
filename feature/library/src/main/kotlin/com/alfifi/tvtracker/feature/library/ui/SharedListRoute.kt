package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.feature.library.ImportWebListViewModel
import com.alfifi.tvtracker.feature.library.R

/**
 * The destination of `https://shownow.pages.dev/list?data=…` — a list someone shared, opened
 * straight in the app.
 *
 * It always shows the preview first and never imports on its own: the link is untrusted input, and
 * the user should see exactly what will be added before it lands in their library. A bad link gets
 * an explicit failure with a retry, never an empty screen.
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

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.library_shared_list_title)) },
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
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(LibrarySpacing.Screen),
            verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
        ) {
            when {
                state.report != null -> {
                    ImportReport(report = state.report!!)
                    Button(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget),
                    ) { Text(text = stringResource(R.string.library_import_close)) }
                }

                state.preview != null -> {
                    ImportPreview(
                        preview = state.preview!!,
                        mode = state.mode,
                        onModeChange = viewModel::onModeChange,
                    )
                    Button(
                        onClick = viewModel::onConfirm,
                        enabled = !state.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget),
                    ) { Text(text = stringResource(R.string.library_import_confirm)) }
                }

                state.busy -> LibraryLoadingState(
                    label = stringResource(R.string.library_import_busy_check),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                )

                state.invalid -> {
                    ImportMessage(text = stringResource(R.string.library_shared_list_invalid))
                    // Retrying the same static payload can never succeed; the way out is back.
                    Button(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget),
                    ) { Text(text = stringResource(R.string.library_import_close)) }
                }

                else -> LibraryLoadingState(
                    label = stringResource(R.string.library_import_busy_check),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                )
            }
        }
    }
}
