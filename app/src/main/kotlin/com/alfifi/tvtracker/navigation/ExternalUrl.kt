package com.alfifi.tvtracker.navigation

/**
 * Whether [raw] may be handed to a Custom Tab / browser.
 *
 * Only `http`/`https` links with a `://` and a non-empty host open externally; every other
 * scheme (or a relative, scheme-less string) is refused so a provider-supplied link can never
 * reach `intent:`, `file:`, `content:` or similar handlers. Host, port and userinfo beyond
 * non-emptiness are left to the browser — this gate is about schemes only.
 */
internal fun isOpenableExternalUrl(raw: String): Boolean {
    val url = raw.trim()
    val separator = url.indexOf(':')
    val scheme = if (separator > 0) url.substring(0, separator) else ""
    val afterScheme = if (separator >= 0) url.substring(separator + 1) else ""
    val host = afterScheme.removePrefix("//")
        .takeWhile { it != '/' && it != '?' && it != '#' }
    return separator > 0 &&
        (scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)) &&
        afterScheme.startsWith("//") &&
        host.isNotEmpty()
}
