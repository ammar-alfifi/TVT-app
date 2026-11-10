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
import com.alfifi.tvtracker.feature.library.R

/**
 * Spacing scale shared by every surface in the library feature.
 *
 * The scale is 4/8/12/16/24 — the same steps as the Material 3 spacing conventions — so a sheet, a
 * card and a grid row never drift apart. Radii come from [MaterialTheme.shapes] instead of local
 * numbers, and every tappable target uses [MinTouchTarget].
 *
 * The file carries the feature name rather than the object's: it is the library screen's whole
 * shared UI vocabulary, and only one of its declarations is a type.
 */
@Suppress("MatchingDeclarationName")
internal object LibrarySpacing {
    val Screen = 16.dp
    val Section = 12.dp
    val Item = 8.dp
    val Tight = 4.dp

    /** Bottom content inset that keeps the last row clear of the navigation bar. */
    val FabInset = 24.dp

    /**
     * Bottom content inset for a screen that has a floating action button: the last row must be able
     * to scroll fully above the button, otherwise its own actions sit under it.
     */
    val FabSpace = 96.dp
}

/** Accessibility minimum for any interactive surface (Material 3 recommends 48dp). */
internal val MinTouchTarget = 48.dp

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
            .padding(LibrarySpacing.Screen * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = LibrarySpacing.Section),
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
