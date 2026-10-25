package com.alfifi.tvtracker.core.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * The title/image languages the current requests should ask TMDB for.
 *
 * The repositories read [title] and pass it explicitly, so the cache label and the request can
 * never disagree. [images] is different: `include_image_language` is declared on the Retrofit
 * methods, so the interceptor rewrites it once instead of threading it through every call.
 */
object TmdbLanguage {

    const val DEFAULT_TITLE = "ar"

    const val DEFAULT_IMAGES = "en,null"

    @Volatile
    var title: String = DEFAULT_TITLE

    /** The language whose poster the details screen should prefer; blank means no preference. */
    @Volatile
    var poster: String = ""

    @Volatile
    var images: String = DEFAULT_IMAGES

    fun update(titleLanguage: String, posterLanguage: String) {
        title = titleLanguage
        poster = posterLanguage
        images = if (posterLanguage.isBlank()) "null" else "$posterLanguage,en,null"
    }
}

/** Applies the poster-language filter to every proxied TMDB request that carries one. */
class TmdbLanguageInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!url.encodedPath.contains(TMDB_PATH)) {
            return chain.proceed(request)
        }
        val builder = url.newBuilder()
        if (url.queryParameter(IMAGE_LANGUAGE) != null) {
            builder.setQueryParameter(IMAGE_LANGUAGE, TmdbLanguage.images)
        }
        return chain.proceed(request.newBuilder().url(builder.build()).build())
    }

    private companion object {
        const val TMDB_PATH = "/tmdb/"
        const val IMAGE_LANGUAGE = "include_image_language"
    }
}
