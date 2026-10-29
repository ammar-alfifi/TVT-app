package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * Profile + achievements surface: the local artwork, the live counters and the badge ledger. The
 * display name is the cloud session's username, not a second editable field. Every stream is a
 * Room (or DataStore) flow, so a write anywhere in the app is reflected immediately — which is
 * also what makes badge evaluation "check on every write".
 */
interface ProfileRepository {

    /** Local artwork of the current user; the account name comes from the session. */
    fun observeProfile(): Flow<UserProfile>

    /** The profile header counters. */
    fun observeStats(): Flow<ProfileStats>

    /** The raw stats snapshot the badge criteria are evaluated against. */
    fun observeBadgeStats(): Flow<BadgeStats>

    /** Unlocked badges, newest first. */
    fun observeBadges(): Flow<List<UnlockedBadge>>

    /** The depth dashboard: hours, taste, streaks, summaries and highlights (MODIFICATIONS §6). */
    fun observeDashboard(): Flow<ProfileDashboard>

    /**
     * Evaluates the catalog against the current stats, persists anything newly earned and returns
     * those badges (in catalog order) so the caller can announce them.
     */
    suspend fun checkBadges(): List<BadgeDefinition>

    suspend fun updateProfile(imageUrl: String?)

    /** A self-contained share link (`https://shownow.pages.dev/profile?data=…`) carrying [name]. */
    suspend fun shareLink(name: String): String

    /** Decodes the `data` parameter of a share link, or `null` when it is malformed. */
    fun decodeShareLink(data: String): ProfileShare?
}
