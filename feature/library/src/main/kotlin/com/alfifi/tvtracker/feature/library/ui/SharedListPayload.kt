package com.alfifi.tvtracker.feature.library.ui

import android.util.Base64
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharePayloadDecoding
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import org.json.JSONArray
import org.json.JSONObject

/** One row of a shared list as the link carries it: key plus what the card draws. */
internal data class SharedListRow(
    val key: String,
    val title: String,
    val poster: String?,
    val year: Int?,
)

/** A list someone shared, readable without importing it. */
internal data class SharedList(
    val name: String,
    val rows: List<SharedListRow>,
)

/**
 * Reads the list out of a `?data=` link so the screen can draw it straight away.
 *
 * This is deliberately read-only: nothing here touches Room. The link is untrusted input, and the
 * app shows it the way the web does — you look at the list, and only «حفظ في مكتبتي» writes it.
 * Rows are held to the same key grammar the importer enforces: a key that cannot name a known
 * work is dropped here instead of being drawn, counted and then silently not imported; a poster
 * that is not a TMDB path is dropped too, so opening a link never fetches from a sender's host.
 */
internal fun decodeSharedList(payload: String): SharedList? {
    // The reader guards itself: nothing this screen draws is worth decoding past the share ceiling.
    if (payload.length > SharePayloadLimits.MAX_CHARS) return null
    val encoded = payload.substringAfter("data=", payload).substringBefore('&').trim()
    val json = encoded.takeIf { it.isNotBlank() }
        ?.let { raw ->
            listOf(raw, SharePayloadDecoding.percentDecoded(raw)).firstNotNullOfOrNull { candidate ->
                runCatching { Base64.decode(candidate, Base64.DEFAULT).decodeToString() }.getOrNull()
            }
        }
        ?.let { text -> runCatching { JSONObject(text) }.getOrNull() }

    val rows = json?.optJSONArray("items").orEmpty().mapNotNull { element ->
        when (element) {
            is String -> element.takeIf { it.isNotBlank() }?.let { key ->
                SharedListRow(key = key, title = key.substringAfter(':'), poster = null, year = null)
            }

            is JSONObject -> element.optString("k").takeIf { it.isNotBlank() }?.let { key ->
                SharedListRow(
                    key = key,
                    title = element.optString("t").ifBlank { key.substringAfter(':') },
                    poster = sanitizedPoster(element.optString("p").takeIf { it.isNotBlank() }),
                    year = element.optInt("y", 0).takeIf { it > 0 },
                )
            }

            else -> null
        }
    }
    // One row per key, first wins: the same title twice would crash the lazy grid's key
    // contract — and a hostile payload is exactly the place duplicates come from.
    val validRows = rows.filter { parseListItemKey(it.key) != null }.distinctBy { it.key }
    return json
        ?.takeIf { validRows.isNotEmpty() }
        ?.let { SharedList(name = it.optString("name").ifBlank { "" }, rows = validRows) }
}

/**
 * The poster a shared row may draw from: a TMDB-relative path, or a TMDB CDN URL reduced to
 * its path. Anything else — another host, `content://`, `file://`, a data URI — becomes no
 * poster, because merely opening the link must never make the device talk to the sender.
 */
internal fun sanitizedPoster(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    return when {
        value.isEmpty() -> null
        value.startsWith("/") && !value.startsWith("//") && !value.contains("://") -> value
        value.startsWith(TMDB_CDN_PREFIX) -> value.removePrefix(TMDB_CDN_PREFIX)
            .substringAfter('/', "")
            .takeIf { it.isNotBlank() }
            ?.let { "/$it" }
        else -> null
    }
}

/**
 * The work a row points at, for opening its details page — built from the row's own title,
 * poster and year, never trusted as more than a snapshot: the details screen re-fetches
 * everything from TMDB. Season/episode rows open their series, as list items do everywhere;
 * person and character rows have no title page and return null (see [personId]).
 */
internal fun SharedListRow.toSummary(): MediaSummary? {
    val (mediaId, mediaType) = when (val ref = parseListItemKey(key)) {
        is ListItemRef.Movie -> ref.mediaId to "movie"
        is ListItemRef.Series -> ref.mediaId to "tv"
        is ListItemRef.Season -> ref.showId to "tv"
        is ListItemRef.Episode -> ref.showId to "tv"
        else -> return null
    }
    return MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = poster,
        backdropPath = null,
        overview = null,
        releaseDate = year?.toString(),
    )
}

/** The person a person/character row points at, or null for a work row. */
internal fun SharedListRow.personId(): Long? = when (val ref = parseListItemKey(key)) {
    is ListItemRef.Person -> ref.personId
    is ListItemRef.Character -> ref.personId
    else -> null
}

private fun JSONArray?.orEmpty(): List<Any> =
    if (this == null) emptyList() else (0 until length()).map { index -> opt(index) }

private const val TMDB_CDN_PREFIX = "https://image.tmdb.org/t/p/"
