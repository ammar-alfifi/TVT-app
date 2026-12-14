package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile

/**
 * Everything the account tab renders. The screen is identity-first: the header answers *who* the
 * user is, the dashboard answers *what their taste looks like* — the library owns the content
 * itself, so no media grid is streamed here.
 */
data class ProfileUiState(
    val profile: UserProfile = UserProfile(),
    val stats: ProfileStats = ProfileStats(),
    val badges: List<UnlockedBadge> = emptyList(),
    val dashboard: ProfileDashboard = ProfileDashboard(),
    /** True once the dashboard flow has emitted — keeps "no taste yet" from flashing on cold start. */
    val dashboardLoaded: Boolean = false,
    /** The linked Telegram account, or null when the user keeps everything on the device. */
    val cloudUsername: String? = null,
    /** Portable avatar source used by the cloud document; the local profile keeps its file URI. */
    val cloudProfileImage: String? = null,
    /** Set when a profile stream fails, so the screen shows a failure instead of a skeleton or zeroes. */
    val failed: Boolean = false,
    /**
     * True once any stream has emitted. A failure after this point keeps the loaded tab behind a
     * banner; the full-screen failed state is only for a failure with nothing loaded yet.
     */
    val hasLoadedData: Boolean = false,
    /** Avatar write in flight; the editor stays open and disables duplicate saves. */
    val profileSaving: Boolean = false,
    /** The local avatar write failed; the cloud value must not be overwritten. */
    val profileSaveFailed: Boolean = false,
    /** Local save succeeded but the immediate cloud upload did not. */
    val profileCloudSyncFailed: Boolean = false,
    /** Incremented after each successful local save so the route can close and acknowledge it. */
    val profileSaveCompleted: Int = 0,
) {

    /** One name only: the account username, or the guest fallback before signing in. */
    val displayName: String
        get() = cloudUsername?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_NAME

    /**
     * The badge numbers, computed once per state.
     *
     * These were getters: every read of `points` rebuilt a map of the unlocked ids, `level` asked
     * for `points` again, and the achievements screen built another map per badge. A compose pass
     * over the profile card therefore did the same work several times for an answer that had not
     * changed since the badges did.
     */
    val points: Int by lazy(LazyThreadSafetyMode.NONE) {
        BadgesCatalog.pointsOf(badges.map { it.badgeId })
    }

    val level: ProfileLevel by lazy(LazyThreadSafetyMode.NONE) { BadgeLevels.levelFor(points) }

    /**
     * The unlocks this catalog can score, once each. Rows a future catalog added (or a list
     * that somehow repeats one) fed [points] zero but used to inflate this count — and with it
     * the achievements progress — past the catalog total.
     */
    val unlockedIds: Set<String> by lazy(LazyThreadSafetyMode.NONE) {
        BadgesCatalog.knownIdsOf(badges.map { it.badgeId })
    }

    val unlockedCount: Int get() = unlockedIds.size

    val badgeTotal: Int get() = BadgesCatalog.all.size

    /** Newest unlocks first — the achievements card highlights these. */
    val recentBadges: List<UnlockedBadge> by lazy(LazyThreadSafetyMode.NONE) {
        badges.sortedByDescending { it.unlockedAt }.take(RECENT_BADGE_COUNT)
    }
}

/** Enough to fill one glanceable row without turning the card into a second badge screen. */
private const val RECENT_BADGE_COUNT = 4
