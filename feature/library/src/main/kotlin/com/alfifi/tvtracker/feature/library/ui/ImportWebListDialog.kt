package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.ManagedActivityResultLauncher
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
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.ImportWebListUiState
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
    var paste by rememberSaveable { mutableStateOf("") }
    var fileError by remember { mutableStateOf<FileReadError?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val picker = rememberPayloadPicker(
        onText = { value ->
            fileError = null
            viewModel.onPayloadLoaded(value, WebImportSource.BACKUP_FILE)
        },
        onError = { fileError = it },
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        ImportSheetContent(
            state = state,
            onDismiss = onDismiss,
            paste = paste,
            onPasteChange = { paste = it },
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
            onModeChange = { viewModel.onModeChange(it) },
            onRequestReplace = { confirmReplace = true },
            onConfirmImport = { viewModel.onConfirm() },
            onReset = {
                viewModel.onReset()
                fileError = null
                paste = ""
            },
            fileError = fileError,
        )
    }

    if (confirmReplace) {
        ReplaceExistingDialog(
            alreadyImportedLists = state.preview?.alreadyImportedLists ?: 0,
            onConfirm = {
                confirmReplace = false
                viewModel.onConfirm()
            },
            onDismiss = { confirmReplace = false },
        )
    }
}

/** The sheet's chrome: header, the scrolling step body, and the action row. */
@Composable
private fun ImportSheetContent(
    state: ImportWebListUiState,
    onDismiss: () -> Unit,
    paste: String,
    onPasteChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onCheckPaste: () -> Unit,
    onModeChange: (WebImportMode) -> Unit,
    onRequestReplace: () -> Unit,
    onConfirmImport: () -> Unit,
    onReset: () -> Unit,
    fileError: FileReadError?,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ImportHeader(step = state.step(), onDismiss = onDismiss)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = CONTENT_MAX_HEIGHT)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            ImportStepBody(
                state = state,
                paste = paste,
                onPasteChange = onPasteChange,
                onPickFile = onPickFile,
                onCheckPaste = onCheckPaste,
                onModeChange = { mode ->
                    onModeChange(mode)
                    if (mode == WebImportMode.REPLACE_EXISTING &&
                        (state.preview?.alreadyImportedLists ?: 0) > 0
                    ) {
                        onRequestReplace()
                    }
                },
            )
            ImportBusyIndicator(
                visible = state.busy,
                checking = state.preview == null && state.report == null,
            )
            ImportStatusMessages(
                fileError = fileError,
                invalid = state.invalid,
                failed = state.failed,
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = TvSpacing.xs))
        ImportActions(
            state = state,
            onDismiss = onDismiss,
            onImport = {
                val replacing = state.mode == WebImportMode.REPLACE_EXISTING &&
                    (state.preview?.alreadyImportedLists ?: 0) > 0
                if (replacing) onRequestReplace() else onConfirmImport()
            },
            onReset = onReset,
        )
    }
}

/** The backup-file picker: reads off the main thread and reports text or a typed failure. */
@Composable
private fun rememberPayloadPicker(
    onText: (String) -> Unit,
    onError: (FileReadError) -> Unit,
): ManagedActivityResultLauncher<Array<String>, android.net.Uri?> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { readPayload(context, uri) }
            when (result) {
                is ReadResult.Text -> onText(result.value)
                is ReadResult.Failed -> onError(result.error)
            }
        }
    }
}

/** The one step body the scroll column shows: result, review, or source. */
@Composable
private fun ImportStepBody(
    state: ImportWebListUiState,
    paste: String,
    onPasteChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onCheckPaste: () -> Unit,
    onModeChange: (WebImportMode) -> Unit,
) {
    val report = state.report
    val preview = state.preview
    when {
        report != null -> ImportReport(report = report)
        preview != null -> ImportPreview(
            preview = preview,
            mode = state.mode,
            onModeChange = onModeChange,
        )

        else -> ImportSourceStep(
            paste = paste,
            onPasteChange = onPasteChange,
            busy = state.busy,
            onPickFile = onPickFile,
            onCheckPaste = onCheckPaste,
        )
    }
}

@Composable
private fun ImportBusyIndicator(visible: Boolean, checking: Boolean) {
    if (!visible) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Text(
            text = stringResource(
                if (checking) {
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

/** The sheet's own failure voices: a document that could not be read, an invalid payload, a failed import. */
@Composable
private fun ImportStatusMessages(fileError: FileReadError?, invalid: Boolean, failed: Boolean) {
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
    if (invalid) {
        ImportMessage(text = stringResource(R.string.library_import_invalid))
    }
    if (failed) {
        ImportMessage(text = stringResource(R.string.library_import_failed))
    }
}

/** The extra confirmation only the replace mode earns, when it would overwrite imported lists. */
@Composable
private fun ReplaceExistingDialog(
    alreadyImportedLists: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_import_replace_confirm_title)) },
        text = {
            Text(
                text = stringResource(
                    R.string.library_import_replace_confirm_text,
                    alreadyImportedLists,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.library_import_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.library_cancel))
            }
        },
    )
}

@Composable
private fun ImportHeader(step: Int, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = TvSpacing.md, end = TvSpacing.xxs),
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
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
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
                modifier = Modifier.padding(start = TvSpacing.xs),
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
            .padding(horizontal = TvSpacing.md)
            .padding(bottom = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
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
