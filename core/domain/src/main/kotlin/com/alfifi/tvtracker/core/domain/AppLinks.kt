package com.alfifi.tvtracker.core.domain

/**
 * The one link format the app hands out.
 *
 * Every link is a normal web URL on the site that already serves the web build, so a tap opens the
 * app where it is installed (Android App Links, verified through
 * `https://shownow.pages.dev/.well-known/assetlinks.json`) and the matching web page otherwise.
 *
 * The host and the paths must stay in sync with the `https` intent-filter in
 * `app/src/main/AndroidManifest.xml` and with the pages of the web build.
 */
object AppLinks {

    const val WEB_HOST = "shownow.pages.dev"
    const val BASE_URL = "https://" + WEB_HOST

    /** `…/details?type=movie|tv&id=NN`; `notificationId` marks a link that came from a notification. */
    fun details(mediaType: String, mediaId: Long, notificationId: Long? = null): String =
        BASE_URL + "/details?type=" + encode(mediaType) + "&id=" + mediaId + notificationSuffix(notificationId)

    /** `…/person?id=NN` — the person's works, redirected to the web's `browse.html?personId=NN`. */
    fun person(personId: Long): String = BASE_URL + "/person?id=" + personId

    /** `…/profile?data=<url-safe base64 payload>`. */
    fun profile(payload: String): String = BASE_URL + "/profile?data=" + percentEncodePayload(payload)

    /**
     * `…/?cloudProfile=<name>&token=<uuid>` — the web's shared-profile link: the site renders the
     * whole account document (ratings, liked titles, lists), so it is the form used whenever the
     * user is signed in to a cloud account.
     */
    fun cloudProfile(username: String, token: String): String =
        BASE_URL + "/?cloudProfile=" + encode(username) + "&token=" + encode(token)

    /**
     * `…/list?data=<base64 payload>`.
     *
     * The web decodes this with `atob`, so the alphabet has to stay standard base64 — but `+` and
     * `=` mean something else inside a query string (`+` decodes to a space), which corrupted the
     * document before the page ever read it. Percent-encoding keeps the payload intact.
     */
    fun list(payload: String): String = BASE_URL + "/list?data=" + percentEncodePayload(payload)

    private fun percentEncodePayload(payload: String): String = payload
        .replace("%", "%25")
        .replace("+", "%2B")
        .replace("/", "%2F")
        .replace("=", "%3D")

    /** The inbox, optionally focused on one row. */
    fun notifications(notificationId: Long? = null): String =
        BASE_URL + "/notifications" + querySuffix(notificationId)

    private fun notificationSuffix(notificationId: Long?): String = when (notificationId) {
        null -> ""
        else -> "&notif_id=" + notificationId
    }

    private fun querySuffix(notificationId: Long?): String = when (notificationId) {
        null -> ""
        else -> "?notif_id=" + notificationId
    }

    /** Percent-encodes a query value; the usernames here are Arabic, so `+` becomes `%20`. */
    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
