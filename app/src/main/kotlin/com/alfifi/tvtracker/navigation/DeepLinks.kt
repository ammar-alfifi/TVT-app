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
 *   `/notifications`, `/settings`) — the links the app hands out.
 * - Public share links `…/share?file=<drive file id>&token=<capability>` — a public encrypted
 *   snapshot in the owner's Google Drive, fetched read-only without any account or index.
 * - Legacy `?cloudProfile=…&token=…` links — answered with an explicit "no longer works" message.
 * - The web build's own forms of the same destinations (`.html` spellings, `browse.html`, etc.)
 *   and `tvt://details?…` legacy links.
 *
 * Uses `java.net.URI` (not `android.net.Uri`) so the parser stays unit-testable on the JVM.
 */
internal sealed interface DeepLinkOutcome {
    data class Target(val key: NavKey) : DeepLinkOutcome
    data class Invalid(val reason: InvalidReason) : DeepLinkOutcome
    data object Ignored : DeepLinkOutcome
}

/** Why a link that names this app still cannot be opened. */
internal enum class InvalidReason {
    TOO_LARGE,
    INCOMPLETE_SHARE,
    LEGACY_CLOUD_LINK,
    LEGACY_LIST_LINK,
    UNRECOGNIZED,
}

internal fun deepLinkTarget(uri: String?): NavKey? =
    (deepLinkOutcome(uri) as? DeepLinkOutcome.Target)?.key

