package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R

/**
 * Accessibility minimum for any interactive surface (Material 3 recommends 48dp).
 *
 * Distances in this feature come from [TvSpacing] — the app's one scale, see
 * `docs/DESIGN_SYSTEM.md` — and radii from [MaterialTheme.shapes]; this file carries only the
 * touch-target minimum, which is not a distance between things.
 */
internal val MinTouchTarget = 48.dp

/**
 * The height every text field in the app draws at, so a control that sits beside one (the sort
 * menu next to the library search field) lines up with it instead of floating shorter.
 */
internal val FieldHeight = 56.dp

/**
 * Explicit loading state. Every list surface shows this instead of its empty state while data is
 * still arriving, so "empty" always means "the user has nothing here".
 */
@Composable
internal fun LibraryLoadingState(
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.library_loading),
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(TvSpacing.md * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = TvSpacing.sm),
        )
    }
}

/** Explicit failure state with a retry action; never rendered as an empty list. */
@Composable
internal fun LibraryErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    TvStateSection(
        title = stringResource(R.string.library_load_failed_title),
        description = stringResource(R.string.library_load_failed_desc),
        actionLabel = stringResource(R.string.library_retry),
        onAction = onRetry,
        icon = ICON_ERROR,
        modifier = modifier,
    )
}

/** A compact empty state: always offers the next step when one exists. */
@Composable
internal fun LibraryEmptyState(
    title: String,
    description: String?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    TvStateSection(
        title = title,
        description = description,
        actionLabel = actionLabel,
        onAction = onAction,
        icon = icon,
        modifier = modifier.fillMaxSize().heightIn(min = 200.dp),
    )
}

/** «٣ عناصر» / «٣ عنصر» — Arabic plural forms resolved by the platform. */
@Composable
internal fun itemsCount(count: Int): String =
    pluralStringResource(R.plurals.library_items_count, count, count)

@Composable
internal fun listsCount(count: Int): String =
    pluralStringResource(R.plurals.library_lists_count, count, count)

@Composable
internal fun foldersCount(count: Int): String =
    pluralStringResource(R.plurals.library_folders_count, count, count)

@Composable
internal fun episodesCount(count: Int): String =
    pluralStringResource(R.plurals.library_episodes_count, count, count)

@Composable
internal fun seasonsCount(count: Int): String =
    pluralStringResource(R.plurals.library_seasons_count, count, count)

/** The empty-list warning icon, shared by the shell and the list surfaces. */
private val ICON_ERROR = androidx.compose.material.icons.Icons.Filled.CloudOff
