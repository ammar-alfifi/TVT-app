package com.alfifi.tvtracker.core.domain.format

import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import java.util.Locale

/**
 * Renders a custom list for the share sheet. Two shapes are offered, mirroring the web export:
 * machine-readable JSON (re-importable) and a plain-text reading list with TMDB links.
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

/** Plain-text reading list: one numbered title per line, with its TMDB link. */
fun CustomListExport.toPlainText(): String = buildString {
    append(listName).append('\n')
    description?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
    append("— ").append(items.size).append(" عنصر\n\n")
    items.forEachIndexed { index, item ->
        append(index + 1).append(". ").append(item.title)
        append(" — ").append(item.tmdbUrl()).append('\n')
    }
}

private fun LibraryItem.toJsonObject(): String = buildString {
    append('{')
    append("\"type\": ").append(quote(mediaType)).append(", ")
    append("\"id\": ").append(mediaId).append(", ")
    append("\"title\": ").append(quote(title)).append(", ")
    append("\"posterPath\": ").append(posterPath?.let(::quote) ?: "null")
    append('}')
}

private fun LibraryItem.tmdbUrl(): String {
    val kind = if (mediaType == "tv") "tv" else "movie"
    return "https://www.themoviedb.org/$kind/$mediaId"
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
