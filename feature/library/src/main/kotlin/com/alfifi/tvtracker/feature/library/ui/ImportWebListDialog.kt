package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.feature.library.ImportWebListViewModel
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * "استيراد من الويب": the bridge a web user walks across.
 *
 * The flow has three explicit steps (source → review → result) shown in a stepper, because a
 * five-state dialog left people unsure whether anything had happened yet. A file that is too large
 * says so instead of being silently truncated into "not a backup", the replace mode asks for an
 * extra confirmation, and the warnings the parser collected can finally be read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportWebListDialog(
    onDismiss: () -> Unit,
    viewModel: ImportWebListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var paste by rememberSaveable { mutableStateOf("") }
    var fileError by remember { mutableStateOf<FileReadError?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { readPayload(context, uri) }
            when (result) {
                is ReadResult.Text -> {
                    fileError = null
                    viewModel.onPayloadLoaded(result.value, WebImportSource.BACKUP_FILE)
                }

                is ReadResult.Failed -> fileError = result.error
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ImportHeader(step = state.step(), onDismiss = onDismiss)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = CONTENT_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LibrarySpacing.Screen),
                verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
            ) {
                val report = state.report
                val preview = state.preview
                when {
                    report != null -> ImportReport(report = report)
                    preview != null -> ImportPreview(
                        preview = preview,
                        mode = state.mode,
                        onModeChange = { mode ->
                            viewModel.onModeChange(mode)
                            if (mode == WebImportMode.REPLACE_EXISTING &&
                                (state.preview?.alreadyImportedLists ?: 0) > 0
                            ) {
                                confirmReplace = true
                            }
                        },
                    )

                    else -> ImportSourceStep(
                        paste = paste,
                        onPasteChange = { paste = it },
                        busy = state.busy,
                        onPickFile = {
                            fileError = null
                            picker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onCheckPaste = {
                            if (paste.isNotBlank()) {
                                fileError = null
                                viewModel.onPayloadLoaded(paste, WebImportSource.SHARE_LINK)
                            }
                        },
                    )
                }

                if (state.busy) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = LibrarySpacing.Item),
                        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
                    ) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = stringResource(
                                if (state.preview == null && state.report == null) {
                                    R.string.library_import_busy_check
                                } else {
                                    R.string.library_import_busy_import
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                fileError?.let { error ->
                    ImportMessage(
                        text = stringResource(
                            if (error == FileReadError.TOO_LARGE) {
                                R.string.library_import_file_too_large
                            } else {
                                R.string.library_import_read_error
                            },
                        ),
                    )
                }
                if (state.invalid) {
                    ImportMessage(text = stringResource(R.string.library_import_invalid))
                }
                if (state.failed) {
                    ImportMessage(text = stringResource(R.string.library_import_failed))
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = LibrarySpacing.Item))
            ImportActions(
                state = state,
                onDismiss = onDismiss,
                onImport = {
                    val replacing = state.mode == WebImportMode.REPLACE_EXISTING &&
                        (state.preview?.alreadyImportedLists ?: 0) > 0
                    if (replacing) confirmReplace = true else viewModel.onConfirm()
                },
                onReset = {
                    viewModel.onReset()
                    fileError = null
                    paste = ""
                },
            )
        }
    }

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(text = stringResource(R.string.library_import_replace_confirm_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.library_import_replace_confirm_text,
                        state.preview?.alreadyImportedLists ?: 0,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReplace = false
                        viewModel.onConfirm()
                    },
                ) { Text(text = stringResource(R.string.library_import_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = false }) {
                    Text(text = stringResource(R.string.library_cancel))
                }
            },
        )
    }
}

/** Which of the three steps the sheet is on. */
private fun com.alfifi.tvtracker.feature.library.ImportWebListUiState.step(): Int = when {
    report != null -> 3
    preview != null -> 2
    else -> 1
}

@Composable
private fun ImportHeader(step: Int, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = LibrarySpacing.Screen, end = LibrarySpacing.Tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.library_import_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(
                    R.string.library_import_step_of,
                    step,
                    IMPORT_STEPS,
                ) + " · " + stringResource(
                    when (step) {
                        2 -> R.string.library_import_step_preview
                        3 -> R.string.library_import_step_report
                        else -> R.string.library_import_step_source
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.library_import_close),
            )
        }
    }
}

@Composable
private fun ImportSourceStep(
    paste: String,
    onPasteChange: (String) -> Unit,
    busy: Boolean,
    onPickFile: () -> Unit,
    onCheckPaste: () -> Unit,
) {
    // The sheet's column spaces its children by Item; this step keeps that rhythm inside its own
    // container so it has one emitter at the top level.
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        Text(
            text = stringResource(R.string.library_import_intro),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(
            onClick = onPickFile,
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget),
        ) {
            Icon(
                imageVector = Icons.Filled.FileOpen,
                contentDescription = stringResource(R.string.library_import_pick_file_desc),
            )
            Text(
                text = stringResource(R.string.library_import_pick_file),
                modifier = Modifier.padding(start = LibrarySpacing.Item),
            )
        }
        OutlinedTextField(
            value = paste,
            onValueChange = onPasteChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5,
            label = { Text(text = stringResource(R.string.library_import_paste_label)) },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(
                onClick = onCheckPaste,
                enabled = paste.isNotBlank() && !busy,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_import_check)) }
        }
    }
}

