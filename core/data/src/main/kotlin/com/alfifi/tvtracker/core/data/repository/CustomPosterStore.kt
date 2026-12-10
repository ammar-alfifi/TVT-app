package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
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

    /** The only directories the app itself writes artwork into; a `file://` value outside them is
     * not ours, so it must never be read or published. */
    private val ownImageDirectories = listOf(
        File(appContext.filesDir, CUSTOM_POSTERS_DIRECTORY),
        File(appContext.filesDir, LIST_IMAGES_DIRECTORY),
    )

    // Resilient like the other long-lived stores: this flow feeds the cloud scheduler, and
    // one corrupt read must not stop it (and with it poster backups) for the process's life.
    override val overrides: Flow<Map<String, String>> = store.data.map { preferences ->
        preferences.asMap().mapNotNull { (key, value) ->
            val name = key.name
            if (name.startsWith(PREFIX) && value is String && value.isNotBlank()) {
                name.removePrefix(PREFIX) to value
            } else {
                null
            }
        }.toMap()
    }.retryWithDefault(emptyMap())

    /** Drops every override and tombstone; part of the full local wipe. */
    suspend fun clear() {
        store.edit { it.clear() }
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
        // An imported backup controls this value verbatim, so an unchecked path would let it read
        // (and upload) any private file of the app — the session store included.
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return null
        if (!ownImageDirectories.any { canonical.isInside(it) }) return null
        if (!canonical.isFile || canonical.length() > MAX_WEB_BYTES) return null
        val bytes = runCatching { canonical.readBytes() }.getOrNull() ?: return null
        val mime = URLConnection.guessContentTypeFromName(canonical.name) ?: "image/jpeg"
        return "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun File.isInside(directory: File): Boolean {
        val root = runCatching { directory.canonicalFile }.getOrNull() ?: return false
        return canonicalPath.startsWith(root.canonicalPath + File.separator)
    }

    private fun preferencesKey(mediaType: String, mediaId: Long) =
        stringPreferencesKey(PREFIX + customPosterKey(mediaType, mediaId))

    private companion object {
        const val PREFIX = "poster_"
        const val MAX_WEB_BYTES = 2L * 1024 * 1024

        /** Mirrors `MediaPosterFiles`'s directory — a picked poster's copied bytes. */
        const val CUSTOM_POSTERS_DIRECTORY = "custom-posters"

        /** Mirrors `WebImageStore`'s directory — an imported list's images. */
        const val LIST_IMAGES_DIRECTORY = "list_images"
    }
}
