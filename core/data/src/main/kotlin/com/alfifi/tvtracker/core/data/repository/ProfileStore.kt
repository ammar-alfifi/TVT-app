package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.UserProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.profileDataStore by preferencesDataStore("profile_prefs")

/**
 * Local profile header storage.
 *
 * The web keeps the same fields in `localStorage` (`cloud_username`, `profile_cover`,
 * `_profile.profileImage`); here they live in DataStore so they survive reinstalls of the DB and
 * are ready to be mirrored to the cloud in Stage 7 ([cloudUsername] is the hook for that).
 */
@Singleton
class ProfileStore @Inject constructor(@ApplicationContext context: Context) : ProfileHeaderStore {

    private val store = context.profileDataStore

    override val profile: Flow<UserProfile> = store.data.map { preferences ->
        UserProfile(
            name = preferences[NAME]?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_NAME,
            imageUrl = preferences[IMAGE_URL]?.takeIf { it.isNotBlank() },
            coverUrl = preferences[COVER_URL]?.takeIf { it.isNotBlank() },
        )
    }

    /** Non-null once a cloud account is linked (Stage 7); drives the `cloud_sync` badge. */
    override val cloudUsername: Flow<String?> = store.data.map { it[CLOUD_USERNAME] }

    override suspend fun setProfile(name: String, imageUrl: String?, coverUrl: String?) {
        store.edit { preferences ->
            preferences[NAME] = name.trim().ifEmpty { DEFAULT_PROFILE_NAME }
            if (imageUrl.isNullOrBlank()) {
                preferences.remove(IMAGE_URL)
            } else {
                preferences[IMAGE_URL] = imageUrl.trim()
            }
            if (coverUrl.isNullOrBlank()) {
                preferences.remove(COVER_URL)
            } else {
                preferences[COVER_URL] = coverUrl.trim()
            }
        }
    }

    private companion object {
        val NAME = stringPreferencesKey("profile_name")
        val IMAGE_URL = stringPreferencesKey("profile_image_url")
        val COVER_URL = stringPreferencesKey("profile_cover_url")
        val CLOUD_USERNAME = stringPreferencesKey("cloud_username")
    }
}
