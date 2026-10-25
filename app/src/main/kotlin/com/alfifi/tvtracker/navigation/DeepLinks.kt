package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.NavKey
import java.net.URI

/**
 * Parses `tvt://person?id=NN`, `tvt://details?type=movie|tv&id=NN` and
 * `tvt://profile?data=<payload>`.
 *
 * Uses `java.net.URI` (not `android.net.Uri`) so the parser stays unit-testable on the JVM.
 */
internal fun deepLinkTarget(uri: String?): NavKey? {
    val parsed = uri?.let { runCatching { URI(it) }.getOrNull() }
    if (parsed == null || parsed.scheme != DEEP_LINK_SCHEME) return null
    val params = parseQuery(parsed.rawQuery)
    return when (parsed.host) {
        HOST_PERSON -> params[PARAM_ID]?.toLongOrNull()?.let(::PersonDetails)
        HOST_DETAILS -> {
            val mediaId = params[PARAM_ID]?.toLongOrNull()
            val mediaType = params[PARAM_TYPE]?.takeIf { it in MEDIA_TYPES } ?: MEDIA_TYPE_MOVIE
            mediaId?.let { Details(mediaType = mediaType, mediaId = it) }
        }
        HOST_PROFILE -> params[PARAM_DATA]?.takeIf { it.isNotBlank() }?.let(::SharedProfile)
        HOST_LIST -> params[PARAM_DATA]?.takeIf { it.isNotBlank() }?.let(::SharedList)
        HOST_NOTIFICATIONS -> Notifications
        else -> null
    }
}

/** Splits a raw query into its first-value-wins parameters (enough for our links). */
private fun parseQuery(rawQuery: String?): Map<String, String> = rawQuery
    ?.split('&')
    ?.mapNotNull { part ->
        val separator = part.indexOf('=')
        if (separator <= 0) null else part.substring(0, separator) to part.substring(separator + 1)
    }
    ?.toMap()
    .orEmpty()

private const val DEEP_LINK_SCHEME = "tvt"
private const val HOST_PERSON = "person"
private const val HOST_DETAILS = "details"
private const val HOST_PROFILE = "profile"
private const val HOST_LIST = "list"
private const val HOST_NOTIFICATIONS = "notifications"
private const val PARAM_ID = "id"
private const val PARAM_TYPE = "type"
private const val PARAM_DATA = "data"
private const val PARAM_NOTIF_ID = "notif_id"
private const val MEDIA_TYPE_MOVIE = "movie"
private val MEDIA_TYPES = setOf(MEDIA_TYPE_MOVIE, "tv")

/**
 * The notification row a deep link came from, when the tap carried `notif_id` — the Android
 * counterpart of the web's `checkUrlForNotifId()`.
 */
internal fun deepLinkNotificationId(uri: String?): Long? {
    val parsed = uri?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    return parseQuery(parsed.rawQuery)[PARAM_NOTIF_ID]?.toLongOrNull()
}
