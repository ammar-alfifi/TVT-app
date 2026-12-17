@file:Suppress("TooManyFunctions") // one cohesive link table: spellings, destinations, outcome.

package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.SharePayloadDecoding
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
import java.net.URI
import java.util.Locale

/**
 * Parses the app's links, in every form it has to understand:
 *
 * - `https://shownow.pages.dev/details?type=movie|tv&id=NN` (plus `/person?id=`, `/profile?data=`,
 *   `/notifications`, `/settings`) — the links the app hands out: they open the app through
 *   verified Android App Links and render the web page when it is absent.
 * - Cloud profile/list links (`/?cloudProfile=…&token=…`, also on `/profile.html`) — the live
 *   shared profile or one shared list, fetched read-only; without them the root path fell through
 *   to the browser.
 * - The web build's own forms of the same destinations: `details.html?seriesId=…&season=…&episode=…`,
 *   `list.html?data=…` (legacy list payload: refused with an explanation, never silently routed
 *   to the library), `browse.html?personId=…`, `notifications.html`, `settings.html`.
 * - `tvt://details?…` — the legacy form still present in links shared before the switch.
 *
 * Uses `java.net.URI` (not `android.net.Uri`) so the parser stays unit-testable on the JVM.
 *
 * Paths are normalized before lookup — an empty path is the root, trailing slashes and letter
 * case do not change the destination — because links copied through chat apps arrive rewritten.
 * The manifest lists every spelling separately: Android matches paths exactly, the parser is
 * forgiving, and a contract test keeps the two tables equal.
 */

internal sealed interface DeepLinkOutcome {
    data class Target(val key: NavKey) : DeepLinkOutcome
    data class Invalid(val reason: InvalidReason) : DeepLinkOutcome
    data object Ignored : DeepLinkOutcome
}

/** Why a link that names this app still cannot be opened. */
internal enum class InvalidReason {
    TOO_LARGE,
    INCOMPLETE_CLOUD_PROFILE,
    LEGACY_LIST_LINK,
    UNRECOGNIZED,
}

internal fun deepLinkTarget(uri: String?): NavKey? =
    (deepLinkOutcome(uri) as? DeepLinkOutcome.Target)?.key

@Suppress("ReturnCount") // size guard, parse failure, then the destination lookup.
internal fun deepLinkOutcome(uri: String?): DeepLinkOutcome {
    if (uri.isNullOrBlank()) return DeepLinkOutcome.Ignored
    // BUG-10: a shared list/profile payload is entirely in the URL. Refusing an oversized link
    // here keeps the Base64 work (and its allocation) away from a hostile link. The importer
    // enforces the same ceiling from the same constant.
    if (uri.length > SharePayloadLimits.MAX_CHARS) {
        return DeepLinkOutcome.Invalid(InvalidReason.TOO_LARGE)
    }
    val parsed = runCatching { URI(uri) }.getOrNull()
        ?: return if (looksLikeOurs(uri)) {
            DeepLinkOutcome.Invalid(InvalidReason.UNRECOGNIZED)
        } else {
            DeepLinkOutcome.Ignored
        }
    val params = parseQuery(parsed.rawQuery)
    return when {
        parsed.scheme?.equals(DEEP_LINK_SCHEME, ignoreCase = true) == true ->
            hostOutcome(parsed.host, params)
        parsed.scheme?.equals(HTTPS_SCHEME, ignoreCase = true) == true &&
            parsed.host.equals(WEB_HOST, ignoreCase = true) ->
            pathOutcome(parsed.path, params)
        else -> DeepLinkOutcome.Ignored
    }
}

private fun hostOutcome(host: String?, params: Map<String, String>): DeepLinkOutcome =
    targetForHost(host, params)?.let(DeepLinkOutcome::Target)
        ?: DeepLinkOutcome.Invalid(invalidReason(params))

private fun pathOutcome(rawPath: String?, params: Map<String, String>): DeepLinkOutcome {
    val path = normalizedPath(rawPath)
    val cloud = cloudProfileTarget(params)
    // The bare root/index is the site's homepage, not a broken share link: stay silent.
    val bareHomepage = path == PATH_ROOT || path == PATH_INDEX_HTML
    return when {
        path in CLOUD_PROFILE_PATHS && cloud != null -> DeepLinkOutcome.Target(cloud)
        path in CLOUD_PROFILE_PATHS && isIncompleteCloudProfile(params) ->
            DeepLinkOutcome.Invalid(InvalidReason.INCOMPLETE_CLOUD_PROFILE)
        path == PATH_LIST_HTML && !params[PARAM_DATA].isNullOrBlank() ->
            DeepLinkOutcome.Invalid(InvalidReason.LEGACY_LIST_LINK)
        bareHomepage -> DeepLinkOutcome.Ignored
        else -> targetForPath(path, params)?.let(DeepLinkOutcome::Target)
            ?: DeepLinkOutcome.Invalid(invalidReason(params))
    }
}

