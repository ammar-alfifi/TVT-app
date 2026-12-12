@file:Suppress("TooManyFunctions") // one cohesive read-only screen.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedCloudProfileUiState

/**
 * Read-only rendering of a live cloud profile — the counterpart of the web's shared-profile
 * page. Counters and (unless the token hides them) list names; nothing here can be edited,
 * imported or followed up, because the token that opened it grants reading and nothing else.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedCloudProfileContent(
    state: SharedCloudProfileUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.shared_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.badges_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> CloudLoading(modifier = Modifier.padding(padding))
            state.invalid || state.profile == null -> TvStateSection(
                title = stringResource(R.string.shared_invalid),
                modifier = Modifier.padding(padding),
            )
            else -> CloudProfileBody(profile = state.profile, modifier = Modifier.padding(padding))
        }
    }
}

@Composable
private fun CloudLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun CloudProfileBody(profile: SharedCloudProfile, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = TvSpacing.md),
    ) {
        item {
            LiveNote()
            CloudHero(username = profile.username)
            CloudStatsRow(profile = profile)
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
            else -> items(profile.lists, key = { list -> list.name }) { list ->
                CloudListRow(list = list)
            }
        }
    }
}

/** Names the live nature of this profile, unlike the frozen snapshot card's dated note. */
@Composable
private fun LiveNote() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.shared_cloud_live_note),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(TvSpacing.sm),
        )
    }
}

@Composable
private fun CloudHero(username: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(AVATAR_SIZE)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(AVATAR_ICON),
            )
        }
        Text(
            text = username,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CloudStatsRow(profile: SharedCloudProfile) {
    LazyRow(
        modifier = Modifier.padding(vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        item {
            TvStatCard(
                icon = Icons.Filled.Star,
                value = profile.ratedCount,
                label = stringResource(R.string.profile_stat_rated),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Favorite,
                value = profile.likedCount,
                label = stringResource(R.string.profile_stat_liked),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Bookmark,
                value = profile.watchlistCount,
                label = stringResource(R.string.profile_stat_watchlist),
            )
        }
        if (!profile.listsHidden) {
            item {
                TvStatCard(
                    icon = Icons.AutoMirrored.Filled.List,
                    value = profile.lists.size,
                    label = stringResource(R.string.shared_cloud_lists),
                )
            }
        }
    }
}

@Composable
private fun CloudListRow(list: SharedCloudList) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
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
                text = list.itemCount.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val AVATAR_SIZE = 64.dp
private val AVATAR_ICON = 34.dp
