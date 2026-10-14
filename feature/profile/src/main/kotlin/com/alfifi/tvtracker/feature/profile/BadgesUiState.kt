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
) {

    private val unlockedAt: Map<String, Long> get() = badges.associate { it.badgeId to it.unlockedAt }

    /** Unlock timestamp of a badge, or `null` while it is still locked. */
    fun unlockedAt(badgeId: String): Long? = unlockedAt[badgeId]

    val visible: List<BadgeDefinition> get() = BadgesCatalog.byCategory(category)

    val points: Int get() = BadgesCatalog.pointsOf(badges.map { it.badgeId })

    val level: ProfileLevel get() = BadgeLevels.levelFor(points)

    val unlockedCount: Int get() = badges.size

    val totalCount: Int get() = BadgesCatalog.all.size
}