/** A cloud link carrying only one half is truncated, never a guessed destination. */
private fun isIncompleteCloudProfile(params: Map<String, String>): Boolean =
    params[PARAM_CLOUD_PROFILE].isNullOrBlank() != params[PARAM_TOKEN].isNullOrBlank()

private fun invalidReason(params: Map<String, String>): InvalidReason =
    if (isIncompleteCloudProfile(params)) {
        InvalidReason.INCOMPLETE_CLOUD_PROFILE
    } else {
        InvalidReason.UNRECOGNIZED
    }

/** True for text that addresses this app but kept even `URI` from parsing it. */
private fun looksLikeOurs(uri: String): Boolean {
    val lowered = uri.lowercase(Locale.ROOT)
    return lowered.startsWith("tvt://") ||
        lowered.startsWith("https://" + WEB_HOST) ||
        lowered.startsWith("http://" + WEB_HOST)
}

/** Empty path is the root; trailing slashes and case never change the destination. */
private fun normalizedPath(path: String?): String {
    val raw = path.orEmpty().ifEmpty { PATH_ROOT }
    val stripped = if (raw.length > 1) raw.trimEnd('/') else raw
    return stripped.ifEmpty { PATH_ROOT }.lowercase(Locale.ROOT)
}

/** Legacy `tvt://<host>?...` links: the host names the destination. */
private fun targetForHost(host: String?, params: Map<String, String>): NavKey? = when (host) {
    HOST_PERSON -> personTarget(params)
    HOST_DETAILS -> detailsTarget(params)
    HOST_PROFILE -> cloudProfileTarget(params) ?: profileTarget(params)
    HOST_NOTIFICATIONS -> Notifications
    HOST_SETTINGS -> Settings
    else -> null
}

/** Web links: the path is the page (with or without the `.html` the site serves), the query the data. */
private fun targetForPath(path: String?, params: Map<String, String>): NavKey? {
    // Cloud links live on the root and profile pages; resolving them first keeps the
    // page table below about pages, and a snapshot `data=` still falls through.
    if (path in CLOUD_PROFILE_PATHS) cloudProfileTarget(params)?.let { return it }
    return when (path) {
        PATH_PERSON, PATH_PERSON_HTML -> personTarget(params)
        PATH_DETAILS -> detailsTarget(params)
        PATH_PROFILE -> cloudProfileTarget(params) ?: profileTarget(params)
        PATH_NOTIFICATIONS -> Notifications
        PATH_SETTINGS -> Settings
        else -> htmlPageTarget(path, params)
    }
}

/**
 * The web build's `.html` spellings of the same destinations, plus its browse grid
 * (`browse.html?type=movie|tv|anime` — an unknown explicit type is a broken link,
 * never a silent series grid, the same rule [detailsTarget] applies).
 */
private fun htmlPageTarget(path: String?, params: Map<String, String>): NavKey? = when (path) {
    PATH_DETAILS_HTML -> detailsTarget(params)
    // A bare legacy list page is the closest native destination; a payload link is refused as
    // LEGACY_LIST_LINK before reaching this table.
    PATH_LIST_HTML -> Library
    PATH_NOTIFICATIONS_HTML -> Notifications
    PATH_SETTINGS_HTML -> Settings
    PATH_BROWSE_HTML -> personTarget(params) ?: when (params[PARAM_TYPE]) {
        null, "", MEDIA_TYPE_MOVIE -> BrowseGrid(kind = MediaKind.MOVIE)
        MEDIA_TYPE_TV -> BrowseGrid(kind = MediaKind.SERIES)
        PARAM_TYPE_ANIME -> BrowseGrid(kind = MediaKind.SERIES, animeOnly = true)
        else -> null
    }
    PATH_PROFILE_HTML -> profileTarget(params)
    else -> null
}

/**
 * `?id=` or the web's `?personId=`/`?actorId=`/`?directorId=`/`?writerId=` — all of them mean one
 * person to the app, which is also what the site's browse page shows.
 */
private fun personTarget(params: Map<String, String>): NavKey? = PERSON_PARAMS
    .firstNotNullOfOrNull { params[it]?.toLongOrNull()?.takeIf { id -> id > 0 } }
    ?.let(::PersonDetails)

/**
 * `?id=` (the app's links) or the web's `?seriesId=`, where `type=season|episode` still identifies
 * the series the app opens.
 */
