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
import androidx.compose.foundation.lazy.LazyColumn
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
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedCloudProfileUiState

/**
 * Read-only rendering of a live cloud profile — the counterpart of the web's shared-profile
 * page. Counters and (unless the token hides them) list names; nothing here can be edited,
 * imported or followed up, because the token that opened it grants reading and nothing else.
 */
@Composable
internal fun SharedCloudProfileContent(
    state: SharedCloudProfileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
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
            else -> CloudProfileBody(profile = state.profile, modifier = Modifier.padding(padding))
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
private fun CloudProfileBody(profile: SharedCloudProfile, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        item {
            SharedLinkNote(text = stringResource(R.string.shared_cloud_live_note))
            SharedProfileHero(name = profile.username, subtitle = null)
            SharedStatsStrip(stats = cloudStats(profile))
        }
        item {
            Text(
                text = stringResource(R.string.shared_cloud_lists),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = 6.dp),
            )
        }
        when {
            profile.listsHidden -> item {
                Text(
                    text = stringResource(R.string.shared_cloud_lists_hidden),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                )
            }
            profile.lists.isEmpty() -> item {
                Text(
                    text = stringResource(R.string.shared_cloud_lists_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                )
            }
            else -> itemsIndexed(profile.lists, key = { index, _ -> index }) { _, list ->
                CloudListRow(list = list)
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

@Composable
private fun CloudListRow(list: SharedCloudList) {
    TvCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
    ) {
        Row(
            modifier = Modifier.padding(TvSpacing.sm),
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
    }
}
