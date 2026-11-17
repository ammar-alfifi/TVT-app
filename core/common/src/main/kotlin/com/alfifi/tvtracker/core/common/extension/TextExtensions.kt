package com.alfifi.tvtracker.core.common.extension

/**
 * The first Unicode code point, used as the initial on avatars and fallback covers.
 *
 * `take(1)` cuts a surrogate pair in half: a list named «🎬 أفلام» got a broken square instead of
 * the emoji. `codePointAt` sees the pair as one code point and `charCount` keeps both UTF-16 units.
 * An empty name still gets the same «?» placeholder as before.
 */
fun String.firstCodePointOrPlaceholder(): String {
    if (isEmpty()) return "?"
    val codePoint = codePointAt(0)
    return substring(0, Character.charCount(codePoint))
}
