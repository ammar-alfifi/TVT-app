package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.network.model.ImdbRatingResponse
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What actually lands in `detail_cache` for a title: the raw TMDB payload plus the optional
 * enrichments (IMDb rating, region providers, Watchmode direct links). Keeping the network shapes
 * here means the domain models stay serialization-free.
 */
@Serializable
data class CachedDetailsPayload(
    val details: TmdbDetailsResponse,
    @SerialName("imdb_rating") val imdbRating: ImdbRatingResponse? = null,
    val providers: TmdbTitleWatchProvidersResponse? = null,
    @SerialName("watchmode_links") val watchmodeLinks: Map<String, String> = emptyMap(),
    @SerialName("fetched_at") val fetchedAt: Long,
)
