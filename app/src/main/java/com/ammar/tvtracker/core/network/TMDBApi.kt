package com.ammar.tvtracker.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

@Serializable
data class TMDBMovie(
    val id: Int,
    val title: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    @SerialName("genre_ids") val genreIds: List<Int>? = null,
    val popularity: Double? = null,
    @SerialName("media_type") val mediaType: String? = null,
)

@Serializable
data class TMDBTVShow(
    val id: Int,
    val name: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    @SerialName("genre_ids") val genreIds: List<Int>? = null,
    val popularity: Double? = null,
)

@Serializable
data class TMDBGenreList(val genres: List<TMDBGenre>)
@Serializable
data class TMDBGenre(val id: Int, val name: String)

@Serializable
data class TMDBCredits(
    val cast: List<TMDBCastMember> = emptyList(),
    val crew: List<TMDBCastMember> = emptyList(),
)
@Serializable
data class TMDBCastMember(
    val id: Int,
    val name: String,
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 0,
)

@Serializable
data class TMDBSeason(
    val id: Int,
    @SerialName("season_number") val seasonNumber: Int,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class TMDBEpisode(
    val id: Int,
    @SerialName("episode_number") val episodeNumber: Int,
    @SerialName("season_number") val seasonNumber: Int,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
)

@Serializable
data class TMDBWatchProviders(
    val results: JsonObject? = null,
)
@Serializable
data class TMDBProviderInfo(
    @SerialName("flatrate") val flatrate: List<TMDBProviderItem>? = null,
    val rent: List<TMDBProviderItem>? = null,
    val buy: List<TMDBProviderItem>? = null,
)
@Serializable
data class TMDBProviderItem(
    @SerialName("provider_id") val providerId: Int,
    @SerialName("provider_name") val providerName: String,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("display_priority") val displayPriority: Int = 0,
)

@Serializable
data class TMDBVideoResult(val results: List<TMDBVideo> = emptyList())
@Serializable
data class TMDBVideo(
    val key: String? = null,
    val site: String? = null,
    val type: String? = null,
)

@Serializable
data class TMDBPerson(
    val id: Int,
    val name: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val popularity: Double? = null,
)

@Serializable
data class TMDBPersonDetails(
    val id: Int,
    val name: String? = null,
    val biography: String? = null,
    val birthday: String? = null,
    val deathday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    @SerialName("also_known_as") val alsoKnownAs: List<String> = emptyList(),
    val gender: Int? = null,
    val adult: Boolean? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val popularity: Double? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    val homepage: String? = null,
)

@Serializable
data class TMDBSeasonDetails(
    val id: Int,
    @SerialName("season_number") val seasonNumber: Int,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val episodes: List<TMDBEpisode> = emptyList(),
)

@Serializable
data class TMDBExternalIds(
    @SerialName("imdb_id") val imdbId: String? = null,
)

@Serializable
data class TMDBPersonCredits(
    val cast: List<TMDBPersonCredit> = emptyList(),
)
@Serializable
data class TMDBPersonCredit(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val character: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
)

@Serializable
data class TMDBImageItem(
    @SerialName("aspect_ratio") val aspectRatio: Double = 0.0,
    val height: Int = 0,
    val width: Int = 0,
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("iso_639_1") val iso6391: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
)

@Serializable
data class TMDBImageCollection(
    val backdrops: List<TMDBImageItem> = emptyList(),
    val posters: List<TMDBImageItem> = emptyList(),
    val stills: List<TMDBImageItem> = emptyList(),
    val profiles: List<TMDBImageItem> = emptyList(),
)

// TMDB returns page differently in some endpoints
@Serializable
data class TMDBPaginated<T>(
    val page: Int = 1,
    val results: List<T> = emptyList(),
    @SerialName("total_pages") val totalPages: Int = 0,
    @SerialName("total_results") val totalResults: Int = 0,
)

@Serializable
data class TMDBFindResult(
    @SerialName("movie_results") val movieResults: List<TMDBMovie> = emptyList(),
    @SerialName("tv_results") val tvResults: List<TMDBTVShow> = emptyList(),
)

interface TMDBApi {
    // Find by external ID (IMDb)
    @GET("tmdb/find/{externalId}")
    suspend fun findByImdbId(
        @Path("externalId") id: String,
        @Query("external_source") source: String = "imdb_id",
        @Query("language") language: String = "ar",
    ): TMDBFindResult

    @GET("tmdb/{mediaType}/{id}/external_ids")
    suspend fun externalIds(
        @Path("mediaType") mediaType: String,
        @Path("id") id: Int,
    ): TMDBExternalIds

    // Discover with flexible params
    @GET("tmdb/discover/{mediaType}")
    suspend fun discover(
        @Path("mediaType") mediaType: String,
        @QueryMap params: Map<String, String>,
    ): JsonObject

    // Movies
    @GET("tmdb/trending/movie/week")
    suspend fun trendingMovies(
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBMovie>

    @GET("tmdb/movie/popular")
    suspend fun popularMovies(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBMovie>

    @GET("tmdb/movie/{id}")
    suspend fun movieDetails(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
        @Query("append_to_response") append: String = "recommendations,external_ids,watch/providers,images",
        @Query("include_image_language") includeImageLanguage: String = "null",
    ): JsonObject

    @GET("tmdb/movie/{id}")
    suspend fun movieSimple(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): TMDBMovie

    @GET("tmdb/movie/{id}/videos")
    suspend fun movieVideos(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): JsonObject

    @GET("tmdb/movie/{id}/credits")
    suspend fun movieCredits(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): JsonObject

    @GET("tmdb/search/movie")
    suspend fun searchMovies(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBMovie>

    @GET("tmdb/discover/movie")
    suspend fun discoverMovies(
        @Query("with_genres") genres: String? = null,
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("vote_count.gte") minVotes: Int? = null,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBMovie>

    @GET("tmdb/genre/movie/list")
    suspend fun movieGenres(): TMDBGenreList

    @GET("tmdb/movie/{id}/similar")
    suspend fun similarMovies(
        @Path("id") id: Int,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBMovie>

    @GET("tmdb/movie/{id}/watch/providers")
    suspend fun movieWatchProviders(@Path("id") id: Int): TMDBWatchProviders

    // TV Shows
    @GET("tmdb/trending/tv/week")
    suspend fun trendingTV(
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBTVShow>

    @GET("tmdb/tv/popular")
    suspend fun popularTV(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBTVShow>

    @GET("tmdb/tv/{id}")
    suspend fun tvDetails(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
        @Query("append_to_response") append: String = "recommendations,external_ids,watch/providers,images",
        @Query("include_image_language") includeImageLanguage: String = "null",
    ): JsonObject

    @GET("tmdb/tv/{id}")
    suspend fun tvSimple(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): TMDBTVShow

    @GET("tmdb/tv/{id}/videos")
    suspend fun tvVideos(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): JsonObject

    @GET("tmdb/tv/{id}/credits")
    suspend fun tvCredits(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): JsonObject

    @GET("tmdb/search/tv")
    suspend fun searchTV(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBTVShow>

    @GET("tmdb/discover/tv")
    suspend fun discoverTV(
        @Query("with_genres") genres: String? = null,
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("vote_count.gte") minVotes: Int? = null,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBTVShow>

    @GET("tmdb/genre/tv/list")
    suspend fun tvGenres(): TMDBGenreList

    @GET("tmdb/tv/{id}/similar")
    suspend fun similarTV(
        @Path("id") id: Int,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBTVShow>

    @GET("tmdb/tv/{id}/season/{season}")
    suspend fun seasonDetails(
        @Path("id") id: Int,
        @Path("season") season: Int,
    ): JsonObject

    @GET("tmdb/tv/{id}/watch/providers")
    suspend fun tvWatchProviders(@Path("id") id: Int): TMDBWatchProviders

    @GET("tmdb/search/person")
    suspend fun searchPerson(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
    ): TMDBPaginated<TMDBPerson>

    @GET("tmdb/tv/{id}/season/{season}")
    suspend fun seasonDetailsTyped(
        @Path("id") id: Int,
        @Path("season") season: Int,
        @Query("language") language: String = "ar",
    ): TMDBSeasonDetails

    @GET("tmdb/tv/{id}/season/{season}/episode/{episode}")
    suspend fun episodeDetails2(
        @Path("id") id: Int,
        @Path("season") season: Int,
        @Path("episode") episode: Int,
    ): JsonObject

    @GET("tmdb/tv/{id}/season/{season}/episode/{episode}/external_ids")
    suspend fun episodeExternalIds(
        @Path("id") id: Int,
        @Path("season") season: Int,
        @Path("episode") episode: Int,
    ): TMDBExternalIds

    @GET("tmdb/person/{id}/combined_credits")
    suspend fun personCombinedCredits(@Path("id") personId: Int): TMDBPersonCredits

    @GET("tmdb/person/{id}")
    suspend fun personDetails(
        @Path("id") id: Int,
        @Query("language") language: String = "ar",
    ): TMDBPersonDetails

    @GET("tmdb/person/{id}/images")
    suspend fun personImages(@Path("id") id: Int): TMDBImageCollection

    @GET("tmdb/trending/person/week")
    suspend fun trendingPeople(
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBPerson>

    @GET("tmdb/person/popular")
    suspend fun popularPeople(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "ar",
    ): TMDBPaginated<TMDBPerson>



    @GET("tmdb/movie/{id}/images")
    suspend fun movieImages(
        @Path("id") id: Int,
    ): TMDBImageCollection

    @GET("tmdb/tv/{id}/images")
    suspend fun tvImages(
        @Path("id") id: Int,
    ): TMDBImageCollection

    @GET("tmdb/tv/{id}/season/{season}/episode/{episode}/images")
    suspend fun episodeImages(
        @Path("id") id: Int,
        @Path("season") season: Int,
        @Path("episode") episode: Int,
    ): TMDBImageCollection

    @GET("tmdb/tv/{id}/season/{season}/images")
    suspend fun seasonImages(
        @Path("id") id: Int,
        @Path("season") season: Int,
    ): TMDBImageCollection
}
