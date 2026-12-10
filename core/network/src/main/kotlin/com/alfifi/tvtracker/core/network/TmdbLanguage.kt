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

    /**
     * One consistent read of the three choices. The fields used to be three separate
     * `@Volatile` vars written in sequence, so a language switch mid-request could tear the
     * bundle — cache key read from the new title, request still asking in the old one.
     */
    data class Snapshot(
        val title: String,
        /** The language whose poster the details screen should prefer; blank means no preference. */
        val poster: String,
        val images: String,
    )

    @Volatile
    private var current: Snapshot = Snapshot(
        title = DEFAULT_TITLE,
        poster = "",
        images = DEFAULT_IMAGES,
    )

    val title: String get() = current.title

    val poster: String get() = current.poster

    val images: String get() = current.images

    /** The choices as one atomic read; callers that pair a cache key with a request take this. */
    fun snapshot(): Snapshot = current

    fun update(titleLanguage: String, posterLanguage: String) {
        current = Snapshot(
            title = titleLanguage,
            poster = posterLanguage,
            images = if (posterLanguage.isBlank()) "null" else "$posterLanguage,en,null",
        )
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
