package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toLibraryEntry
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R

/**
 * Building blocks of the screens a share link opens, written fresh: a standard top bar,
 * a sticky row of filter chips that swap the content below instantly (no scrolling to a
 * section, nothing to get out of sync), canonical stat cards, and the lists' own poster
 * card. Everything here is read-only; the only way out is back or into a title's page.
 */

internal data class SharedTab(val key: String, val label: String)

/** One number in a shared profile's header, drawn as a canonical stat card. */
internal data class SharedStat(val icon: ImageVector, val value: Int, val label: String)

/**
 * The shared screens' frame: top bar, then (when there is more than one tab) a sticky
 * chip row, then the selected tab's content filling what remains. Switching a chip
 * replaces the content wholesale — the tab state is a plain key, so nothing can point
 * at a section that is not on screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedFrame(
    title: String,
    onBack: () -> Unit,
    tabs: List<SharedTab>,
    selectedKey: String,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.shared_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            if (tabs.size > 1) {
                TabRow(
                    tabs = tabs,
                    selectedKey = selectedKey,
                    onSelectTab = onSelectTab,
                )
            }
            content(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** The sticky filter chips: tap one and its content replaces what is below. */
@Composable
private fun TabRow(
    tabs: List<SharedTab>,
    selectedKey: String,
    onSelectTab: (String) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        itemsIndexed(tabs, key = { _, tab -> tab.key }) { _, tab ->
            FilterChip(
                selected = tab.key == selectedKey,
                onClick = { onSelectTab(tab.key) },
                label = {
                    Text(text = tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
            )
        }
    }
}

/** The tab actually shown: the requested one when it still exists, else the first. */
internal fun effectiveTab(tabs: List<SharedTab>, requestedKey: String): SharedTab =
    tabs.firstOrNull { tab -> tab.key == requestedKey } ?: tabs.first()

/**
 * The profile header: avatar, name and one muted subtitle line. The avatar is whatever
 * form the source carried — a data URI decoded locally (the image loader cannot fetch
 * those), a remote portrait, or, when there is none, the name's initial tile.
 */
@Composable
internal fun SharedHero(
    name: String,
    subtitle: String?,
    imageUrl: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        SharedAvatar(name = name, imageUrl = imageUrl)
        Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The honest provenance line under the top bar: frozen snapshot, or live document. */
@Composable
internal fun SharedNote(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xs),
        )
    }
}

/**
 * The stats in balanced rows of three: cards share the row width equally and a short
 * last row is padded with empty space so its cards keep the full column width.
 */
@Composable
internal fun SharedStats(stats: List<SharedStat>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        stats.chunked(STATS_PER_ROW).forEach { rowStats ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                rowStats.forEach { stat ->
                    TvStatCard(
                        icon = stat.icon,
                        value = stat.value,
                        label = stat.label,
                        width = null,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(STATS_PER_ROW - rowStats.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * One browsable shelf of titles: the adaptive poster grid every collection in the app
 * uses, each title drawn with the lists' own card (`TvLibraryCard` over a `LibraryEntry`).
 */
@Composable
internal fun SharedPosterGrid(
    items: List<SharedContentItem>,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = POSTER_MIN_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvSpacing.md,
            top = TvSpacing.xs,
            end = TvSpacing.md,
            bottom = TvSpacing.md,
        ),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        items(items, key = { item -> item.key }) { item ->
            TvLibraryCard(
                entry = item.toLibraryEntry(),
                onClick = { onOpenItem(item) },
            )
        }
    }
}

/** A plain centered line for a tab with nothing lawful to show. */
@Composable
internal fun SharedEmptyText(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(TvSpacing.md),
        )
    }
}

/** Opens a shared title where every other grid opens it: its details page, or the person. */
internal fun openSharedItem(
    item: SharedContentItem,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
) {
    val personId = item.personId()
    if (personId != null) {
        onPersonClick(personId)
    } else {
        item.toSummary()?.let(onMediaClick)
    }
}

private const val STATS_PER_ROW = 3
private val POSTER_MIN_WIDTH = 104.dp
