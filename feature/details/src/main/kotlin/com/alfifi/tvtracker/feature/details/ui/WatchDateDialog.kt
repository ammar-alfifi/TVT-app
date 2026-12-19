package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.ui.component.TvWatchDateDialog
import com.alfifi.tvtracker.feature.details.R

/**
 * One date picker for both a whole series and a single season. The shared [TvWatchDateDialog]
 * owns the RTL-safe calendar grid and its Western digits; this wrapper keeps the details screen's
 * wording and the same signature its callers already use.
 */
@Composable
fun WatchDateDialog(
    title: String,
    description: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    initialMillis: Long? = null,
    checkboxLabel: String? = null,
    checkboxChecked: Boolean = false,
    onCheckboxChange: ((Boolean) -> Unit)? = null,
) {
    TvWatchDateDialog(
        title = title,
        description = description,
        confirmLabel = confirmLabel,
        dismissLabel = stringResource(R.string.details_series_cancel),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        initialMillis = initialMillis,
        checkboxLabel = checkboxLabel,
        checkboxChecked = checkboxChecked,
        onCheckboxChange = onCheckboxChange,
    )
}
