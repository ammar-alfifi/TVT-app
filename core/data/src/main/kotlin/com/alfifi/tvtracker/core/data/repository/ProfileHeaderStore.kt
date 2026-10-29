package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * Persistence seam for the profile header, so [ProfileRepositoryImpl] can be unit-tested without a
 * DataStore instance (the production implementation is [ProfileStore]).
 */
interface ProfileHeaderStore {

    val profile: Flow<UserProfile>

    /** Non-null once a cloud account is linked (Stage 7). */
    val cloudUsername: Flow<String?>

    suspend fun setProfile(imageUrl: String?)

    /** Applies the web avatar from a restored document; the account name is the session name. */
    suspend fun syncCloud(imageUrl: String?)
}
