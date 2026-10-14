package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Lean TV payload used by the notification checker — the Android counterpart of the web's
 * `NotificationManager.fetchTmdbShowMeta()`, which fetches `tv/{id}` and reads the season list,
 * `last_episode_to_air` and `next_episode_to_air` off the default response.
 *
 * Deliberately smaller than [TmdbDetailsResponse]: a check walks every subscription, so it must not
 * drag credits, videos and images along.
 */
@Serializable
data class TmdbShowResponse(
    val id: Long,
    val name: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    val status: String? = null,
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int? = null,
    val seasons: List<TmdbSeasonSummaryDto> = emptyList(),
    @SerialName("last_episode_to_air") val lastEpisodeToAir: TmdbEpisodeToAirDto? = null,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisodeToAirDto? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIdsDto? = null,
)

/** `last_episode_to_air` / `next_episode_to_air` shape of a TV payload. */
@Serializable
data class TmdbEpisodeToAirDto(
    val id: Long = 0,
    val name: String? = null,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
)
