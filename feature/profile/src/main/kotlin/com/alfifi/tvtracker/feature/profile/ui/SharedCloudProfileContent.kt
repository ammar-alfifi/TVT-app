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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
 * page. The counters up top, then the shelves the token allows as openable posters: what
 * the owner liked, what they rated, their watchlist, and each of their lists with its
 * titles. Nothing here can be edited or followed up, because the token that opened it
 * grants reading and nothing else.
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.md),
    ) {
        item {
            SharedLinkNote(text = stringResource(R.string.shared_cloud_live_note))
            SharedProfileHero(name = profile.username, subtitle = null, imageUrl = profile.imageUrl)
            SharedStatsStrip(stats = cloudStats(profile))
        }
        cloudShelves(profile = profile, onOpenItem = onOpenItem)
        item {
            Text(
                text = stringResource(R.string.shared_cloud_lists),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = TvSpacing.md),
            )
        }
        when {
            profile.listsHidden -> item {
                Text(
                    text = stringResource(R.string.shared_cloud_lists_hidden),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = TvSpacing.md),
                )
            }
            profile.lists.isEmpty() -> item {
                Text(
                    text = stringResource(R.string.shared_cloud_lists_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = TvSpacing.md),
                )
            }
            else -> itemsIndexed(profile.lists, key = { index, _ -> index }) { _, list ->
                CloudListSection(list = list, onOpenItem = onOpenItem)
            }
        }
    }
}

/** The liked, rated and watchlist shelves, each present only when the owner has titles there. */
private fun LazyListScope.cloudShelves(
    profile: SharedCloudProfile,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    if (profile.likedItems.isNotEmpty()) {
        item {
            SharedPosterSection(
                items = profile.likedItems,
                onOpenItem = onOpenItem,
                title = stringResource(R.string.profile_stat_liked),
            )
        }
    }
    if (profile.ratedItems.isNotEmpty()) {
        item {
            SharedPosterSection(
                items = profile.ratedItems,
                onOpenItem = onOpenItem,
                title = stringResource(R.string.profile_stat_rated),
            )
        }
    }
    if (profile.watchlistItems.isNotEmpty()) {
        item {
            SharedPosterSection(
                items = profile.watchlistItems,
                onOpenItem = onOpenItem,
                title = stringResource(R.string.profile_stat_watchlist),
            )
        }
    }
}

/** One of the owner's lists: its name and count, then its titles as a poster rail. */
@Composable
private fun CloudListSection(list: SharedCloudList, onOpenItem: (SharedContentItem) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Text(
                text = list.name,
                style = MaterialTheme.typography.titleSmall,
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
        if (list.items.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                items(list.items, key = { item -> item.key }) { item ->
                    SharedPosterCard(
                        item = item,
                        onOpenItem = onOpenItem,
                        modifier = Modifier.width(LIST_POSTER_WIDTH),
                    )
                }
            }
        }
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

private val LIST_POSTER_WIDTH = 104.dp
