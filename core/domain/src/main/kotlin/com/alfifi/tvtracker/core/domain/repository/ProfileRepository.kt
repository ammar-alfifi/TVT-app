package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.PreparedProfileImage
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import kotlinx.coroutines.flow.Flow

/**
 * Profile surface: the local identity, counters and taste dashboard. The display name is a
 * local editable profile field, never the Google account name or email. Every stream is a Room
 * (or DataStore) flow, so a write anywhere in the app is reflected immediately.
 */
@Suppress("TooManyFunctions") // one cohesive profile surface: streams, dashboard and sharing
interface ProfileRepository {

    /** Local identity of the current user: editable display name and artwork. */
    fun observeProfile(): Flow<UserProfile>

    /** The profile header counters. */
    fun observeStats(): Flow<ProfileStats>

    /** The depth dashboard: hours, taste, streaks, summaries and highlights. */
    fun observeDashboard(): Flow<ProfileDashboard>

    suspend fun updateProfile(imageUrl: String?)

    /**
     * Materializes a remote (`https`) avatar: downloads it once into app storage and returns
     * the local file plus the portable `data:` value used by backups and public shares, or
     * `null` when the link cannot be fetched as a valid bounded image. Non-remote values are
     * passed through unchanged by callers that already have a local/data URI.
     */
    suspend fun prepareProfileImage(source: String?): PreparedProfileImage?

    /** Updates the local display name shown on the profile, backups and public snapshots. */
    suspend fun updateDisplayName(displayName: String)

    /**
     * Prepares the share link for [scope]: the live cloud share-file link for a configured
     * account, or the dated self-contained snapshot card when signed out or the upload fails.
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
     * The read-only cloud profile behind a `?file=…&token=…` share link: counters and list
     * names its token allows, or the typed failure when the link is revoked or expired.
     */
    suspend fun fetchSharedCloudProfile(fileId: String, token: String): CloudResult<SharedCloudProfile>

    /**
     * Copies the one list named [listName] behind a live share link into the local library.
     * The snapshot is re-fetched and cut to that list before the import engine applies it.
     */
    suspend fun importSharedCloudList(
        fileId: String,
        token: String,
        listName: String,
        listId: String? = null,
    ): WebImportReport?
}
