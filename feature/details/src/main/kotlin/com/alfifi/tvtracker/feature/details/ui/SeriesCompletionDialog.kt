package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.feature.details.R

/**
 * Completion date for a whole series. The chosen day is stored at local noon so it survives DST
 * and still displays as the same date; it deliberately accepts a past day, which is what makes
 * this the "record a series I watched before" path.
 */
@Composable
fun SeriesCompletionDialog(
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) = WatchDateDialog(
    title = stringResource(R.string.details_series_complete_title),
    description = stringResource(R.string.details_series_complete_desc),
    confirmLabel = stringResource(R.string.details_series_complete_confirm),
    onDismiss = onDismiss,
    onConfirm = onConfirm,
)

@Composable
fun SeriesUncompleteDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.details_series_uncomplete_title)) },
        text = { Text(text = stringResource(R.string.details_series_uncomplete_desc)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.details_series_uncomplete_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.details_series_cancel))
            }
        },
    )
}
