package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.customPostersDataStore by preferencesDataStore("custom_posters")

/** Poster overrides live in DataStore, next to the other app preferences, not in the media DB. */
@Singleton
class CustomPosterStore @Inject constructor(
    @ApplicationContext appContext: Context,
) : CustomPosterRepository {

    private val store = appContext.customPostersDataStore

    override val overrides: Flow<Map<String, String>> = store.data.map { preferences ->
        preferences.asMap().mapNotNull { (key, value) ->
            val name = key.name
            if (name.startsWith(PREFIX) && value is String) {
                name.removePrefix(PREFIX) to value
            } else {
                null
            }
        }.toMap()
    }

    override suspend fun setPoster(mediaType: String, mediaId: Long, url: String): String? {
        var previous: String? = null
        store.edit { preferences ->
            val key = preferencesKey(mediaType, mediaId)
            previous = preferences[key]
            preferences[key] = url
        }
        return previous
    }

    override suspend fun clearPoster(mediaType: String, mediaId: Long): String? {
        var previous: String? = null
        store.edit { preferences ->
            previous = preferences.remove(preferencesKey(mediaType, mediaId))
        }
        return previous
    }

    private fun preferencesKey(mediaType: String, mediaId: Long) =
        stringPreferencesKey(PREFIX + customPosterKey(mediaType, mediaId))

    private companion object {
        const val PREFIX = "poster_"
    }
}
