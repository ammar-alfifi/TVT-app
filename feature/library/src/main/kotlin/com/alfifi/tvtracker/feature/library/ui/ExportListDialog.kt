package com.alfifi.tvtracker.feature.library.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.toJson
import com.alfifi.tvtracker.core.domain.format.toPlainText
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay

/**
 * Export preview: JSON (re-importable) or a plain-text reading list, with share and copy actions.
 *
 * Button roles follow their weight: sharing leaves the app and is the primary action; copying is a
 * secondary one; closing is the dismissal. The raw payload is previewed as a *sample* — copying and
 * sharing still carry the full export — so a 100-item list never renders megabytes of JSON.
 */
@Composable
internal fun ExportListDialog(
    export: CustomListExport,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    webPayload: String? = null,
) {
    var format by rememberSaveable { mutableStateOf(ExportFormat.JSON) }
    val webFailed = format == ExportFormat.WEB && webPayload == null
    val payload = remember(export, format, webPayload) {
        when (format) {
            ExportFormat.JSON -> export.toJson()
            ExportFormat.TEXT -> export.toPlainText()
            else -> webPayload.orEmpty()
        }
    }
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_DURATION_MS)
            copied = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.library_export_title)) },
        text = {
            ExportPreview(
                payload = payload,
                format = format,
                export = export,
                hasWebPayload = webPayload != null,
                webFailed = webFailed,
                copied = copied,
                onFormatSelect = { format = it },
                onCopy = {
                    copyToClipboard(context, export.listName, payload)
                    copied = true
                },
            )
        },
        confirmButton = {
            Button(
                onClick = { shareText(context, payload) },
                enabled = payload.isNotBlank(),
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_export_share)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_import_close)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportPreview(
    payload: String,
    format: ExportFormat,
    export: CustomListExport,
    hasWebPayload: Boolean,
    webFailed: Boolean,
    copied: Boolean,
    onFormatSelect: (ExportFormat) -> Unit,
    onCopy: () -> Unit,
) {
    val count = if (hasWebPayload) FORMAT_COUNT_WITH_WEB else FORMAT_COUNT
    Column(modifier = Modifier, verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item)) {
        Text(
            text = itemsCount(export.items.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = format == ExportFormat.JSON,
                onClick = { onFormatSelect(ExportFormat.JSON) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = count),
                label = { Text(text = stringResource(R.string.library_export_json)) },
            )
            SegmentedButton(
                selected = format == ExportFormat.TEXT,
                onClick = { onFormatSelect(ExportFormat.TEXT) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = count),
                label = { Text(text = stringResource(R.string.library_export_text)) },
            )
            if (hasWebPayload) {
                SegmentedButton(
                    selected = format == ExportFormat.WEB,
                    onClick = { onFormatSelect(ExportFormat.WEB) },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = count),
                    label = { Text(text = stringResource(R.string.library_export_web)) },
                )
            }
        }
        if (webFailed) {
            Text(
                text = stringResource(R.string.library_export_web_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (payload.isBlank()) {
            Text(
                text = stringResource(R.string.library_export_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = PREVIEW_MAX_HEIGHT),
            ) {
                Text(
                    text = payload.take(PREVIEW_CHARS) +
                        if (payload.length > PREVIEW_CHARS) "…" else "",
                    // The payload is JSON/text, i.e. LTR content: without this the bidi algorithm
                    // mirrors lines inside the Arabic UI and the preview looks corrupted.
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(LibrarySpacing.Item),
                )
            }
            if (payload.length > PREVIEW_CHARS) {
                Text(
                    text = stringResource(R.string.library_export_preview_truncated),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
            ) {
                OutlinedButton(
                    onClick = onCopy,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.padding(end = LibrarySpacing.Tight),
                    )
                    Text(
                        text = stringResource(
                            if (copied) {
                                R.string.library_export_copied_short
                            } else {
                                R.string.library_export_copy
                            },
                        ),
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

/** The three payloads the dialog can show: the app's two, plus the web's backup shape. */
private enum class ExportFormat { JSON, TEXT, WEB }

private const val FORMAT_COUNT = 2
private const val FORMAT_COUNT_WITH_WEB = 3
private const val PREVIEW_CHARS = 800
private val PREVIEW_MAX_HEIGHT = 220.dp
private const val COPIED_DURATION_MS = 2_000L