@Suppress("ReturnCount") // one early exit per unusable link shape
private fun detailsTarget(params: Map<String, String>): NavKey? {
    val mediaId = (params[PARAM_ID] ?: params[PARAM_SERIES_ID])?.toLongOrNull()?.takeIf { it > 0 }
        ?: return null
    val mediaType = when (params[PARAM_TYPE]) {
        MEDIA_TYPE_TV, MEDIA_TYPE_SEASON, MEDIA_TYPE_EPISODE -> MEDIA_TYPE_TV
        null, "", MEDIA_TYPE_MOVIE -> MEDIA_TYPE_MOVIE
        // An unknown type is a broken link, not a movie: opening the wrong kind's page
        // for a series id would show a film that happens to share the number.
        else -> return null
    }
    return Details(mediaType = mediaType, mediaId = mediaId)
}

private fun profileTarget(params: Map<String, String>): NavKey? =
    params[PARAM_DATA]?.takeIf { it.isNotBlank() }?.let(::PublicProfile)

/**
 * `?cloudProfile=<name>&token=<uuid>` — both halves or nothing: a name without its token (or
 * the reverse) is a truncated link, and guessing a destination would show the wrong profile.
 * The name arrives percent-encoded (Arabic accounts), so it is decoded before use.
 */
private fun cloudProfileTarget(params: Map<String, String>): NavKey? {
    val username = params[PARAM_CLOUD_PROFILE]?.takeIf { it.isNotBlank() }
    val token = params[PARAM_TOKEN]?.takeIf { it.isNotBlank() }
    return if (username == null || token == null) {
        null
    } else {
        PublicCloudProfile(username = percentDecoded(username), token = percentDecoded(token))
    }
}

/**
 * Decodes `%XX` sequences as UTF-8 bytes, leaving a literal `+` alone (it is not a space here).
 *
 * One pass only: this decodes an account *name* and a token, where a second pass could rewrite
 * literal text. Share payloads use the shared multi-pass decoder in `core:domain` instead.
 */
private fun percentDecoded(value: String): String =
    SharePayloadDecoding.percentDecoded(value, maxPasses = 1)

/** Splits a raw query into its first-value-wins parameters (enough for our links). */
private fun parseQuery(rawQuery: String?): Map<String, String> = rawQuery
    ?.split('&')
    ?.mapNotNull { part ->
        val separator = part.indexOf('=')
        if (separator <= 0) null else part.substring(0, separator) to part.substring(separator + 1)
    }
    ?.distinctBy { it.first }
    ?.toMap()
    .orEmpty()

private const val DEEP_LINK_SCHEME = "tvt"
private const val HTTPS_SCHEME = "https"

/** Must stay in sync with the `https` intent-filter in `AndroidManifest.xml`. */
private const val WEB_HOST = AppLinks.WEB_HOST

private const val HOST_PERSON = "person"
private const val HOST_DETAILS = "details"
private const val HOST_PROFILE = "profile"
private const val HOST_NOTIFICATIONS = "notifications"
private const val HOST_SETTINGS = "settings"

private const val PATH_PERSON = "/person"
private const val PATH_DETAILS = "/details"
private const val PATH_PROFILE = "/profile"
private const val PATH_NOTIFICATIONS = "/notifications"
private const val PATH_SETTINGS = "/settings"
private const val PATH_PERSON_HTML = "/person.html"
private const val PATH_DETAILS_HTML = "/details.html"
private const val PATH_LIST_HTML = "/list.html"
private const val PATH_NOTIFICATIONS_HTML = "/notifications.html"
private const val PATH_SETTINGS_HTML = "/settings.html"
private const val PATH_BROWSE_HTML = "/browse.html"
private const val PATH_ROOT = "/"
private const val PATH_INDEX_HTML = "/index.html"
private const val PATH_PROFILE_HTML = "/profile.html"
private val CLOUD_PROFILE_PATHS = setOf(PATH_ROOT, PATH_INDEX_HTML, PATH_PROFILE_HTML, PATH_PROFILE)

private const val PARAM_ID = "id"
private const val PARAM_SERIES_ID = "seriesId"
private const val PARAM_TYPE = "type"
private const val PARAM_DATA = "data"
private const val PARAM_CLOUD_PROFILE = "cloudProfile"
private const val PARAM_TOKEN = "token"
private const val MEDIA_TYPE_MOVIE = "movie"
private const val MEDIA_TYPE_TV = "tv"
private const val PARAM_TYPE_ANIME = "anime"

/** `season` and `episode` pages still open the series they belong to. */
private const val MEDIA_TYPE_SEASON = "season"
private const val MEDIA_TYPE_EPISODE = "episode"

/** The web names people by the role they played in the page that linked them. */
private val PERSON_PARAMS = listOf("personId", "actorId", "directorId", "writerId", PARAM_ID)
