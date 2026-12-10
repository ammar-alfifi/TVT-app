package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
import java.net.URI

/**
 * Parses the app's links, in every form it has to understand:
 *
 * - `https://shownow.pages.dev/details?type=movie|tv&id=NN` (plus `/person?id=`, `/profile?data=`,
 *   `/list?data=`, `/notifications`, `/settings`) — the links the app hands out: they open the app
 *   through verified Android App Links and render the web page when it is absent.
 * - The web build's own forms of the same destinations: `details.html?seriesId=…&season=…&episode=…`,
 *   `list.html?data=…`, `browse.html?personId=…`, `notifications.html`, `settings.html`. Without
 *   these, a link copied from the site would be swallowed by the app and land on the home screen.
 * - `tvt://details?…` — the legacy form still present in links shared before the switch.
 *
 * Uses `java.net.URI` (not `android.net.Uri`) so the parser stays unit-testable on the JVM.
 */
@Suppress("ReturnCount") // size guard, parse failure, then the destination lookup.
internal fun deepLinkTarget(uri: String?): NavKey? {
    // BUG-10: a shared list/profile payload is entirely in the URL. Refusing an oversized link
    // here keeps the Base64 work (and its allocation) away from a hostile link. The importer
    // enforces the same ceiling from the same constant.
    if (uri != null && uri.length > SharePayloadLimits.MAX_CHARS) return null
    val parsed = uri?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    val params = parseQuery(parsed.rawQuery)
    return when (parsed.scheme) {
        DEEP_LINK_SCHEME -> targetForHost(parsed.host, params)
        HTTPS_SCHEME -> if (parsed.host.equals(WEB_HOST, ignoreCase = true)) {
            targetForPath(parsed.path, params)
        } else {
            null
        }
        else -> null
    }
}

/** Legacy `tvt://<host>?...` links: the host names the destination. */
private fun targetForHost(host: String?, params: Map<String, String>): NavKey? = when (host) {
    HOST_PERSON -> personTarget(params)
    HOST_DETAILS -> detailsTarget(params)
    HOST_PROFILE -> profileTarget(params)
    HOST_LIST -> listTarget(params)
    HOST_NOTIFICATIONS -> Notifications
    HOST_SETTINGS -> Settings
    else -> null
}

/** Web links: the path is the page (with or without the `.html` the site serves), the query the data. */
private fun targetForPath(path: String?, params: Map<String, String>): NavKey? = when (path) {
    PATH_PERSON -> personTarget(params)
    PATH_DETAILS, PATH_DETAILS_HTML -> detailsTarget(params)
    PATH_PROFILE -> profileTarget(params)
    PATH_LIST -> listTarget(params)
    PATH_LIST_HTML -> listTarget(params) ?: Library
    PATH_NOTIFICATIONS, PATH_NOTIFICATIONS_HTML -> Notifications
    PATH_SETTINGS, PATH_SETTINGS_HTML -> Settings
    // The site's people pages are its browse page; without a person it is a plain grid.
    PATH_BROWSE_HTML -> personTarget(params) ?: browseGridTarget(params)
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
    params[PARAM_DATA]?.takeIf { it.isNotBlank() }?.let(::SharedProfile)

private fun listTarget(params: Map<String, String>): NavKey? =
    params[PARAM_DATA]?.takeIf { it.isNotBlank() }?.let(::SharedList)

/**
 * `browse.html?type=movie|tv|anime` — the site's grid, which is the app's plain browse grid.
 * `anime` is the pure-anime scope over series; an unknown explicit type is a broken link,
 * never a silent series grid (the same rule [detailsTarget] applies).
 */
private fun browseGridTarget(params: Map<String, String>): NavKey? = when (params[PARAM_TYPE]) {
    null, "", MEDIA_TYPE_MOVIE -> BrowseGrid(kind = MediaKind.MOVIE)
    MEDIA_TYPE_TV -> BrowseGrid(kind = MediaKind.SERIES)
    PARAM_TYPE_ANIME -> BrowseGrid(kind = MediaKind.SERIES, animeOnly = true)
    else -> null
}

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
private const val HOST_LIST = "list"
private const val HOST_NOTIFICATIONS = "notifications"
private const val HOST_SETTINGS = "settings"

private const val PATH_PERSON = "/person"
private const val PATH_DETAILS = "/details"
private const val PATH_PROFILE = "/profile"
private const val PATH_LIST = "/list"
private const val PATH_NOTIFICATIONS = "/notifications"
private const val PATH_SETTINGS = "/settings"
private const val PATH_DETAILS_HTML = "/details.html"
private const val PATH_LIST_HTML = "/list.html"
private const val PATH_NOTIFICATIONS_HTML = "/notifications.html"
private const val PATH_SETTINGS_HTML = "/settings.html"
private const val PATH_BROWSE_HTML = "/browse.html"

private const val PARAM_ID = "id"
private const val PARAM_SERIES_ID = "seriesId"
private const val PARAM_TYPE = "type"
private const val PARAM_DATA = "data"
private const val PARAM_NOTIF_ID = "notif_id"
private const val MEDIA_TYPE_MOVIE = "movie"
private const val MEDIA_TYPE_TV = "tv"
private const val PARAM_TYPE_ANIME = "anime"

/** `season` and `episode` pages still open the series they belong to. */
private const val MEDIA_TYPE_SEASON = "season"
private const val MEDIA_TYPE_EPISODE = "episode"

/** The web names people by the role they played in the page that linked them. */
private val PERSON_PARAMS = listOf("personId", "actorId", "directorId", "writerId", PARAM_ID)
