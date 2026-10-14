package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats

/**
 * Decides which badges a stats snapshot earns.
 *
 * The web runs the same loop inside `BadgeManager.checkAndUnlock()` after every relevant write
 * (debounced); here the repository re-runs it whenever the Room streams emit, which is the same
 * "check on every write" contract without the debounce timer.
 */
object BadgesEvaluator {

    /**
     * Badges whose criteria are met by [stats] and that are not already in [unlockedIds].
     * Returns them in catalog order so unlock Snackbars arrive deterministically.
     */
    fun evaluate(stats: BadgeStats, unlockedIds: Set<String>): List<BadgeDefinition> =
        BadgesCatalog.all.filter { badge -> badge.id !in unlockedIds && badge.criteria(stats) }
}
