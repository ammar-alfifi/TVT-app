@file:Suppress("TooManyFunctions") // one cohesive read-only screen.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedCloudProfileUiState

/**
 * Read-only rendering of a live cloud profile — the counterpart of the web's shared-profile
 * page. One adaptive grid, the way every browsable collection in the app is drawn: the
 * counters up top, then the shelves the token allows as openable posters — what the owner
 * liked, what they rated, their watchlist, and each of their lists with its titles.
 * Nothing here can be edited or followed up, because the token that opened it grants
 * reading and nothing else.
 */
@Composable
internal fun SharedCloudProfileContent(
    state: SharedCloudProfileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
) {
    SharedProfileScaffold(onBack = onBack, modifier = modifier) { padding ->
        when {
            state.loading -> CloudLoading(modifier = Modifier.padding(padding))
            state.retryable -> TvErrorSection(
                message = stringResource(R.string.shared_cloud_error),
                onRetry = onRetry,
                modifier = Modifier.padding(padding),
            )
            state.invalid || state.profile == null -> TvStateSection(
                title = stringResource(R.string.shared_invalid),
                description = stringResource(R.string.shared_invalid_desc),
                actionLabel = stringResource(R.string.badges_back),
                onAction = onBack,
                icon = Icons.Filled.LinkOff,
                modifier = Modifier.padding(padding),
            )
            else -> CloudProfileBody(
                profile = state.profile,
                onOpenItem = { item -> openSharedItem(item, onMediaClick, onPersonClick) },
                modifier = Modifier.padding(padding),
            )
        }
    }
}

@Composable
private fun CloudLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.shared_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CloudProfileBody(
    profile: SharedCloudProfile,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val likedTitle = stringResource(R.string.profile_stat_liked)
    val ratedTitle = stringResource(R.string.profile_stat_rated)
    val watchlistTitle = stringResource(R.string.profile_stat_watchlist)
    val profileLabel = stringResource(R.string.shared_nav_profile)
    val listsLabel = stringResource(R.string.shared_cloud_lists)
    val sections = remember(profile, profileLabel, likedTitle, ratedTitle, watchlistTitle, listsLabel) {
        cloudSections(
            profile = profile,
            profileLabel = profileLabel,
            likedTitle = likedTitle,
            ratedTitle = ratedTitle,
            watchlistTitle = watchlistTitle,
            listsLabel = listsLabel,
        )
    }
    SharedSectionGrid(sections = sections, modifier = modifier.fillMaxSize()) { gridState ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = SHARED_POSTER_MIN_WIDTH),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = TvSpacing.md, end = TvSpacing.md, bottom = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SharedLinkNote(text = stringResource(R.string.shared_cloud_live_note))
                    SharedProfileHero(
                        name = profile.username,
                        subtitle = null,
                        imageUrl = profile.imageUrl,
                    )
                    SharedStatsStrip(stats = cloudStats(profile))
                }
            }
            cloudShelves(
                profile = profile,
                onOpenItem = onOpenItem,
                likedTitle = likedTitle,
                ratedTitle = ratedTitle,
                watchlistTitle = watchlistTitle,
            )
            cloudLists(profile = profile, onOpenItem = onOpenItem)
        }
    }
}

/** Rail stops for the cloud page, counted in grid items from the top. */
private fun cloudSections(
    profile: SharedCloudProfile,
    profileLabel: String,
    likedTitle: String,
    ratedTitle: String,
    watchlistTitle: String,
    listsLabel: String,
): List<SharedSection> = buildList {
    add(SharedSection(key = "profile", label = profileLabel, firstItemIndex = 0))
    var index = 1
    if (profile.likedItems.isNotEmpty()) {
        add(SharedSection("liked", likedTitle, index))
        index += 1 + profile.likedItems.size
    }
    if (profile.ratedItems.isNotEmpty()) {
        add(SharedSection("rated", ratedTitle, index))
        index += 1 + profile.ratedItems.size
    }
    if (profile.watchlistItems.isNotEmpty()) {
        add(SharedSection("watchlist", watchlistTitle, index))
        index += 1 + profile.watchlistItems.size
    }
    add(SharedSection("lists", listsLabel, index))
}

/** The liked, rated and watchlist shelves, each present only when the owner has titles there. */
private fun LazyGridScope.cloudShelves(
    profile: SharedCloudProfile,
    onOpenItem: (SharedContentItem) -> Unit,
    likedTitle: String,
    ratedTitle: String,
    watchlistTitle: String,
) {
    shelf(title = likedTitle, items = profile.likedItems, keyPrefix = "liked", onOpenItem = onOpenItem)
    shelf(title = ratedTitle, items = profile.ratedItems, keyPrefix = "rated", onOpenItem = onOpenItem)
    shelf(
        title = watchlistTitle,
        items = profile.watchlistItems,
        keyPrefix = "watchlist",
        onOpenItem = onOpenItem,
    )
}

/** One shelf: a full-width heading, then its titles in the shared grid. */
private fun LazyGridScope.shelf(
    title: String,
    items: List<SharedContentItem>,
    keyPrefix: String,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    if (items.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }, key = "shelf-$keyPrefix") {
        SharedSectionTitle(text = title)
    }
    items(items, key = { item -> "$keyPrefix:${item.key}" }) { item ->
        SharedPosterCard(item = item, onOpenItem = onOpenItem)
    }
}

/** The owner's lists: a heading per list, then its titles in the shared grid. */
private fun LazyGridScope.cloudLists(
    profile: SharedCloudProfile,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        SharedSectionTitle(text = stringResource(R.string.shared_cloud_lists))
    }
    when {
        profile.listsHidden -> item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.shared_cloud_lists_hidden),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        profile.lists.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.shared_cloud_lists_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> profile.lists.forEachIndexed { index, list ->
            item(
                span = { GridItemSpan(maxLineSpan) },
                key = "list-title-$index",
            ) {
                CloudListHeader(list = list)
            }
            items(list.items, key = { item -> "list-$index:${item.key}" }) { item ->
                SharedPosterCard(item = item, onOpenItem = onOpenItem)
            }
        }
    }
}

/** One of the owner's lists: its name and how many titles it holds in total. */
@Composable
private fun CloudListHeader(list: SharedCloudList) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Text(
            text = list.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = pluralStringResource(
                R.plurals.shared_cloud_list_items,
                list.itemCount,
                list.itemCount,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun cloudStats(profile: SharedCloudProfile): List<SharedStatItem> {
    val stats = mutableListOf(
        SharedStatItem(Icons.Filled.Star, profile.ratedCount, stringResource(R.string.profile_stat_rated)),
        SharedStatItem(
            Icons.Filled.Favorite,
            profile.likedCount,
            stringResource(R.string.profile_stat_liked),
        ),
        SharedStatItem(
            Icons.Filled.Bookmark,
            profile.watchlistCount,
            stringResource(R.string.profile_stat_watchlist),
        ),
    )
    if (!profile.listsHidden) {
        stats += SharedStatItem(
            Icons.AutoMirrored.Filled.List,
            profile.lists.size,
            stringResource(R.string.shared_cloud_lists),
        )
    }
    return stats
}
