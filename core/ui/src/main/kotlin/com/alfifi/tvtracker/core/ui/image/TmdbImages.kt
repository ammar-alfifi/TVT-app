package com.alfifi.tvtracker.core.ui.image

/** Central TMDB image URL builder — one place for bucket sizes and the CDN base. */
object TmdbImages {

    private const val BASE = "https://image.tmdb.org/t/p"

    const val POSTER_SIZE = "w342"

    /** Exported share cards draw the poster large and hand the PNG to other apps, which upscale it again. */
    const val POSTER_LARGE_SIZE = "w500"
    const val PROFILE_SIZE = "w185"
    const val BACKDROP_SIZE = "w780"

    /** Exported share cards draw the backdrop behind the chart, so they ask for the wide bucket. */
    const val BACKDROP_LARGE_SIZE = "w1280"
    const val STILL_SIZE = "w300"
    const val LOGO_SIZE = "w92"

    /** Wide cards are 96–196dp wide: their still and wordmark need no more than the w300 bucket. */
    const val CARD_ART_SIZE = STILL_SIZE

    /** Exported share cards draw the title logo large, so they ask for the wide bucket. */
    const val LOGO_LARGE_SIZE = "w780"

    /** Title art for headers — full resolution so it stays crisp at display size. */
    const val TITLE_LOGO_SIZE = "original"

    fun poster(path: String?, size: String = POSTER_SIZE): String? = url(path, size)

    fun profile(path: String?, size: String = PROFILE_SIZE): String? = url(path, size)

    fun backdrop(path: String?, size: String = BACKDROP_SIZE): String? = url(path, size)

    fun still(path: String?, size: String = STILL_SIZE): String? = url(path, size)

    fun logo(path: String?, size: String = LOGO_SIZE): String? = url(path, size)

    /** The default stays `original` for the full-screen hero and image viewer; small cards pass
     * [CARD_ART_SIZE] explicitly so a 6dp–196dp box never downloads a full-resolution wordmark. */
    fun titleLogo(path: String?, size: String = TITLE_LOGO_SIZE): String? = url(path, size)

    private fun url(path: String?, size: String): String? {
        val value = path?.takeIf { it.isNotBlank() } ?: return null
        // Stored/imported values can already be absolute: pass them through untouched
        // instead of nesting them under the TMDB CDN prefix.
        val absolute = value.startsWith("http://") || value.startsWith("https://") ||
            value.startsWith("content://") || value.startsWith("file://")
        val normalized = if (value.startsWith("/")) value else "/$value"
        return if (absolute) value else "$BASE/$size$normalized"
    }
}
