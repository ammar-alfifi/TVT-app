package com.alfifi.tvtracker.core.domain.format

import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import java.util.Locale

/**
 * Renders a custom list for the share sheet. Two shapes are offered, mirroring the web export:
 * machine-readable JSON (re-importable, using the same item keys) and a plain-text reading list.
 */
fun CustomListExport.toJson(): String = buildString {
    append("{\n")
    append("  \"name\": ").append(quote(listName)).append(",\n")
    append("  \"description\": ").append(description?.let(::quote) ?: "null").append(",\n")
    append("  \"exportedAt\": ").append(exportedAt).append(",\n")
    append("  \"count\": ").append(items.size).append(",\n")
    append("  \"items\": [")
    if (items.isNotEmpty()) {
        append('\n')
        items.forEachIndexed { index, item ->
            append("    ").append(item.toJsonObject())
            if (index != items.lastIndex) append(',')
            append('\n')
        }
        append("  ")
    }
    append("]\n}\n")
}

/** Plain-text reading list: one numbered title per line, with its TMDB link when available. */
fun CustomListExport.toPlainText(): String = buildString {
    append(listName).append('\n')
    description?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
    append("— ").append(items.size).append(" عنصر\n\n")
    items.forEachIndexed { index, item ->
        append(index + 1).append(". ").append(item.title)
        item.tmdbUrl()?.let { append(" — ").append(it) }
        append('\n')
    }
}

private fun ListItem.toJsonObject(): String = buildString {
    append('{')
    append("\"key\": ").append(quote(itemKey)).append(", ")
    append("\"type\": ").append(quote(itemType.raw)).append(", ")
    append("\"title\": ").append(quote(title)).append(", ")
    append("\"imagePath\": ").append(effectiveImagePath?.let(::quote) ?: "null")
    append('}')
}

private fun ListItem.tmdbUrl(): String? = when (val ref = parseListItemKey(itemKey)) {
    is ListItemRef.Movie -> "https://www.themoviedb.org/movie/${ref.mediaId}"
    is ListItemRef.Series -> "https://www.themoviedb.org/tv/${ref.mediaId}"
    is ListItemRef.Season -> "https://www.themoviedb.org/tv/${ref.showId}/season/${ref.seasonNumber}"
    is ListItemRef.Episode ->
        "https://www.themoviedb.org/tv/${ref.showId}/season/${ref.seasonNumber}/episode/${ref.episodeNumber}"
    is ListItemRef.Person -> "https://www.themoviedb.org/person/${ref.personId}"
    is ListItemRef.Character -> "https://www.themoviedb.org/person/${ref.personId}"
    null -> null
}

/** Minimal JSON string literal escaper (the payload is a handful of known fields). */
private fun quote(value: String): String = buildString {
    append('"')
    value.forEach { char ->
        when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (char < ' ') append(unicodeEscape(char)) else append(char)
        }
    }
    append('"')
}

private fun unicodeEscape(char: Char): String =
    String.format(Locale.US, "\\u%04x", char.code)
