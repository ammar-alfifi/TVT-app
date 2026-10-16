package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.Serializable

/**
 * `/api/db/v1/titles?ids=…` — the batched answer of the aggregated IMDb statistics store (Cloudflare
 * D1). [invalid] lists the ids the store rejected outright; an id that is absent from [results] is
 * likewise unrecognised. Every field is nullable/tolerant because the store evolves independently of
 * the app and the converter runs with `ignoreUnknownKeys = true`.
 */
@Serializable
data class DbTitlesResponse(
    val count: Int? = null,
    val invalid: List<String> = emptyList(),
    val results: List<DbTitleItem> = emptyList(),
)

/**
 * One title's stats from `/api/db/v1/titles` or `/api/db/v1/title/{id}`. Only [id] is guaranteed:
 * episodes add [kind]/[series]/[resolvedId], an unscored title carries `stats.imdb == null` plus
 * [reason] (`"awaiting_votes"` | `"unavailable"`), [stale] marks a value the store could not refresh,
 * [provisional] marks a value it holds from a weaker source, and [ttl] is the seconds for which the
 * client may cache the answer before asking again.
 */
@Serializable
data class DbTitleItem(
    val id: String = "",
    val kind: String? = null,
    val series: DbSeriesRef? = null,
    val resolvedId: String? = null,
    val stats: DbStats? = null,
    val ttl: Long? = null,
    val reason: String? = null,
    val stale: Boolean? = null,
    val provisional: Boolean? = null,
)

/**
 * `/api/db/v1/season/{series}/{season}` — one whole season's episode ratings from the aggregated IMDb
 * statistics store, in a single request. Every field is nullable/tolerant because the store evolves
 * independently of the app and the converter runs with `ignoreUnknownKeys = true`. [ttl] is the
 * season-wide fallback; each [DbEpisodeItem] may carry its own. The response is always served with
 * `cache-control: no-store` (the store itself is the cache), so the client honours the published
 * `ttl` instead of a long HTTP cache.
 */
@Serializable
data class DbSeasonResponse(
    val series: String? = null,
    val season: Int? = null,
    val count: Int? = null,
    val live: Boolean? = null,
    val ttl: Long? = null,
    val episodes: List<DbEpisodeItem> = emptyList(),
)

/**
 * One episode within a [DbSeasonResponse]. [episode] may be `0` for a special IMDb lists as such and
 * is treated like any other number. `stats.imdb == null` means the store holds no score yet, so the
 * episode must not be cached; [provisional] flags a value the store holds from a weaker source.
 */
@Serializable
data class DbEpisodeItem(
    val episode: Int? = null,
    val id: String? = null,
    val kind: String? = null,
    val series: DbSeriesRef? = null,
    val stats: DbStats? = null,
    val ttl: Long? = null,
)

/** An episode's parent series + coordinates (`tt0903747:5:14` → series `tt0903747`, S5E14). */
@Serializable
data class DbSeriesRef(
    val id: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
)

@Serializable
data class DbStats(
    val imdb: DbImdbStats? = null,
)

/** The IMDb block; a null [rating] means the store holds no score for the title yet. */
@Serializable
data class DbImdbStats(
    val rating: Double? = null,
    val votes: Int? = null,
    val confidence: String? = null,
    val asOf: String? = null,
    val source: String? = null,
    val tier: String? = null,
    val stale: Boolean? = null,
    val provisional: Boolean? = null,
)

/**
 * `/api/db/v1/top?by=…` — the store's global ranking: at most [limit] titles ordered by the
 * requested key (`votes` → most voted, `rating` → best rated) among the titles carrying at least
 * [min] IMDb votes (server-side nomination, applied before the answer is assembled). [asOf] is the
 * snapshot date behind the ordering. Every field is nullable/tolerant because the store evolves
 * independently of the app and the converter runs with `ignoreUnknownKeys = true`.
 */
@Serializable
data class DbTopResponse(
    val by: String? = null,
    val limit: Int? = null,
    val count: Int? = null,
    val min: Int? = null,
    val asOf: String? = null,
    val items: List<DbTopItem> = emptyList(),
)

/**
 * One row of a [DbTopResponse]. [id] and [rank] are the ordering spine; [rating]/[votes] echo the
 * score behind the rank, while [tier]/[confidence]/[stale]/[provisional] carry the store's quality
 * marks exactly as published (never re-interpreted client-side).
 */
@Serializable
data class DbTopItem(
    val id: String = "",
    val rank: Int? = null,
    val rating: Double? = null,
    val votes: Int? = null,
    val tier: String? = null,
    val confidence: String? = null,
    val stale: Boolean? = null,
    val provisional: Boolean? = null,
)
