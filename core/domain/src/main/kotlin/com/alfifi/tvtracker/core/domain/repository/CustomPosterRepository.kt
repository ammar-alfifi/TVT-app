package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.customPosterKey
import kotlinx.coroutines.flow.Flow

/**
 * The user's own artwork for a title, keyed by media type + id.
 *
 * A value is a complete image URL (the app copies picked files into its own storage first), so the
 * same override can be drawn by every poster surface without knowing where it came from.
 */
interface CustomPosterRepository {

    /** All overrides, keyed by [customPosterKey]; emits again after every write. */
    val overrides: Flow<Map<String, String>>

    /** Stores [url] and returns the previous value, if any, so the caller can delete its file. */
    suspend fun setPoster(mediaType: String, mediaId: Long, url: String): String?

    /** Removes the override and returns the value it replaced. */
    suspend fun clearPoster(mediaType: String, mediaId: Long): String?

    /**
     * The overrides in a web upload's shape. Local `file://` artwork becomes a `data:` URI; a
     * cleared key is returned as an empty string so the web can drop its stored poster too.
     */
    suspend fun cloudSources(): Map<String, String>
}