@Composable
private fun ImportActions(
    state: com.alfifi.tvtracker.feature.library.ImportWebListUiState,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onReset: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen)
            .padding(bottom = LibrarySpacing.Screen),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.report != null -> Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_import_close)) }

            state.preview != null -> {
                TextButton(
                    onClick = onReset,
                    enabled = !state.busy,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_cancel)) }
                Button(
                    onClick = onImport,
                    enabled = !state.busy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_import_confirm)) }
            }

            state.invalid -> {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_import_retry)) }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_import_close)) }
            }

            else -> TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_cancel)) }
        }
    }
}

@Composable
internal fun ImportMessage(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
internal fun ImportPreview(
    preview: WebImportPreview,
    mode: WebImportMode,
    onModeChange: (WebImportMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item)) {
        Text(
            text = stringResource(
                R.string.library_import_summary,
                preview.listNames.size,
                preview.folderCount,
                preview.itemCount,
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(R.string.library_import_ratings, preview.ratingCount, preview.imageCount),
            style = MaterialTheme.typography.bodySmall,
        )
        if (preview.titleCount > 0 || preview.favoritePeopleCount > 0 || preview.subscriptionCount > 0) {
            Text(
                text = stringResource(
                    R.string.library_import_titles,
                    preview.titleCount,
                    preview.favoritePeopleCount,
                    preview.subscriptionCount,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            text = stringResource(
                R.string.library_import_names,
                preview.listNames.joinToString(stringResource(R.string.library_list_separator)),
            ),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        if (preview.alreadyImportedLists > 0) {
            Text(
                text = stringResource(R.string.library_import_already, preview.alreadyImportedLists),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item)) {
            FilterChip(
                selected = mode == WebImportMode.SKIP_EXISTING,
                onClick = { onModeChange(WebImportMode.SKIP_EXISTING) },
                label = { Text(text = stringResource(R.string.library_import_mode_skip)) },
            )
            FilterChip(
                selected = mode == WebImportMode.REPLACE_EXISTING,
                onClick = { onModeChange(WebImportMode.REPLACE_EXISTING) },
                label = { Text(text = stringResource(R.string.library_import_mode_replace)) },
            )
        }
        if (mode == WebImportMode.REPLACE_EXISTING && preview.alreadyImportedLists > 0) {
            Text(
                text = stringResource(R.string.library_import_replace_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (preview.isEmpty) {
            Text(
                text = stringResource(R.string.library_import_preview_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ImportReport(report: WebImportReport) {
    var showWarnings by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item)) {
        Text(
            text = stringResource(R.string.library_import_done),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(
                R.string.library_import_report,
                report.listsCreated,
                report.listsMerged,
                report.itemsImported,
                report.ratingsImported,
                report.imagesImported,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (report.titlesImported > 0) {
            Text(
                text = stringResource(
                    R.string.library_import_report_titles,
                    report.titlesImported,
                    report.titlesEnriched,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (report.titlesUnresolved > 0) {
            Text(
                text = stringResource(R.string.library_import_report_unresolved, report.titlesUnresolved),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (report.favoritePeopleImported > 0 || report.subscriptionsImported > 0) {
            Text(
                text = stringResource(
                    R.string.library_import_report_extras,
                    report.favoritePeopleImported,
                    report.subscriptionsImported,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (report.pendingEnrichment > 0) {
            Text(
                text = stringResource(R.string.library_import_pending, report.pendingEnrichment),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (report.imagesFailed > 0) {
            Text(
                text = stringResource(R.string.library_import_images_failed, report.imagesFailed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (report.warnings.isNotEmpty()) {
            // The count alone was useless: the user could never see what went wrong.
            TextButton(
                onClick = { showWarnings = !showWarnings },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Icon(
                    imageVector = if (showWarnings) {
                        Icons.Filled.ExpandLess
                    } else {
                        Icons.Filled.ExpandMore
                    },
                    contentDescription = null,
                )
                Text(
                    text = stringResource(
                        if (showWarnings) {
                            R.string.library_import_warnings_hide
                        } else {
                            R.string.library_import_warnings_show
                        },
                    ),
                    modifier = Modifier.padding(start = LibrarySpacing.Tight),
                )
            }
            Text(
                text = stringResource(R.string.library_import_warnings, report.warnings.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            if (showWarnings) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = WARNINGS_MAX_HEIGHT)
                        .verticalScroll(rememberScrollState()),
                ) {
                    report.warnings.forEach { warning ->
                        Text(
                            text = stringResource(R.string.library_import_note_line, warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Distinguishes "too large" from "unreadable": both used to read as "not a backup". */
private enum class FileReadError { TOO_LARGE, UNREADABLE }

private sealed interface ReadResult {
    data class Text(val value: String) : ReadResult

    data class Failed(val error: FileReadError) : ReadResult
}

/** Reads at most [MAX_PAYLOAD_BYTES]; crossing the cap is reported instead of truncating quietly. */
private fun readPayload(context: android.content.Context, uri: android.net.Uri): ReadResult {
    val text = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val read = stream.read(chunk)
                if (read <= 0) break
                total += read
                if (total > MAX_PAYLOAD_BYTES) return ReadResult.Failed(FileReadError.TOO_LARGE)
                buffer.write(chunk, 0, read)
            }
            buffer.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()
    return if (text.isNullOrBlank()) ReadResult.Failed(FileReadError.UNREADABLE) else ReadResult.Text(text)
}

/** Matches the reader's own cap: a backup with embedded posters can be a few megabytes. */
private const val MAX_PAYLOAD_BYTES = 32 * 1024 * 1024

private const val IMPORT_STEPS = 3
private val CONTENT_MAX_HEIGHT = 460.dp
private val WARNINGS_MAX_HEIGHT = 140.dp
