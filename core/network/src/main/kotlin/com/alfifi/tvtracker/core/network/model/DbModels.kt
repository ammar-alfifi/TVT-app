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
