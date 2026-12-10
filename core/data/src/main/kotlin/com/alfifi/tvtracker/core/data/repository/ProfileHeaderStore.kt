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

    /** Applies the web avatar from a restored document; the account name is the session name. */
    suspend fun syncCloud(imageUrl: String?)
}
