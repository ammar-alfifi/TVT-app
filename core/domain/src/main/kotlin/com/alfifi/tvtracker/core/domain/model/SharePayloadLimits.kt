package com.alfifi.tvtracker.core.domain.model

/**
 * The ceiling on a `?data=` share payload, in characters.
 *
 * A shared list or profile is entirely inside the URL, so the size of that URL is the size of the
 * work the app does on a link it did not write. Two layers enforce this ceiling — the deep-link
 * router (before the URI is parsed) and the importer (before the base64 is decoded) — and they
 * must agree: a router that admits a link the importer refuses is a dead end for the user, and an
 * importer that admits more than the router is a hole. The constant lives here, in the module both
 * of them depend on, so there is one number.
 *
 * Generous for a shared list with posters: the app's own links stay under ~2 KB.
 */
object SharePayloadLimits {

    const val MAX_CHARS: Int = 256 * 1024
}
