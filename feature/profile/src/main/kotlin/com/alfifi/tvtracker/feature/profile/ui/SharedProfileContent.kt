@file:Suppress("TooManyFunctions") // one cohesive read-only screen.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
    val profileLabel = stringResource(R.string.shared_nav_profile)
    val highlightsLabel = stringResource(R.string.shared_highlights)
    val badgesLabel = stringResource(R.string.shared_badges_title)
    val sections = remember(share, profileLabel, highlightsLabel, badgesLabel) {
        snapshotSections(
            highlightsCount = share.highlights.size,
            profileLabel = profileLabel,
            highlightsLabel = highlightsLabel,
            badgesLabel = badgesLabel,
        )
    }
    // One adaptive grid under a sticky section rail, the way every browsable collection
    // in the app is drawn: the note, hero and stats are full-width rows above the titles,
    // everything scrolls as one page, and the rail jumps between its shelves.
    SharedSectionGrid(sections = sections, modifier = modifier) { gridState ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = SHARED_POSTER_MIN_WIDTH),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = TvSpacing.md, end = TvSpacing.md, bottom = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SharedLinkNote(text = snapshotNote(share))
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SharedProfileHero(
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
            item(span = { GridItemSpan(maxLineSpan) }) {
                SharedStatsStrip(stats = snapshotStats(share))
            }
            snapshotHighlights(share = share, onOpenItem = onOpenItem)
            snapshotBadges(badges = badges)
        }
    }
}

/** The frozen browsable titles: a heading, then their lists-identical cards. */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.snapshotHighlights(
    share: ProfileShare,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    if (share.highlights.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }) {
        SharedSectionTitle(text = stringResource(R.string.shared_highlights))
    }
    items(share.highlights, key = { item -> item.key }) { item ->
        SharedPosterCard(item = item, onOpenItem = onOpenItem)
    }
}

/** Rail stops for the snapshot page, counted in grid items from the top. */
private fun snapshotSections(
    highlightsCount: Int,
    profileLabel: String,
    highlightsLabel: String,
    badgesLabel: String,
): List<SharedSection> = buildList {
    add(SharedSection(key = "profile", label = profileLabel, firstItemIndex = 0))
    var index = 3
    if (highlightsCount > 0) {
        add(SharedSection("highlights", highlightsLabel, index))
        index += 1 + highlightsCount
    }
    add(SharedSection("badges", badgesLabel, index))
}

/** The badges heading and the unlocked badges (or the honest empty line). */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.snapshotBadges(
    badges: List<BadgeDefinition>,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        SharedSectionTitle(text = stringResource(R.string.shared_badges_title))
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        if (badges.isEmpty()) {
            Text(
                text = stringResource(R.string.shared_no_badges),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SharedBadges(badges = badges)
        }
    }
}

/** Badge rows at the badges screen's column counts, inside one full-width grid cell. */
@Composable
private fun SharedBadges(badges: List<BadgeDefinition>) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = sharedColumnsFor(maxWidth)
        Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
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
