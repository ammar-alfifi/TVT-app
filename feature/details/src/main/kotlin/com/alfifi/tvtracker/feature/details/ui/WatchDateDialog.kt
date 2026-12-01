package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * One date picker for both a whole series and a single season. The chosen day is stored at local
 * noon so it displays as the same date across DST, and past days are allowed on purpose: that is
 * how previously watched content is recorded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchDateDialog(
    title: String,
    description: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    initialMillis: Long? = null,
) {
    // Editing an old entry must open on its own date: defaulting to today silently moved a
    // 2025 viewing to today the moment the user confirmed without scrolling back.
    val initial = remember(initialMillis) { initialMillis ?: System.currentTimeMillis() }
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.toUtcDateMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { onConfirm(it.toLocalNoonMillis()) }
                    onDismiss()
                },
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.details_series_cancel))
            }
        },
    ) {
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = TvSpacing.lg, vertical = TvSpacing.xs),
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvSpacing.lg),
            )
            DatePicker(state = state, showModeToggle = false)
        }
    }
}

private fun Long.toUtcDateMillis(): Long =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toLocalNoonMillis(): Long =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
        .atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
