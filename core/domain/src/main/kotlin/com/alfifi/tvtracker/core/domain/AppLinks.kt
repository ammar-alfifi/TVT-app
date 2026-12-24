package com.alfifi.tvtracker.core.domain

/**
 * The one link format the app hands out.
 *
 * Every link is a normal web URL on the site that serves the app's public pages, so a tap opens
 * the app where it is installed (Android App Links verified through
 * `https://shownow.pages.dev/.well-known/assetlinks.json`) and the matching web page otherwise.
 *
 * The host and the paths must stay in sync with the `https` intent-filter in
 * `app/src/main/AndroidManifest.xml`.
 */
object AppLinks {

    const val WEB_HOST = "shownow.pages.dev"
    const val BASE_URL = "https://" + WEB_HOST

    /** `…/details?type=movie|tv&id=NN`. */
    fun details(mediaType: String, mediaId: Long): String =
        BASE_URL + "/details?type=" + encode(mediaType) + "&id=" + mediaId

    /** `…/person?id=NN` — the person's works. */
    fun person(personId: Long): String = BASE_URL + "/person?id=" + personId

    /** `…/profile?data=<url-safe base64 payload>`. */
    fun profile(payload: String): String = BASE_URL + "/profile?data=" + percentEncodePayload(payload)

    /**
     * `…/share?file=<drive file id>&token=<secret capability>` — a public encrypted share file
     * in the owner's `TVT Shares` folder. No account name or email rides in the link.
     */
    fun share(fileId: String, token: String): String =
        BASE_URL + "/share?file=" + encode(fileId) + "&token=" + encode(token)

    private fun percentEncodePayload(payload: String): String = payload
        .replace("%", "%25")
        .replace("+", "%2B")
        .replace("/", "%2F")
        .replace("=", "%3D")

    /** The inbox. */
    fun notifications(): String = BASE_URL + "/notifications"

    /** Percent-encodes a query value; `+` becomes `%20`. */
    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
