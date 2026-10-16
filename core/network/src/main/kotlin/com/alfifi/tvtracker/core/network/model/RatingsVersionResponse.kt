package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.Serializable

/**
 * `https://shownow.pages.dev/ratings/version.json` — the generation timestamp of the published
 * IMDb rating shards (`{"updated": 1791961397324}`). Any cached rating older than this is stale.
 */
@Serializable
data class RatingsVersionResponse(
    val updated: Long = 0L,
)
