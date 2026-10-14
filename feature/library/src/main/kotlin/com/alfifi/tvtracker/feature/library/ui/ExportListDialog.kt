package com.alfifi.tvtracker.feature.library.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.toJson
import com.alfifi.tvtracker.core.domain.format.toPlainText
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.feature.library.R

/**
 * Export preview: JSON (re-importable) or a plain-text reading list, with share + copy actions.
 * Both formats come from the pure domain formatter, so the same output is unit-tested.
 */
@Composable
internal fun ExportListDialog(
    export: CustomListExport,
    onDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var asJson by rememberSaveable { mutableStateOf(true) }
    val payload = remember(export, asJson) {
        if (asJson) export.toJson() else export.toPlainText()
    }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.library_export_title)) },
        text = {
            ExportPreview(
                payload = payload,
                asJson = asJson,
                onFormatSelect = { json -> asJson = json },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    copyToClipboard(context, export.listName, payload)
                    onCopySuccess()
                },
            ) {
                Text(text = stringResource(R.string.library_export_copy))
            }
        },
        dismissButton = {
            TextButton(onClick = { shareText(context, payload) }) {
                Text(text = stringResource(R.string.library_export_share))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportPreview(
    payload: String,
    asJson: Boolean,
    onFormatSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = asJson,
                onClick = { onFormatSelect(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = FORMAT_COUNT),
                label = { Text(text = stringResource(R.string.library_export_json)) },
            )
            SegmentedButton(
                selected = !asJson,
                onClick = { onFormatSelect(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = FORMAT_COUNT),
                label = { Text(text = stringResource(R.string.library_export_text)) },
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = PREVIEW_MAX_HEIGHT)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = payload.ifBlank { stringResource(R.string.library_export_empty) },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(12.dp),
            )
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

private const val FORMAT_COUNT = 2
private val PREVIEW_MAX_HEIGHT = 260.dp
