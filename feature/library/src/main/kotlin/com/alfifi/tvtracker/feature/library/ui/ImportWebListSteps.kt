package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.ImportWebListUiState
import com.alfifi.tvtracker.feature.library.R

@Composable
internal fun ImportMessage(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** The preview's tallies: ratings, library titles, the names, and the already-imported note. */
@Composable
private fun ImportPreviewCounts(preview: WebImportPreview) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
                text = pluralStringResource(
                    R.plurals.library_import_already,
                    preview.alreadyImportedLists,
                    preview.alreadyImportedLists,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
internal fun ImportPreview(
    preview: WebImportPreview,
    mode: WebImportMode,
    onModeChange: (WebImportMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = stringResource(
                R.string.library_import_summary,
                preview.listNames.size,
                preview.folderCount,
                preview.itemCount,
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        ImportPreviewCounts(preview)
        ImportModeChips(mode = mode, onModeChange = onModeChange)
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

/** Skip-or-replace: what happens to lists this backup already imported. */
@Composable
private fun ImportModeChips(mode: WebImportMode, onModeChange: (WebImportMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
}

@Composable
internal fun ImportReport(report: WebImportReport) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
        val hasCounts = report.titlesImported > 0 ||
            report.titlesUnresolved > 0 ||
            report.favoritePeopleImported > 0 ||
            report.subscriptionsImported > 0 ||
            report.pendingEnrichment > 0 ||
            report.imagesFailed > 0
        if (hasCounts) {
            ImportReportCounts(report)
        }
        ImportWarningsSection(report)
    }
}

/** The conditional tallies under the headline counts: each speaks only when it has something to say. */
@Composable
private fun ImportReportCounts(report: WebImportReport) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
                text = pluralStringResource(
                    R.plurals.library_import_report_unresolved,
                    report.titlesUnresolved,
                    report.titlesUnresolved,
                ),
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
                text = pluralStringResource(
                    R.plurals.library_import_pending,
                    report.pendingEnrichment,
                    report.pendingEnrichment,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (report.imagesFailed > 0) {
            Text(
                text = pluralStringResource(
                    R.plurals.library_import_images_failed,
                    report.imagesFailed,
                    report.imagesFailed,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

/** The parser's warnings, behind their toggle: the count alone was useless to the user. */
@Composable
private fun ImportWarningsSection(report: WebImportReport) {
    if (report.warnings.isEmpty()) return
    var showWarnings by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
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
                modifier = Modifier.padding(start = TvSpacing.xxs),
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

/** Tallest the expanded warnings list grows before it scrolls. */
private val WARNINGS_MAX_HEIGHT = 140.dp

/** Which of the three steps the sheet is on. */
internal fun com.alfifi.tvtracker.feature.library.ImportWebListUiState.step(): Int = when {
    report != null -> 3
    preview != null -> 2
    else -> 1
}
