package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLConnection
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
            if (name.startsWith(PREFIX) && value is String && value.isNotBlank()) {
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
            val key = preferencesKey(mediaType, mediaId)
            previous = preferences[key]
            // The empty string is a tombstone: the UI hides it, while the upload path can tell the
            // web to drop a poster that is no longer set here.
            preferences[key] = ""
        }
        return previous
    }

    override suspend fun cloudSources(): Map<String, String> = withContext(Dispatchers.IO) {
        store.data.first().asMap().mapNotNull { (key, value) ->
            val name = key.name
            if (!name.startsWith(PREFIX) || value !is String) return@mapNotNull null
            webValue(value)?.let { name.removePrefix(PREFIX) to it }
        }.toMap()
    }

    /** Local picked artwork is not addressable by the web; send the bytes as a data URI. */
    @Suppress("ReturnCount") // each guard is an unsupported or unreadable source.
    private fun webValue(value: String): String? {
        if (value.isBlank()) return ""
        if (!value.startsWith("file://")) return value
        val path = Uri.parse(value).path ?: return null
        val file = File(path)
        if (!file.isFile || file.length() > MAX_WEB_BYTES) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val mime = URLConnection.guessContentTypeFromName(file.name) ?: "image/jpeg"
        return "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun preferencesKey(mediaType: String, mediaId: Long) =
        stringPreferencesKey(PREFIX + customPosterKey(mediaType, mediaId))

    private companion object {
        const val PREFIX = "poster_"
        const val MAX_WEB_BYTES = 2L * 1024 * 1024
    }
}
