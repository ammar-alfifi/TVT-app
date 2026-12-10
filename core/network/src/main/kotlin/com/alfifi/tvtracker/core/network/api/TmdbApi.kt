package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** TMDB surface exposed via the unified proxy `/api/tmdb/...`. */
@Suppress("TooManyFunctions") // one accessor per endpoint the app uses.
interface TmdbApi {

    /** Weekly activity trend — what people are into right now (the «رائج» tab). */
    @GET("tmdb/trending/movie/week")
    suspend fun trendingMovies(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    @GET("tmdb/trending/tv/week")
    suspend fun trendingSeries(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    /**
     * Discover with the full filter set. `kind` is `movie` or `tv`; date sorting differs per kind,
     * so callers pass the appropriate sort value and only one of the year params is set. The
     * `*.gte` date floors (ISO `yyyy-MM-dd`) support the recent-window queries (the Saudi trending
     * feed asks for the last twelve months).
     */
    @GET("tmdb/discover/{kind}")
    suspend fun discover(
        @Path("kind") kind: String,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_genres") withGenres: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("with_watch_providers") providers: String? = null,
        @Query("watch_region") watchRegion: String? = null,
        @Query("with_watch_monetization_types") monetization: String? = null,
        @Query("primary_release_year") releaseYear: Int? = null,
        @Query("first_air_date_year") airYear: Int? = null,
        @Query("primary_release_date.gte") releaseDateGte: String? = null,
        @Query("first_air_date.gte") firstAirDateGte: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("with_origin_country") withOriginCountry: String? = null,
    ): TmdbPagedResponse

    /** The films in cinemas right now — the honest «أحدث الإصدارات» signal for movies. */
    @GET("tmdb/movie/now_playing")
    suspend fun nowPlayingMovies(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    /** The films about to open — the honest «الأكثر انتظاراً» signal for movies. */
    @GET("tmdb/movie/upcoming")
    suspend fun upcomingMovies(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    /** The series with an episode airing today — «أحدث الإصدارات» for series. */
    @GET("tmdb/tv/airing_today")
    suspend fun airingTodaySeries(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    /** The series currently airing new episodes. */
    @GET("tmdb/tv/on_the_air")
    suspend fun onTheAirSeries(
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    @GET("tmdb/genre/{kind}/list")
    suspend fun genres(
        @Path("kind") kind: String,
        @Query("language") language: String = "ar",
    ): TmdbGenreListResponse

    @GET("tmdb/watch/providers/{kind}")
    suspend fun watchProviders(
        @Path("kind") kind: String,
        @Query("language") language: String = "ar",
        @Query("watch_region") watchRegion: String = "SA",
    ): TmdbWatchProvidersResponse

    @GET("tmdb/search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
        @Query("include_adult") includeAdult: Boolean = false,
    ): TmdbPagedResponse

    @GET("tmdb/person/{personId}")
    suspend fun person(
        @Path("personId") personId: Long,
        @Query("language") language: String = "ar",
        @Query("append_to_response") appendToResponse: String = "combined_credits",
    ): TmdbPersonResponse

    /** A movie's picture pool, used by the list's image picker. */
    @GET("tmdb/movie/{id}/images")
    suspend fun movieImages(
        @Path("id") id: Long,
        @Query("include_image_language") languages: String = "ar,en,null",
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto

    @GET("tmdb/tv/{id}/images")
    suspend fun tvImages(
        @Path("id") id: Long,
        @Query("include_image_language") languages: String = "ar,en,null",
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto

    @GET("tmdb/tv/{id}/season/{season}/images")
    suspend fun seasonImages(
        @Path("id") id: Long,
        @Path("season") season: Int,
        @Query("include_image_language") languages: String = "ar,en,null",
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto

    @GET("tmdb/tv/{id}/season/{season}/episode/{episode}/images")
    suspend fun episodeImages(
        @Path("id") id: Long,
        @Path("season") season: Int,
        @Path("episode") episode: Int,
        @Query("include_image_language") languages: String = "ar,en,null",
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto

    @GET("tmdb/person/{id}/images")
    suspend fun personImages(
        @Path("id") id: Long,
    ): com.alfifi.tvtracker.core.network.model.TmdbImagesDto

    /** TMDB → IMDb id bridge, cached permanently client-side (`external_ids_cache`). */
    @GET("tmdb/{kind}/{id}/external_ids")
    suspend fun externalIds(
        @Path("kind") kind: String,
        @Path("id") id: Long,
    ): TmdbExternalIdsDto

    /**
     * One episode's external ids — the only bridge from a (series, season, episode) to the episode's
     * `tt…` id. TMDB exposes them per episode, not in the season payload, so this is called once per
     * episode and only for a season whose ids are not cached yet.
     */
    @GET("tmdb/tv/{id}/season/{season}/episode/{episode}/external_ids")
    suspend fun episodeExternalIds(
        @Path("id") id: Long,
        @Path("season") season: Int,
        @Path("episode") episode: Int,
    ): TmdbExternalIdsDto

    /**
     * Full title payload for a movie (`kind = "movie"`) or series (`kind = "tv"`). The append list
     * mirrors the web client (`details.js`) so one round-trip yields credits, media, ratings and
     * external ids.
     */
    @GET("tmdb/{kind}/{id}")
    suspend fun details(
        @Path("kind") kind: String,
        @Path("id") id: Long,
        @Query("language") language: String = "ar",
        @Query("append_to_response") appendToResponse: String = DETAILS_APPEND,
        @Query("include_image_language") includeImageLanguage: String = IMAGE_LANGUAGES,
        @Query("include_video_language") includeVideoLanguage: String = VIDEO_LANGUAGES,
    ): TmdbDetailsResponse

    /**
     * Title plus artwork only. `images` is the one append a card needs to show a poster in the
     * chosen language; pulling the full [details] payload for every row of a ranking would drag
     * credits, reviews and videos along with it.
     */
    @GET("tmdb/{kind}/{id}")
    suspend fun titleArt(
        @Path("kind") kind: String,
        @Path("id") id: Long,
        @Query("language") language: String = "ar",
        @Query("append_to_response") appendToResponse: String = IMAGES_APPEND,
        @Query("include_image_language") includeImageLanguage: String = IMAGE_LANGUAGES,
    ): TmdbDetailsResponse

    @GET("tmdb/tv/{id}/season/{season}")
    suspend fun season(
        @Path("id") id: Long,
        @Path("season") season: Int,
        @Query("language") language: String = "ar",
    ): TmdbSeasonResponse

    /** Lean TV payload for the notification checker (see [TmdbShowResponse]). */
    @GET("tmdb/tv/{id}")
    suspend fun show(
        @Path("id") id: Long,
        @Query("language") language: String = "ar",
        @Query("append_to_response") appendToResponse: String = "external_ids",
    ): TmdbShowResponse

    /** Title recommendations, used for the "smart recommendation" notification. */
    @GET("tmdb/{kind}/{id}/recommendations")
    suspend fun recommendations(
        @Path("kind") kind: String,
        @Path("id") id: Long,
        @Query("language") language: String = "ar",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse

    /**
     * Community reviews, requested in English on purpose: TMDB filters reviews by `language`, so
     * asking in Arabic returns an empty list for almost every title.
     */
    @GET("tmdb/{kind}/{id}/reviews")
    suspend fun reviews(
        @Path("kind") kind: String,
        @Path("id") id: Long,
        @Query("language") language: String = "en",
        @Query("page") page: Int = 1,
    ): TmdbReviewsDto

    @GET("tmdb/{kind}/{id}/watch/providers")
    suspend fun titleWatchProviders(
        @Path("kind") kind: String,
        @Path("id") id: Long,
    ): TmdbTitleWatchProvidersResponse

    companion object {
        const val DETAILS_APPEND =
            "external_ids,credits,recommendations,similar,reviews,videos,images,networks," +
                "production_companies,production_countries,spoken_languages,content_ratings,release_dates"
        const val IMAGES_APPEND = "images"
        const val IMAGE_LANGUAGES = "ar,en,null"
        const val VIDEO_LANGUAGES = "ar,en,null"
    }
}
