package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import kotlinx.coroutines.flow.Flow

/**
 * Profile + achievements surface: the local artwork, the live counters and the badge ledger. The
 * display name is the cloud session's username, not a second editable field. Every stream is a
 * Room (or DataStore) flow, so a write anywhere in the app is reflected immediately — which is
 * also what makes badge evaluation "check on every write".
 */
@Suppress("TooManyFunctions") // one cohesive profile surface: streams, badges and sharing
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

    /**
     * Prepares the share link for [scope]: the live cloud link for a signed-in account, or the
     * dated self-contained snapshot card when signed out or the upload fails. The result names
     * which form it is, so the caller never presents a snapshot as the live profile.
     */
    suspend fun prepareShare(name: String, scope: ProfileShareScope): PreparedProfileShare

    /** Live cloud tokens by scope, so the share sheet can offer rotation and revocation. */
    suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>>

    /** Replaces the cloud token for [scope]; links handed out before stop working. */
    suspend fun rotateProfileShare(scope: ProfileShareScope): CloudResult<String>

    /** Invalidates the cloud token for [scope]; the handed-out link opens nothing afterwards. */
    suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit>

    /** Decodes the `data` parameter of a share link, or `null` when it is malformed. */
    fun decodeShareLink(data: String): ProfileShare?

    /**
     * The read-only cloud profile behind a `?cloudProfile=…&token=…` link: counters and list
     * names its token allows, or the typed failure when the token is unknown or revoked.
     */
    suspend fun fetchSharedCloudProfile(username: String, token: String): CloudResult<SharedCloudProfile>

    /**
     * Copies the one list named [listName] behind a live share link into the local library —
     * the only way lists enter the app now. The document is re-fetched and cut to that list
     * before the import engine applies it; `null` when the link reveals no such list.
     */
    suspend fun importSharedCloudList(
        username: String,
        token: String,
        listName: String,
        listId: String? = null,
    ): WebImportReport?
}
