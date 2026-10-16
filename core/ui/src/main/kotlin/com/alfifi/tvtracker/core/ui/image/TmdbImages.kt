package com.alfifi.tvtracker.core.ui.image

/** Central TMDB image URL builder — one place for bucket sizes and the CDN base. */
object TmdbImages {

    private const val BASE = "https://image.tmdb.org/t/p"

    const val POSTER_SIZE = "w342"
    const val PROFILE_SIZE = "w185"
    const val BACKDROP_SIZE = "w780"
    const val STILL_SIZE = "w300"
    const val LOGO_SIZE = "w92"

    /** Title art for headers — full resolution so it stays crisp at display size. */
    const val TITLE_LOGO_SIZE = "original"

    fun poster(path: String?, size: String = POSTER_SIZE): String? = url(path, size)

    fun profile(path: String?, size: String = PROFILE_SIZE): String? = url(path, size)

    fun backdrop(path: String?, size: String = BACKDROP_SIZE): String? = url(path, size)

    fun still(path: String?, size: String = STILL_SIZE): String? = url(path, size)

    fun logo(path: String?, size: String = LOGO_SIZE): String? = url(path, size)

    fun titleLogo(path: String?): String? = url(path, TITLE_LOGO_SIZE)

    private fun url(path: String?, size: String): String? =
        path?.takeIf { it.isNotBlank() }?.let { "$BASE/$size$it" }
}
