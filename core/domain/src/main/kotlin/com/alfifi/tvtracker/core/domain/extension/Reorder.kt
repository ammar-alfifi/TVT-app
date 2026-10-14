package com.alfifi.tvtracker.core.domain.extension

/**
 * Returns a copy of the list with the element at [from] moved to [to]; indices are clamped so a
 * drag that overshoots the edges still lands somewhere sensible.
 */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    val target = to.coerceIn(0, lastIndex)
    if (from !in indices || from == target) return this
    return toMutableList().apply { add(target, removeAt(from)) }
}
