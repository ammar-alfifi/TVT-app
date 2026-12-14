@file:Suppress("TooManyFunctions") // one cohesive read-only screen.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.TvBadgeCard
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.SharedProfileUiState

/**
 * Read-only rendering of a `…/profile?data=…` link — the app-side counterpart of the web's
 * shared-profile view (which is fed by the cloud instead).
 */
@Composable
internal fun SharedProfileContent(
    state: SharedProfileUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
) {
    SharedProfileScaffold(onBack = onBack, modifier = modifier) { padding ->
        val share = state.share
        if (share == null) {
            SharedInvalidState(onBack = onBack, modifier = Modifier.padding(padding))
        } else {
            SharedProfileBody(
                share = share,
                onOpenItem = { item -> openSharedItem(item, onMediaClick, onPersonClick) },
                modifier = Modifier.padding(padding),
            )
        }
    }
}

/** A tap on a browsable title opens what it names, exactly as in a list grid. */
internal fun openSharedItem(
    item: SharedContentItem,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
) {
    val summary = item.toSummary()
    if (summary != null) {
        onMediaClick(summary)
        return
    }
    item.personId()?.let(onPersonClick)
}

/** A link that opens nothing still needs a way out: say why, then offer the way back. */
@Composable
private fun SharedInvalidState(onBack: () -> Unit, modifier: Modifier = Modifier) {
    TvStateSection(
        title = stringResource(R.string.shared_invalid),
        description = stringResource(R.string.shared_invalid_desc),
        actionLabel = stringResource(R.string.badges_back),
        onAction = onBack,
        icon = Icons.Filled.LinkOff,
        modifier = modifier,
    )
}

@Composable
private fun SharedProfileBody(
    share: ProfileShare,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val badges = remember(share.badgeIds) {
        val unlockedIds = share.badgeIds.toSet()
        BadgesCatalog.all.filter { badge -> badge.id in unlockedIds }
    }
    // One scrolling column: the note, hero and stats scroll away with the badges instead
    // of the header being pinned above a nested grid for every screen height.
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item {
            SharedLinkNote(text = snapshotNote(share))
        }
        item {
            SharedProfileHero(
                name = share.name,
                imageUrl = share.imageUrl,
                subtitle = pluralStringResource(
                    R.plurals.profile_level_points,
                    share.points,
                    levelLabel(share.level),
                    share.points,
                ),
            )
        }
        item {
            SharedStatsStrip(stats = snapshotStats(share))
        }
        if (share.highlights.isNotEmpty()) {
            item {
                SharedPosterSection(
                    items = share.highlights,
                    onOpenItem = onOpenItem,
                    title = stringResource(R.string.shared_highlights),
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.shared_badges_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = TvSpacing.md),
            )
        }
        item {
            if (badges.isEmpty()) {
                Text(
                    text = stringResource(R.string.shared_no_badges),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = TvSpacing.md),
                )
            } else {
                SharedBadges(badges = badges)
            }
        }
    }
}

/** Badge rows at the old grid's column counts, drawn inside the scrolling column. */
@Composable
private fun SharedBadges(badges: List<BadgeDefinition>) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = sharedColumnsFor(maxWidth)
        Column(
            modifier = Modifier.padding(horizontal = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            badges.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                    row.forEach { badge ->
                        TvBadgeCard(
                            badge = badge,
                            unlockedAt = null,
                            unlocked = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * A shared card is a frozen snapshot, never the live profile: the note names its date (or says
 * the link predates dating) so the recipient reads ageing numbers as ageing numbers.
 */
@Composable
private fun snapshotNote(share: ProfileShare): String {
    val dated = formatShareDate(share.createdAtMillis)
    return if (dated.isNotEmpty()) {
        stringResource(R.string.shared_snapshot_note, dated)
    } else {
        stringResource(R.string.shared_snapshot_note_undated)
    }
}

@Composable
private fun snapshotStats(share: ProfileShare): List<SharedStatItem> = listOf(
    SharedStatItem(Icons.Filled.Person, share.stats.watched, stringResource(R.string.profile_stat_watched)),
    SharedStatItem(Icons.Filled.Star, share.stats.rated, stringResource(R.string.profile_stat_rated)),
    SharedStatItem(
        Icons.Filled.Bookmark,
        share.stats.watchlist,
        stringResource(R.string.profile_stat_watchlist),
    ),
    SharedStatItem(Icons.Filled.Favorite, share.stats.liked, stringResource(R.string.profile_stat_liked)),
    SharedStatItem(
        Icons.Filled.MilitaryTech,
        share.badgeIds.size,
        stringResource(R.string.profile_stat_badges),
    ),
)
