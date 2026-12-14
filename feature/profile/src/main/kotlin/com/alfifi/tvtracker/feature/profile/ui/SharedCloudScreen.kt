package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.toLibraryEntry
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedCloudProfileUiState

/**
 * The live profile a `?cloudProfile=…&token=…` link opens — rebuilt from scratch as
 * filter tabs over the same frame as the snapshot: profile, liked, rated, watchlist and
 * the owner's lists, each tab's titles in the lists' own poster cards. A shelf tab exists
 * only when the owner has titles in it; the lists tab carries the owner's visibility call.
 */
@Composable
internal fun SharedCloudScreen(
    state: SharedCloudProfileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val profile = state.profile
    when {
        state.loading && profile == null -> CloudFrame(onBack = onBack, modifier = modifier) {
            CloudLoading(modifier = it)
        }
        state.retryable -> CloudFrame(onBack = onBack, modifier = modifier) {
            TvErrorSection(
                message = stringResource(R.string.shared_cloud_error),
                onRetry = onRetry,
                modifier = it,
            )
        }
        state.invalid || profile == null -> CloudFrame(onBack = onBack, modifier = modifier) {
            TvStateSection(
                title = stringResource(R.string.shared_invalid),
                description = stringResource(R.string.shared_invalid_desc),
                actionLabel = stringResource(R.string.shared_back),
                onAction = onBack,
                modifier = it,
            )
        }
        else -> CloudContent(
            profile = profile,
            onBack = onBack,
            onMediaClick = onMediaClick,
            onPersonClick = onPersonClick,
            modifier = modifier,
        )
    }
}

/** The frameless-tab shell for the not-loaded states: top bar and one message. */
@Composable
private fun CloudFrame(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    SharedFrame(
        title = stringResource(R.string.shared_title),
        onBack = onBack,
        tabs = listOf(SharedTab(key = TAB_PROFILE, label = "")),
        selectedKey = TAB_PROFILE,
        onSelectTab = {},
        modifier = modifier,
        content = content,
    )
}

/** The labelled loading state while the live document is fetched. */
@Composable
private fun CloudLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(TvSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Text(
            text = stringResource(R.string.shared_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = TvSpacing.sm),
        )
    }
}

/**
 * The fetched profile under its real tabs. The tab set derives from what the owner has —
 * enrichment can only fill titles in, never create a shelf — and the selection falls back
 * to the profile tab whenever its shelf is not in the set.
 */
@Composable
private fun CloudContent(
    profile: SharedCloudProfile,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = cloudTabs(profile)
    var requested by remember { mutableStateOf(TAB_PROFILE) }
    val current = effectiveTab(tabs, requested)
    SharedFrame(
        title = stringResource(R.string.shared_title),
        onBack = onBack,
        tabs = tabs,
        selectedKey = current.key,
        onSelectTab = { requested = it },
        modifier = modifier,
    ) { contentModifier ->
        val openItem: (SharedContentItem) -> Unit = { item ->
            openSharedItem(item, onMediaClick, onPersonClick)
        }
        when (current.key) {
            TAB_LIKED -> SharedPosterGrid(
                items = profile.likedItems,
                onOpenItem = openItem,
                modifier = contentModifier,
            )
            TAB_RATED -> SharedPosterGrid(
                items = profile.ratedItems,
                onOpenItem = openItem,
                modifier = contentModifier,
            )
            TAB_WATCHLIST -> SharedPosterGrid(
                items = profile.watchlistItems,
                onOpenItem = openItem,
                modifier = contentModifier,
            )
            TAB_LISTS -> CloudListsGrid(
                profile = profile,
                onOpenItem = openItem,
                modifier = contentModifier,
            )
            else -> CloudOverview(profile = profile, modifier = contentModifier)
        }
    }
}

