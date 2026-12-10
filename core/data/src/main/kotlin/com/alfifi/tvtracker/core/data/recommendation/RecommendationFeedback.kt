package com.alfifi.tvtracker.core.data.recommendation

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.domain.model.libraryKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The titles the user removed from «مختار لك», kept per device.
 *
 * DataStore rather than Room on purpose: this is a delivery decision like the folded
 * continue-watching rail, and a backup restore must not carry it to another device. Keys use
 * [libraryKey] so a hidden title is the same identity everywhere in the app.
 */
interface RecommendationFeedback {

    /** Hidden titles as `movie:123` / `tv:45` keys. */
    val hidden: Flow<Set<String>>

    /** Drops every hidden title; part of the full local wipe. Default: nothing to drop. */
    suspend fun clear() = Unit

    suspend fun hide(mediaType: String, mediaId: Long)

    suspend fun restore(mediaType: String, mediaId: Long)
}

private val Context.recommendationFeedbackDataStore by
    preferencesDataStore("recommendation_feedback")

@Singleton
class DataStoreRecommendationFeedback @Inject constructor(
    @ApplicationContext private val context: Context,
) : RecommendationFeedback {

    override val hidden: Flow<Set<String>> = context.recommendationFeedbackDataStore.data
        .map { prefs -> decodeHidden(prefs[Keys.HIDDEN]) }
        .retryWithDefault(emptySet())

    override suspend fun clear() {
        context.recommendationFeedbackDataStore.edit { it.clear() }
    }

    override suspend fun hide(mediaType: String, mediaId: Long) {
        val key = libraryKey(mediaType, mediaId)
        context.recommendationFeedbackDataStore.edit { prefs ->
            prefs[Keys.HIDDEN] = encodeHidden(decodeHidden(prefs[Keys.HIDDEN]) + key)
        }
    }

    override suspend fun restore(mediaType: String, mediaId: Long) {
        val key = libraryKey(mediaType, mediaId)
        context.recommendationFeedbackDataStore.edit { prefs ->
            val next = decodeHidden(prefs[Keys.HIDDEN]) - key
            if (next.isEmpty()) {
                prefs.remove(Keys.HIDDEN)
            } else {
                prefs[Keys.HIDDEN] = encodeHidden(next)
            }
        }
    }
}

private object Keys {
    val HIDDEN = stringPreferencesKey("recommendation_hidden")
}

/** Comma-separated keys, sorted, so the stored payload is stable and diffable. */
internal fun encodeHidden(keys: Set<String>): String = keys.sorted().joinToString(SEPARATOR)

/** Restores the hidden set; a malformed key is dropped instead of failing the whole row. */
internal fun decodeHidden(raw: String?): Set<String> = raw.orEmpty()
    .split(SEPARATOR)
    .mapNotNull(::decodeKey)
    .toSet()

/** One stored key, or null when the pair is not a usable `type:id`. */
private fun decodeKey(entry: String): String? {
    val parts = entry.split(KEY_TYPE_SEPARATOR, limit = 2)
    val mediaType = parts.getOrNull(0)?.takeIf { it.isNotBlank() }
    val mediaId = parts.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 }
    val usable = parts.size == 2 && mediaType != null && mediaId != null
    return if (usable) libraryKey(mediaType, mediaId) else null
}

private const val SEPARATOR = ","
private const val KEY_TYPE_SEPARATOR = ":"
