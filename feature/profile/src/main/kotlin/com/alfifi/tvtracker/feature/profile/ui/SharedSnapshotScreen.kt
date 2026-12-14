package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.ui.component.TvBadgeCard
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedProfileUiState
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * The frozen snapshot a `…/profile?data=` link opens — rebuilt from scratch as three
 * filter tabs over one frame: the owner's profile, the titles frozen with it, and the
 * badges they had unlocked. Read-only; a title tap opens its real details page.
 */
@Composable
internal fun SharedSnapshotScreen(
    state: SharedProfileUiState,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val share = state.share
    if (state.invalid || share == null) {
        SharedFrame(
            title = stringResource(R.string.shared_title),
            onBack = onBack,
            tabs = listOf(SharedTab(key = TAB_PROFILE, label = "")),
            selectedKey = TAB_PROFILE,
            onSelectTab = {},
            modifier = modifier,
        ) { contentModifier ->
            TvStateSection(
                title = stringResource(R.string.shared_invalid),
                description = stringResource(R.string.shared_invalid_desc),
                actionLabel = stringResource(R.string.shared_back),
                onAction = onBack,
                modifier = contentModifier,
            )
        }
        return
    }
    SnapshotContent(
        share = share,
        onBack = onBack,
        onMediaClick = onMediaClick,
        onPersonClick = onPersonClick,
        modifier = modifier,
    )
}

/** The snapshot with its tabs: profile, browsable titles, unlocked badges. */
@Composable
private fun SnapshotContent(
    share: ProfileShare,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val profileLabel = stringResource(R.string.shared_nav_profile)
    val titlesLabel = stringResource(R.string.shared_highlights)
    val badgesLabel = stringResource(R.string.shared_badges_title)
    val tabs = remember(share, profileLabel, titlesLabel, badgesLabel) {
        buildList {
            add(SharedTab(TAB_PROFILE, profileLabel))
            if (share.highlights.isNotEmpty()) add(SharedTab(TAB_TITLES, titlesLabel))
            if (share.badgeIds.isNotEmpty()) add(SharedTab(TAB_BADGES, badgesLabel))
        }
    }
    var requested by remember(share) { mutableStateOf(TAB_PROFILE) }
    val current = effectiveTab(tabs, requested)
    SharedFrame(
        title = stringResource(R.string.shared_title),
        onBack = onBack,
        tabs = tabs,
        selectedKey = current.key,
        onSelectTab = { requested = it },
        modifier = modifier,
    ) { contentModifier ->
        when (current.key) {
            TAB_TITLES -> SharedPosterGrid(
                items = share.highlights,
                onOpenItem = { item ->
                    openSharedItem(item, onMediaClick, onPersonClick)
                },
                modifier = contentModifier,
            )
            TAB_BADGES -> SnapshotBadges(badgeIds = share.badgeIds, modifier = contentModifier)
            else -> SnapshotOverview(share = share, modifier = contentModifier)
        }
    }
}

/** The profile tab: provenance note, hero and the frozen counters. */
@Composable
private fun SnapshotOverview(share: ProfileShare, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item { SharedNote(text = snapshotNote(share)) }
        item {
            SharedHero(
                name = share.name,
                subtitle = pluralStringResource(
                    R.plurals.profile_level_points,
                    share.points,
                    levelLabel(share.level),
                    share.points,
                ),
                imageUrl = share.imageUrl,
            )
        }
        item { SharedStats(stats = snapshotStats(share)) }
    }
}

/** The frozen counters, in the account header's own order and icons. */
@Composable
private fun snapshotStats(share: ProfileShare): List<SharedStat> {
    val stats = share.stats
    return listOf(
        SharedStat(
            icon = Icons.Filled.Visibility,
            value = stats.watched,
            label = stringResource(R.string.profile_stat_watched),
        ),
        SharedStat(
            icon = Icons.Filled.Star,
            value = stats.rated,
            label = stringResource(R.string.profile_stat_rated),
        ),
        SharedStat(
            icon = Icons.Filled.Bookmark,
            value = stats.watchlist,
            label = stringResource(R.string.profile_stat_watchlist),
        ),
        SharedStat(
            icon = Icons.Filled.Favorite,
            value = stats.liked,
            label = stringResource(R.string.profile_stat_liked),
        ),
        SharedStat(
            icon = Icons.Filled.EmojiEvents,
            value = stats.badges,
            label = stringResource(R.string.profile_stat_badges),
        ),
    )
}

/** The badges the snapshot had unlocked, in the badges screen's own column counts. */
@Composable
private fun SnapshotBadges(badgeIds: List<String>, modifier: Modifier = Modifier) {
    val unlocked = remember(badgeIds) {
        val ids = badgeIds.toSet()
        BadgesCatalog.all.filter { badge -> badge.id in ids }
    }
    if (unlocked.isEmpty()) {
        SharedEmptyText(text = stringResource(R.string.shared_no_badges), modifier = modifier)
        return
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(badgeColumnsFor(maxWidth)),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            items(unlocked, key = { badge -> badge.id }) { badge ->
                TvBadgeCard(badge = badge, unlockedAt = null, unlocked = true)
            }
        }
    }
}

/** Badges per row at the badges screen's breakpoints. */
private fun badgeColumnsFor(width: androidx.compose.ui.unit.Dp): Int = when {
    width < 600.dp -> BADGE_COLUMNS_COMPACT
    width < 840.dp -> BADGE_COLUMNS_MEDIUM
    else -> BADGE_COLUMNS_EXPANDED
}

/** The snapshot's age line, dated or honestly undated for older links. */
@Composable
private fun snapshotNote(share: ProfileShare): String {
    val millis = share.createdAtMillis
    val text = if (millis > 0) {
        val date = DateFormat.getDateInstance(DateFormat.DEFAULT, Locale.getDefault())
            .format(Date(millis))
        stringResource(R.string.shared_snapshot_note, date)
    } else {
        stringResource(R.string.shared_snapshot_note_undated)
    }
    return text
}

private const val TAB_PROFILE = "profile"
private const val TAB_TITLES = "titles"
private const val TAB_BADGES = "badges"
private const val BADGE_COLUMNS_COMPACT = 2
private const val BADGE_COLUMNS_MEDIUM = 3
private const val BADGE_COLUMNS_EXPANDED = 4