/** The profile tab (always) plus one tab per non-empty shelf, plus the lists tab. */
@Composable
private fun cloudTabs(profile: SharedCloudProfile): List<SharedTab> {
    val tabs = mutableListOf(SharedTab(TAB_PROFILE, stringResource(R.string.shared_nav_profile)))
    if (profile.likedItems.isNotEmpty()) {
        tabs += SharedTab(TAB_LIKED, stringResource(R.string.profile_stat_liked))
    }
    if (profile.ratedItems.isNotEmpty()) {
        tabs += SharedTab(TAB_RATED, stringResource(R.string.profile_stat_rated))
    }
    if (profile.watchlistItems.isNotEmpty()) {
        tabs += SharedTab(TAB_WATCHLIST, stringResource(R.string.profile_stat_watchlist))
    }
    tabs += SharedTab(TAB_LISTS, stringResource(R.string.shared_cloud_lists))
    return tabs
}

/** The profile tab: provenance note, hero and the live counters. */
@Composable
private fun CloudOverview(profile: SharedCloudProfile, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item { SharedNote(text = stringResource(R.string.shared_cloud_live_note)) }
        item {
            SharedHero(name = profile.username, subtitle = null, imageUrl = profile.imageUrl)
        }
        item { SharedStats(stats = cloudStats(profile)) }
    }
}

/** The live counters with the account header's icons, lists included. */
@Composable
private fun cloudStats(profile: SharedCloudProfile): List<SharedStat> = listOf(
    SharedStat(
        icon = Icons.Filled.Star,
        value = profile.ratedCount,
        label = stringResource(R.string.profile_stat_rated),
    ),
    SharedStat(
        icon = Icons.Filled.Favorite,
        value = profile.likedCount,
        label = stringResource(R.string.profile_stat_liked),
    ),
    SharedStat(
        icon = Icons.Filled.Bookmark,
        value = profile.watchlistCount,
        label = stringResource(R.string.profile_stat_watchlist),
    ),
    SharedStat(
        icon = Icons.Filled.List,
        value = profile.lists.size,
        label = stringResource(R.string.shared_cloud_lists),
    ),
)

/**
 * The owner's lists in one poster grid: a full-width heading per list (its name and how
 * many titles it holds in total), then that list's titles in the shared cards. The
 * owner's refusal and an empty account both get their honest line instead of a void.
 */
@Composable
private fun CloudListsGrid(
    profile: SharedCloudProfile,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        profile.listsHidden -> SharedEmptyText(
            text = stringResource(R.string.shared_cloud_lists_hidden),
            modifier = modifier,
        )
        profile.lists.isEmpty() -> SharedEmptyText(
            text = stringResource(R.string.shared_cloud_lists_empty),
            modifier = modifier,
        )
        else -> LazyVerticalGrid(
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
            profile.lists.forEachIndexed { index, list ->
                cloudListItems(list = list, listIndex = index, onOpenItem = onOpenItem)
            }
        }
    }
}

/** One owner's list inside the lists grid: heading, then its titles. */
private fun LazyGridScope.cloudListItems(
    list: SharedCloudList,
    listIndex: Int,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }, key = "list-title-$listIndex") {
        CloudListHeading(list = list)
    }
    items(list.items, key = { item -> "list$listIndex:${item.key}" }) { item ->
        TvLibraryCard(entry = item.toLibraryEntry(), onClick = { onOpenItem(item) })
    }
}

/** A list's name over its total count, in the section-title voice. */
@Composable
private fun CloudListHeading(list: SharedCloudList) {
    Column {
        Text(
            text = list.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = pluralStringResource(
                R.plurals.shared_cloud_list_items,
                list.itemCount,
                list.itemCount,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val TAB_PROFILE = "profile"
private const val TAB_LIKED = "liked"
private const val TAB_RATED = "rated"
private const val TAB_WATCHLIST = "watchlist"
private const val TAB_LISTS = "lists"
private val POSTER_MIN_WIDTH = 104.dp
