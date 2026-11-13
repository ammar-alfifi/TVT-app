package com.alfifi.tvtracker.feature.library.ui

import android.util.Base64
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
 */
internal fun decodeSharedList(payload: String): SharedList? {
    val encoded = payload.substringAfter("data=", payload).substringBefore('&').trim()
    val json = encoded.takeIf { it.isNotBlank() }
        ?.let { raw ->
            listOf(raw, raw.percentDecoded()).firstNotNullOfOrNull { candidate ->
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
                    poster = element.optString("p").takeIf { it.isNotBlank() },
                    year = element.optInt("y", 0).takeIf { it > 0 },
                )
            }

            else -> null
        }
    }
    return json
        ?.takeIf { rows.isNotEmpty() }
        ?.let { SharedList(name = it.optString("name").ifBlank { "" }, rows = rows) }
}

private fun JSONArray?.orEmpty(): List<Any> =
    if (this == null) emptyList() else (0 until length()).map { index -> opt(index) }

/** `%2B`/`%2F`/`%3D` are the three characters base64 needs back before decoding. */
private fun String.percentDecoded(): String = this
    .replace("%2B", "+")
    .replace("%2F", "/")
    .replace("%3D", "=")
    .replace("%2b", "+")
    .replace("%2f", "/")
    .replace("%3d", "=")
