package com.alfifi.tvtracker.core.notifications.text

/**
 * A value that tracks the state it was built from: [get] returns the cached value while [keyOf]
 * answers the same thing, and rebuilds as soon as that answer moves.
 *
 * This exists because notification copy used to be built once and kept forever. The text's context
 * and date formatter were constructor fields, so the language (and the time zone) the process first
 * saw was the one it kept for its whole life. A process outlives an in-app language switch —
 * `AppCompatDelegate.setApplicationLocales` recreates the activity, not the process — so every
 * notification generated after a switch, and every line the inbox stored, stayed in the previous
 * language. Building per call would fix that too, but one scan writes dozens of rows and the
 * formatter is not free; keying on the language tag and the zone keeps that work to a change.
 */
internal class KeyedSnapshot<T>(
    private val keyOf: () -> Any,
    private val create: () -> T,
) {

    private var key: Any? = null
    private var value: T? = null

    @Synchronized
    fun get(): T {
        val current = keyOf()
        val cached = value
        if (cached != null && key == current) return cached
        return create().also { built ->
            key = current
            value = built
        }
    }
}
