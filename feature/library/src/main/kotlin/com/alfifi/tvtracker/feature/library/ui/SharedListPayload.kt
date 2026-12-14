@file:Suppress("MatchingDeclarationName") // payload file, named for what it reads, not its one model.

package com.alfifi.tvtracker.feature.library.ui

import com.alfifi.tvtracker.core.domain.model.SharePayloadDecoding
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import org.json.JSONArray
import org.json.JSONObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Both base64 alphabets with optional padding — the snapshot codec's leniency, shared. */
@OptIn(ExperimentalEncodingApi::class)
private val LIST_LINK_DECODERS = listOf(
    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL),
    Base64.Default.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL),
)

/** Decodes one base64 candidate in either alphabet, padding optional, or null. */
@OptIn(ExperimentalEncodingApi::class)
private fun decodeListLink(candidate: String): String? =
    LIST_LINK_DECODERS.firstNotNullOfOrNull { decoder ->
        runCatching { decoder.decode(candidate).decodeToString() }.getOrNull()
    }

/** A list someone shared, readable without importing it. */
internal data class SharedList(
    val name: String,
    val rows: List<SharedContentItem>,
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
            listOf(raw, SharePayloadDecoding.percentDecoded(raw))
                .firstNotNullOfOrNull { candidate -> decodeListLink(candidate) }
        }
        ?.let { text -> runCatching { JSONObject(text) }.getOrNull() }

    val rows = json?.optJSONArray("items").orEmpty().mapNotNull { element ->
        when (element) {
            is String -> element.takeIf { it.isNotBlank() }?.let { key ->
                SharedContentItem(key = key, title = key.substringAfter(':'), posterPath = null, year = null)
            }

            is JSONObject -> element.optString("k").takeIf { it.isNotBlank() }?.let { key ->
                SharedContentItem(
                    key = key,
                    title = element.optString("t").ifBlank { key.substringAfter(':') },
                    posterPath = sanitizedPoster(element.optString("p").takeIf { it.isNotBlank() }),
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

private fun JSONArray?.orEmpty(): List<Any> =
    if (this == null) emptyList() else (0 until length()).map { index -> opt(index) }

private const val TMDB_CDN_PREFIX = "https://image.tmdb.org/t/p/"
