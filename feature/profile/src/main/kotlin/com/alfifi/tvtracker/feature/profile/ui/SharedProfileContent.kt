@file:Suppress("TooManyFunctions") // one cohesive read-only screen.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.ui.component.TvBadgeCard
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedProfileUiState

/**
 * Read-only rendering of a `…/profile?data=…` link — the app-side counterpart of the web's
 * shared-profile view (which is fed by the cloud instead).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedProfileContent(
    state: SharedProfileUiState,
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
        val share = state.share
        if (share == null) {
            TvStateSection(
                title = stringResource(R.string.shared_invalid),
                modifier = Modifier.padding(padding),
            )
        } else {
            SharedProfileBody(share = share, modifier = Modifier.padding(padding))
        }
    }
}

@Composable
private fun SharedProfileBody(share: ProfileShare, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        SnapshotNote(share = share)
        SharedHero(share = share)
        SharedStatsRow(stats = share.stats.copy(badges = share.badgeIds.size))
        Text(
            text = stringResource(R.string.shared_badges_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = 6.dp),
        )
        SharedBadgesGrid(badgeIds = share.badgeIds)
    }
}

/**
 * A shared card is a frozen snapshot, never the live profile: the note names its date (or says
 * the link predates dating) so the recipient reads ageing numbers as ageing numbers.
 */
@Composable
private fun SnapshotNote(share: ProfileShare) {
    val dated = formatShareDate(share.createdAtMillis)
    val text = if (dated.isNotEmpty()) {
        stringResource(R.string.shared_snapshot_note, dated)
    } else {
        stringResource(R.string.shared_snapshot_note_undated)
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(TvSpacing.sm),
        )
    }
}

@Composable
private fun SharedHero(share: ProfileShare, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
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
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = share.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.profile_level_points,
                    share.points,
                    levelLabel(share.level),
                    share.points,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SharedStatsRow(stats: ProfileStats, modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        item {
            TvStatCard(
                icon = Icons.Filled.Person,
                value = stats.watched,
                label = stringResource(R.string.profile_stat_watched),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Star,
                value = stats.rated,
                label = stringResource(R.string.profile_stat_rated),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Bookmark,
                value = stats.watchlist,
                label = stringResource(R.string.profile_stat_watchlist),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Favorite,
                value = stats.liked,
                label = stringResource(R.string.profile_stat_liked),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.MilitaryTech,
                value = stats.badges,
                label = stringResource(R.string.profile_stat_badges),
            )
        }
    }
}

@Composable
private fun SharedBadgesGrid(badgeIds: List<String>, modifier: Modifier = Modifier) {
    // Hoisted: building the set inside the predicate rebuilt it for every catalogue badge.
    val unlockedIds = badgeIds.toSet()
    val badges = BadgesCatalog.all.filter { it.id in unlockedIds }
    if (badges.isEmpty()) {
        Text(
            text = stringResource(R.string.shared_no_badges),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        )
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columnsFor(maxWidth)),
                contentPadding = PaddingValues(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(badges, key = { badge -> badge.id }) { badge ->
                    TvBadgeCard(badge = badge, unlockedAt = null, unlocked = true)
                }
            }
        }
    }
}

private fun columnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> SHARED_COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> SHARED_COLUMNS_MEDIUM
    else -> SHARED_COLUMNS_EXPANDED
}

private val AVATAR_SIZE = 64.dp
private val AVATAR_ICON = 34.dp
private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val SHARED_COLUMNS_COMPACT = 2
private const val SHARED_COLUMNS_MEDIUM = 3
private const val SHARED_COLUMNS_EXPANDED = 4
