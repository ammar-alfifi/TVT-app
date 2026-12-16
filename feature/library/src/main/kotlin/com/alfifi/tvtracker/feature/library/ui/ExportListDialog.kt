package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.toJson
import com.alfifi.tvtracker.core.domain.format.toPlainText
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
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
    liveLink: String? = null,
    onRevokeLiveLink: (() -> Unit)? = null,
) {
    var format by rememberSaveable { mutableStateOf(ExportFormat.JSON) }
    val webFailed = format == ExportFormat.WEB && webPayload == null
    // The link is the owner's live cloud link for this one list: it stays current as the list
    // changes, and stops working when its token is revoked or expires.
    val shareLink = remember(liveLink) { liveLink?.takeIf { it.isNotBlank() } }
    LaunchedEffect(shareLink) { if (format == ExportFormat.LINK && shareLink == null) format = ExportFormat.JSON }
    // Only the plain-text reading list needs the localized count line; the other three formats
    // carry their own shape, so the plural is not resolved for them.
    val labels = exportLabels(export, format)
    val payload = remember(export, format, webPayload, shareLink, labels) {
        when (format) {
            ExportFormat.JSON -> export.toJson()
            ExportFormat.TEXT ->
                export.toPlainText(labels.items, labels.snapshot, labels.truncated)
            ExportFormat.WEB -> webPayload.orEmpty()
            ExportFormat.LINK -> shareLink.orEmpty()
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
                hasLink = shareLink != null,
                webFailed = webFailed,
                copied = copied,
                onFormatSelect = { format = it },
                onCopy = {
                    copyToClipboard(context, export.listName, payload)
                    copied = true
                },
                onRevokeLiveLink = onRevokeLiveLink,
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

/** The lines the plain-text export opens with; the other formats carry their own shape. */
private data class ExportLabels(val items: String, val snapshot: String?, val truncated: String?)

/**
 * The localized count line, plus the snapshot line for a smart list — which has no stored rows,
 * so its export is the answer its rules give at that moment (D-D).
 */
@Composable
private fun exportLabels(export: CustomListExport, format: ExportFormat): ExportLabels {
    if (format != ExportFormat.TEXT) return ExportLabels(items = "", snapshot = null, truncated = null)
    return ExportLabels(
        items = pluralStringResource(R.plurals.library_export_items, export.items.size, export.items.size),
        snapshot = stringResource(R.string.library_export_snapshot).takeIf { export.isSnapshot },
        // The cap is a fact of the file, so the file says it instead of ending silently.
        truncated = pluralStringResource(R.plurals.library_export_truncated, export.items.size, export.items.size)
            .takeIf { export.isTruncated },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportPreview(
    payload: String,
    format: ExportFormat,
    export: CustomListExport,
    hasWebPayload: Boolean,
    hasLink: Boolean,
    webFailed: Boolean,
    copied: Boolean,
    onFormatSelect: (ExportFormat) -> Unit,
    onCopy: () -> Unit,
    onRevokeLiveLink: (() -> Unit)? = null,
) {
    Column(modifier = Modifier, verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = itemsCount(export.items.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FormatSelector(
            format = format,
            hasWebPayload = hasWebPayload,
            hasLink = hasLink,
            onSelect = onFormatSelect,
        )
        PayloadBody(payload = payload, webFailed = webFailed, copied = copied, onCopy = onCopy)
        if (format == ExportFormat.LINK && onRevokeLiveLink != null) {
            TextButton(onClick = onRevokeLiveLink) {
                Text(text = stringResource(R.string.library_export_revoke_link))
            }
        }
    }
}

/** The formats the list can leave the app in; each is named for what it actually is. */
@Composable
private fun FormatSelector(
    format: ExportFormat,
    hasWebPayload: Boolean,
    hasLink: Boolean,
    onSelect: (ExportFormat) -> Unit,
) {
    val formats = buildList {
        add(ExportFormat.JSON)
        add(ExportFormat.TEXT)
        if (hasWebPayload) add(ExportFormat.WEB)
        if (hasLink) add(ExportFormat.LINK)
    }
    TvSegmentedControl(
        labels = formats.map { format ->
            stringResource(
                when (format) {
                    ExportFormat.JSON -> R.string.library_export_json
                    ExportFormat.TEXT -> R.string.library_export_text
                    ExportFormat.WEB -> R.string.library_export_web
                    ExportFormat.LINK -> R.string.library_export_link
                },
            )
        },
        selectedIndex = formats.indexOf(format),
        onSelect = { index -> onSelect(formats[index]) },
        minTouchTarget = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The payload preview plus the copy action; the share button lives in the dialog's confirm slot. */
@Composable
private fun PayloadBody(
    payload: String,
    webFailed: Boolean,
    copied: Boolean,
    onCopy: () -> Unit,
) {
    when {
        webFailed -> Text(
            text = stringResource(R.string.library_export_web_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )

        payload.isBlank() -> Text(
            text = stringResource(R.string.library_export_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        else -> Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
                        .padding(TvSpacing.xs),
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
            CopyAction(copied = copied, onCopy = onCopy)
        }
    }
}

/** Copy the whole payload; the confirmation is the label itself, not a snackbar. */
@Composable
private fun CopyAction(copied: Boolean, onCopy: () -> Unit) {
    OutlinedButton(
        onClick = onCopy,
        modifier = Modifier.heightIn(min = MinTouchTarget),
    ) {
        Icon(
            imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
            contentDescription = null,
            modifier = Modifier.padding(end = TvSpacing.xxs),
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

/** The three payloads the dialog can show: the app's two, plus the web's backup shape. */
private enum class ExportFormat { JSON, TEXT, WEB, LINK }

/** JSON and text always exist; the web payload and its link are added when the list can build one. */
private const val PREVIEW_CHARS = 800
private val PREVIEW_MAX_HEIGHT = 220.dp
private const val COPIED_DURATION_MS = 2_000L
