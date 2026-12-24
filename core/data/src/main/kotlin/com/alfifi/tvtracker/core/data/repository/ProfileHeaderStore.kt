package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * Persistence seam for the profile header, so [ProfileRepositoryImpl] can be unit-tested without a
 * DataStore instance (the production implementation is [ProfileStore]).
 */
interface ProfileHeaderStore {

    val profile: Flow<UserProfile>

    /** Drops the header image; part of the full local wipe. Default: nothing to drop. */
    suspend fun clear() = Unit

    suspend fun setProfile(imageUrl: String?)

    /** Updates the local editable display name used on the profile, backups and public snapshots. */
    suspend fun setDisplayName(displayName: String) = Unit

    /** Applies the restored avatar; the account label never enters the public profile. */
    suspend fun syncCloud(imageUrl: String?)
}
