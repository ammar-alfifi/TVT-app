package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge

/** State of the achievements screen (hero + category tabs + grid). */
data class BadgesUiState(
    val category: BadgeCategory? = null,
    val badges: List<UnlockedBadge> = emptyList(),
    /** The unlock ledger stream failed; the screen says so instead of showing stale data. */
    val failed: Boolean = false,
) {

    /**
     * One lookup table per state, built on first use.
     *
     * This was a getter, so the grid built a map of every unlocked badge *once per cell* — the
     * screen's cost grew with the square of the catalogue.
     */
    private val unlockedAt: Map<String, Long> by lazy(LazyThreadSafetyMode.NONE) {
        badges.associate { it.badgeId to it.unlockedAt }
    }

    /** Unlock timestamp of a badge, or `null` while it is still locked. */
    fun unlockedAt(badgeId: String): Long? = unlockedAt[badgeId]

    /**
     * The unlocks this catalog can score, once each — the same set [points] is summed over, so
     * the count can never pass the catalog total the way raw row counts could.
     */
    private val knownUnlockedIds: Set<String> by lazy(LazyThreadSafetyMode.NONE) {
        BadgesCatalog.knownIdsOf(badges.map { it.badgeId })
    }

    val visible: List<BadgeDefinition> by lazy(LazyThreadSafetyMode.NONE) {
        BadgesCatalog.byCategory(category)
    }

    val points: Int by lazy(LazyThreadSafetyMode.NONE) {
        BadgesCatalog.pointsOf(badges.map { it.badgeId })
    }

    val level: ProfileLevel by lazy(LazyThreadSafetyMode.NONE) { BadgeLevels.levelFor(points) }

    val unlockedCount: Int get() = knownUnlockedIds.size

    val totalCount: Int get() = BadgesCatalog.all.size
}
