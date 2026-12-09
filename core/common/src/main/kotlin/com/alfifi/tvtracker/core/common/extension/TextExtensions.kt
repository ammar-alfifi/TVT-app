package com.alfifi.tvtracker.core.common.extension

import java.text.BreakIterator
import java.util.Locale

/**
 * The first grapheme, used as the initial on avatars and fallback covers.
 *
 * `take(1)` cuts a surrogate pair in half: a list named «🎬 أفلام» got a broken square instead of
 * the emoji. `codePointAt` sees the pair as one code point and `charCount` keeps both UTF-16 units.
 * Leading whitespace (a pasted/imported name) is skipped, and a blank or empty name still gets the
 * same «?» placeholder as before.
 */
fun String.firstCodePointOrPlaceholder(): String {
    val trimmed = trimStart()
    if (trimmed.isEmpty()) return "?"
    val boundary = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(trimmed) }
    val end = boundary.next()
    val first = if (end > 0) trimmed.substring(0, end) else trimmed.substring(0, 1)
    return if (first.isBlank()) "?" else first
}
