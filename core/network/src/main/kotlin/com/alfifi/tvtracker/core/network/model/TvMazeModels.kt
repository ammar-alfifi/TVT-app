package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `/tvmaze/lookup/shows` and `/tvmaze/singlesearch/shows`. */
@Serializable
data class TvMazeShowDto(
    val id: Long,
    val name: String? = null,
    val url: String? = null,
)

/** One entry of `/tvmaze/shows/{id}/cast`. */
@Serializable
data class TvMazeCastDto(
    val person: TvMazePersonDto,
    val character: TvMazeCharacterDto,
)

@Serializable
data class TvMazePersonDto(
    val id: Long,
    val name: String? = null,
    val image: TvMazeImageDto? = null,
    val externals: TvMazeExternalsDto? = null,
)

@Serializable
data class TvMazeCharacterDto(
    val id: Long,
    val name: String? = null,
    val image: TvMazeImageDto? = null,
)

@Serializable
data class TvMazeImageDto(
    val medium: String? = null,
    val original: String? = null,
)

@Serializable
data class TvMazeExternalsDto(
    val imdb: String? = null,
    @SerialName("thetvdb") val tvdb: Long? = null,
)
