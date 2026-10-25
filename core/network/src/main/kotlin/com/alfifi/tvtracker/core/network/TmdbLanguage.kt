package com.alfifi.tvtracker.core.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * The title/image languages the current requests should ask TMDB for.
 *
 * The Retrofit methods declare `language = "ar"` as a compile-time default, so a runtime choice
 * cannot reach them through parameters. Rewriting the query here — for the requests that already
 * carry the parameter — is one place to keep in step instead of touching every repository call.
 */
object TmdbLanguage {

    const val DEFAULT_TITLE = "ar"

    const val DEFAULT_IMAGES = "en,null"

    @Volatile
    var title: String = DEFAULT_TITLE

    @Volatile
    var images: String = DEFAULT_IMAGES

    fun update(titleLanguage: String, posterLanguage: String) {
        title = titleLanguage
        images = if (posterLanguage.isBlank()) "null" else "$posterLanguage,en,null"
    }
}

/** Applies [TmdbLanguage] to every proxied TMDB request that already asks for a language. */
class TmdbLanguageInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!url.encodedPath.contains(TMDB_PATH)) {
            return chain.proceed(request)
        }
        val builder = url.newBuilder()
        if (url.queryParameter(LANGUAGE) != null) {
            builder.setQueryParameter(LANGUAGE, TmdbLanguage.title)
        }
        if (url.queryParameter(IMAGE_LANGUAGE) != null) {
            builder.setQueryParameter(IMAGE_LANGUAGE, TmdbLanguage.images)
        }
        return chain.proceed(request.newBuilder().url(builder.build()).build())
    }

    private companion object {
        const val TMDB_PATH = "/tmdb/"
        const val LANGUAGE = "language"
        const val IMAGE_LANGUAGE = "include_image_language"
    }
}
