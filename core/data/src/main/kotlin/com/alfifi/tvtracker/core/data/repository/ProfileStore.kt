package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.data.webimport.WebImageStore
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.PreparedProfileImage
import com.alfifi.tvtracker.core.domain.model.UserProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.profileDataStore by preferencesDataStore("profile_prefs")

/**
 * Local profile artwork storage.
 *
 * The account name is the cloud session's username, so it is never duplicated here. The web's
 * `profile_cover` remains a web-only field in the raw backup payload.
 */
@Singleton
class ProfileStore @Inject constructor(
    @ApplicationContext context: Context,
    private val imageStore: WebImageStore,
) : ProfileHeaderStore {

    private val store = context.profileDataStore

    // Resilient like every other long-lived store: one corrupt read must not kill the
    // collectors that feed the profile screens for the rest of the process.
    override val profile: Flow<UserProfile> = store.data
        .map { preferences ->
            UserProfile(
                displayName = preferences[DISPLAY_NAME]?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_PROFILE_NAME,
                imageUrl = preferences[IMAGE_URL]?.takeIf { it.isNotBlank() },
            )
        }
        .retryWithDefault(UserProfile())

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    override suspend fun setProfile(imageUrl: String?) {
        val raw = imageUrl?.trim().orEmpty()
        val image = when {
            raw.isEmpty() -> null
            raw.startsWith("https://") -> localHeaderImage(raw)
            else -> raw
        }
        store.edit { preferences ->
            if (image.isNullOrBlank()) {
                preferences.remove(IMAGE_URL)
            } else {
                preferences[IMAGE_URL] = image
            }
        }
    }

    override suspend fun setDisplayName(displayName: String) {
        val name = displayName.trim()
        store.edit { preferences ->
            if (name.isEmpty()) {
                preferences.remove(DISPLAY_NAME)
            } else {
                preferences[DISPLAY_NAME] = name
            }
        }
    }

    override suspend fun prepareProfileImage(source: String?): PreparedProfileImage? =
        source?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { imageStore.storePortable(it) }
            ?.let { stored ->
                val local = stored.localUri
                val cloud = stored.dataUri
                if (local != null && cloud != null) {
                    PreparedProfileImage(localImage = local, cloudImage = cloud)
                } else {
                    null
                }
            }

    override suspend fun syncCloud(imageUrl: String?) {
        val image = imageUrl?.takeIf { it.isNotBlank() }?.let { localHeaderImage(it) }
        store.edit { preferences ->
            if (image == null) preferences.remove(IMAGE_URL) else preferences[IMAGE_URL] = image
        }
    }

    /**
     * The web stores avatars as ImgBB URLs or `data:` URIs. A data URI is not something Coil can
     * fetch, so it becomes a real file; a remote URL is cached the same way, with the original
     * address kept as the fallback when the download fails.
     */
    private suspend fun localHeaderImage(source: String): String =
        imageStore.store(source)?.localUri ?: source.trim()

    private companion object {
        val IMAGE_URL = stringPreferencesKey("profile_image_url")
        val DISPLAY_NAME = stringPreferencesKey("profile_display_name")
    }
}