@Suppress("ReturnCount")
internal fun deepLinkOutcome(uri: String?): DeepLinkOutcome {
    if (uri.isNullOrBlank()) return DeepLinkOutcome.Ignored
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

private fun hostOutcome(host: String?, params: Map<String, String>): DeepLinkOutcome {
    val legacyProfile = host == HOST_PROFILE && hasLegacyCloudParam(params)
    if (legacyProfile) return DeepLinkOutcome.Invalid(InvalidReason.LEGACY_CLOUD_LINK)
    return targetForHost(host, params)?.let(DeepLinkOutcome::Target)
        ?: DeepLinkOutcome.Invalid(invalidReason(params))
}

@Suppress("ReturnCount")
private fun pathOutcome(rawPath: String?, params: Map<String, String>): DeepLinkOutcome {
    val path = normalizedPath(rawPath)
    val share = shareTarget(params)
    if (path in SHARE_PATHS && share != null) return DeepLinkOutcome.Target(share)
    if (path in SHARE_PATHS && hasShareParam(params)) {
        return DeepLinkOutcome.Invalid(InvalidReason.INCOMPLETE_SHARE)
    }
    if (path in LEGACY_CLOUD_PATHS && (hasLegacyCloudParam(params) || hasShareParam(params))) {
        return DeepLinkOutcome.Invalid(InvalidReason.LEGACY_CLOUD_LINK)
    }
    val bareHomepage = path == PATH_ROOT || path == PATH_INDEX_HTML
    return when {
        path == PATH_LIST_HTML && !params[PARAM_DATA].isNullOrBlank() ->
            DeepLinkOutcome.Invalid(InvalidReason.LEGACY_LIST_LINK)
        bareHomepage -> DeepLinkOutcome.Ignored
        else -> targetForPath(path, params)?.let(DeepLinkOutcome::Target)
            ?: DeepLinkOutcome.Invalid(invalidReason(params))
    }
}

private fun hasShareParam(params: Map<String, String>): Boolean =
    !params[PARAM_FILE].isNullOrBlank() || !params[PARAM_TOKEN].isNullOrBlank()

private fun hasLegacyCloudParam(params: Map<String, String>): Boolean =
    !params[PARAM_CLOUD_PROFILE].isNullOrBlank()

private fun invalidReason(params: Map<String, String>): InvalidReason = when {
    hasLegacyCloudParam(params) -> InvalidReason.LEGACY_CLOUD_LINK
    hasShareParam(params) && shareTarget(params) == null -> InvalidReason.INCOMPLETE_SHARE
    else -> InvalidReason.UNRECOGNIZED
}

private fun looksLikeOurs(uri: String): Boolean {
    val lowered = uri.lowercase(Locale.ROOT)
    return lowered.startsWith("tvt://") ||
        lowered.startsWith("https://" + WEB_HOST) ||
        lowered.startsWith("http://" + WEB_HOST)
}

private fun normalizedPath(path: String?): String {
    val raw = path.orEmpty().ifEmpty { PATH_ROOT }
    val stripped = if (raw.length > 1) raw.trimEnd('/') else raw
    return stripped.ifEmpty { PATH_ROOT }.lowercase(Locale.ROOT)
}

/** Legacy `tvt://<host>?...` links: the host names the destination. */
private fun targetForHost(host: String?, params: Map<String, String>): NavKey? = when (host) {
    HOST_PERSON -> personTarget(params)
    HOST_DETAILS -> detailsTarget(params)
    HOST_PROFILE -> profileTarget(params)
    HOST_SHARE -> shareTarget(params)
    HOST_NOTIFICATIONS -> Notifications
    HOST_SETTINGS -> Settings
    HOST_CLOUD_ACCOUNT -> CloudAccount
    else -> null
}

private fun targetForPath(path: String?, params: Map<String, String>): NavKey? = when (path) {
    PATH_PERSON, PATH_PERSON_HTML -> personTarget(params)
    PATH_DETAILS -> detailsTarget(params)
    PATH_PROFILE -> profileTarget(params)
    PATH_SHARE -> shareTarget(params)
    PATH_NOTIFICATIONS -> Notifications
    PATH_SETTINGS -> Settings
    else -> htmlPageTarget(path, params)
}

private fun htmlPageTarget(path: String?, params: Map<String, String>): NavKey? = when (path) {
    PATH_DETAILS_HTML -> detailsTarget(params)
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

private fun personTarget(params: Map<String, String>): NavKey? = PERSON_PARAMS
    .firstNotNullOfOrNull { params[it]?.toLongOrNull()?.takeIf { id -> id > 0 } }
    ?.let(::PersonDetails)

@Suppress("ReturnCount")
private fun detailsTarget(params: Map<String, String>): NavKey? {
    val mediaId = (params[PARAM_ID] ?: params[PARAM_SERIES_ID])?.toLongOrNull()?.takeIf { it > 0 }
        ?: return null
    val mediaType = when (params[PARAM_TYPE]) {
        MEDIA_TYPE_TV, MEDIA_TYPE_SEASON, MEDIA_TYPE_EPISODE -> MEDIA_TYPE_TV
        null, "", MEDIA_TYPE_MOVIE -> MEDIA_TYPE_MOVIE
        else -> return null
    }
    return Details(mediaType = mediaType, mediaId = mediaId)
}

private fun profileTarget(params: Map<String, String>): NavKey? =
    params[PARAM_DATA]?.takeIf { it.isNotBlank() }?.let(::PublicProfile)

/** `share?file=<id>&token=<secret>` — both halves or nothing. */
@Suppress("ReturnCount")
private fun shareTarget(params: Map<String, String>): NavKey? {
    val fileId = params[PARAM_FILE]?.takeIf { it.isNotBlank() } ?: return null
    val token = params[PARAM_TOKEN]?.takeIf { it.isNotBlank() } ?: return null
    return PublicCloudProfile(fileId = percentDecoded(fileId), token = percentDecoded(token))
}

private fun percentDecoded(value: String): String =
    SharePayloadDecoding.percentDecoded(value, maxPasses = 1)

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
private const val HOST_SHARE = "share"
private const val HOST_NOTIFICATIONS = "notifications"
private const val HOST_SETTINGS = "settings"
private const val HOST_CLOUD_ACCOUNT = "cloudAccount"

private const val PATH_PERSON = "/person"
private const val PATH_DETAILS = "/details"
private const val PATH_PROFILE = "/profile"
private const val PATH_SHARE = "/share"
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
private val SHARE_PATHS = setOf(PATH_SHARE)
private val LEGACY_CLOUD_PATHS = setOf(PATH_ROOT, PATH_INDEX_HTML, PATH_PROFILE_HTML, PATH_PROFILE)

private const val PARAM_ID = "id"
private const val PARAM_SERIES_ID = "seriesId"
private const val PARAM_TYPE = "type"
private const val PARAM_DATA = "data"
private const val PARAM_FILE = "file"
private const val PARAM_TOKEN = "token"
private const val PARAM_CLOUD_PROFILE = "cloudProfile"
private const val MEDIA_TYPE_MOVIE = "movie"
private const val MEDIA_TYPE_TV = "tv"
private const val PARAM_TYPE_ANIME = "anime"

private const val MEDIA_TYPE_SEASON = "season"
private const val MEDIA_TYPE_EPISODE = "episode"

private val PERSON_PARAMS = listOf("personId", "actorId", "directorId", "writerId", PARAM_ID)
