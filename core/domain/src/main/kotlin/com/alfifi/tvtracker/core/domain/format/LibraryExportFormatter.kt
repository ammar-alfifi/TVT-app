package com.alfifi.tvtracker.core.domain.format

import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.ListItem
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
    // Only a snapshot export writes the flag, so a stored list's file stays byte-identical.
    if (isSnapshot) append("  \"snapshot\": true,\n")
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

/**
 * Plain-text reading list: one numbered title per line; no external site links are appended.
 *
 * [itemsLabel] is the already-localized count line («3 عناصر» / «3 items»): the domain has no
 * resources, and the English UI must not receive Arabic (BUG-03).
 */
fun CustomListExport.toPlainText(
    itemsLabel: String,
    /** The localized «snapshot at export time» line; only a smart list passes one. */
    snapshotLabel: String? = null,
    /** The localized «the list is longer; this is the first N» line, from the UI's own strings. */
    truncatedLabel: String? = null,
): String = buildString {
    append(listName).append('\n')
    description?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
    append("— ").append(itemsLabel).append('\n')
    snapshotLabel?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
    truncatedLabel?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
    append('\n')
    items.forEachIndexed { index, item ->
        append(index + 1).append(". ").append(item.title).append('\n')
    }
}

/**
 * One item, with the state the list holds for it.
 *
 * The five state fields are what make the file a copy of the list rather than a list of ids: without
 * them an export → import cycle came back with every rating, like, review and watched date gone,
 * and the dialog offers this file as the re-importable one ("ملف البيانات"). They are written on
 * every item — `null`/`false` included — so a reader never has to guess what a missing key meant.
 */
private fun ListItem.toJsonObject(): String = buildString {
    append('{')
    append("\"key\": ").append(quote(itemKey)).append(", ")
    append("\"type\": ").append(quote(itemType.raw)).append(", ")
    append("\"title\": ").append(quote(title)).append(", ")
    append("\"imagePath\": ").append(effectiveImagePath?.let(::quote) ?: "null").append(", ")
    append("\"rating\": ").append(personalRating?.takeIf { it.isFinite() }?.toString() ?: "null").append(", ")
    append("\"liked\": ").append(isLiked).append(", ")
    append("\"review\": ").append(review?.takeIf(String::isNotBlank)?.let(::quote) ?: "null")
    append(", ")
    append("\"watchedDate\": ").append(watchedDate?.toString() ?: "null").append(", ")
    append("\"reviewed\": ").append(reviewed)
    append('}')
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
