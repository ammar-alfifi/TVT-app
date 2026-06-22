package com.ammar.tvtracker.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class TVMazeShow(
    val id: Int,
    val name: String? = null,
    val image: TVMazeImage? = null,
    val summary: String? = null,
)
@Serializable
data class TVMazeImage(
    val medium: String? = null,
    val original: String? = null,
)
@Serializable
data class TVMazeCast(
    val person: TVMazePerson? = null,
    val character: TVMazeCharacter? = null,
)
@Serializable
data class TVMazePerson(
    val id: Int,
    val name: String? = null,
    val image: TVMazeImage? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
)
@Serializable
data class TVMazeCharacter(
    val id: Int? = null,
    val name: String? = null,
    val image: TVMazeImage? = null,
)
@Serializable
data class TVMazeEpisode(
    val id: Int,
    val name: String? = null,
    val season: Int? = null,
    val number: Int? = null,
    val image: TVMazeImage? = null,
    val airdate: String? = null,
)
@Serializable
data class TVMazeImageItem(
    val id: Int? = null,
    val type: String? = null,
    val resolutions: TVMazeResolutions? = null,
)
@Serializable
data class TVMazeResolutions(
    val original: TVMazeResolution? = null,
    val medium: TVMazeResolution? = null,
)
@Serializable
data class TVMazeResolution(
    val url: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

interface TVMazeApi {
    @GET("tvmaze/lookup/shows")
    suspend fun lookupShow(@Query("imdb") imdbId: String): TVMazeShow?

    @GET("tvmaze/singlesearch/shows")
    suspend fun searchShow(@Query("q") name: String): TVMazeShow?

    @GET("tvmaze/shows/{id}/cast")
    suspend fun showCast(@Path("id") mazeShowId: Int): List<TVMazeCast>

    @GET("tvmaze/shows/{id}/images")
    suspend fun showImages(@Path("id") mazeShowId: Int): List<TVMazeImageItem>

    @GET("tvmaze/shows/{id}/episodebynumber")
    suspend fun episodeByNumber(
        @Path("id") mazeShowId: Int,
        @Query("season") season: Int,
        @Query("number") number: Int,
    ): TVMazeEpisode?
}
