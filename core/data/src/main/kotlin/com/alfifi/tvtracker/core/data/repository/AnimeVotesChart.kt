package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.AnimeClassification
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * The Anime category's most-voted series chart, built from TMDB's own vote order.
 *
 * One canonical query shared by the explore row and its «عرض الكل» drill-down: the local IMDb
 * seed holds no anime, so both surfaces ask the same two scopes of the anime predicate
 * (`original_language=ja` and `origin_country=JP`) in vote-count order, merge them by TMDB vote
 * count, and de-duplicate by TMDB id. [allowPartialFailure] lets the row keep one side when the
 * other side fails; the drill-down surfaces a failure instead of storing a half-empty page.
 */
internal suspend fun TmdbApi.animeMostVotedPage(
    page: Int,
    language: String = TmdbLanguage.title,
    allowPartialFailure: Boolean = false,
): TmdbPagedResponse? {
    val outcomes = coroutineScope {
        ANIME_ORIGIN_QUERIES.map { (originalLanguage, originCountry) ->
            async {
                runCatchingCancellable {
                    discover(
                        kind = MediaKind.SERIES.raw,
                        language = language,
                        page = page,
                        sortBy = ANIME_VOTES_SORT,
                        withGenres = AnimeClassification.ANIMATION_GENRE_ID.toString(),
                        withOriginalLanguage = originalLanguage,
                        withOriginCountry = originCountry,
                        voteCountGte = MIN_ANIME_CHART_VOTES,
                    )
                }
            }
        }.awaitAll()
    }
    val failures = outcomes.mapNotNull { it.exceptionOrNull() }
    val responses = outcomes.mapNotNull { it.getOrNull() }
    if (responses.isEmpty()) {
        if (failures.isNotEmpty() && !allowPartialFailure) throw failures.first()
        return null
    }
    val merged = responses
        .flatMap { it.results }
        .filterNot { it.adult == true }
        .distinctBy { it.id }
        .sortedByDescending { it.voteCount ?: 0 }
    return TmdbPagedResponse(
        page = page,
        results = merged,
        totalPages = responses.mapNotNull { it.totalPages }.maxOrNull(),
        totalResults = responses.sumOf { it.totalResults ?: 0 },
    )
}

private val ANIME_ORIGIN_QUERIES = listOf("ja" to null, null to "JP")

/** TMDB's own vote order — the Anime tab's most-voted chart (ordering key only). */
private const val ANIME_VOTES_SORT = "vote_count.desc"

/** Vote floor keeping the Anime tab's most-voted chart to genuinely voted-for titles. */
private const val MIN_ANIME_CHART_VOTES = 500
