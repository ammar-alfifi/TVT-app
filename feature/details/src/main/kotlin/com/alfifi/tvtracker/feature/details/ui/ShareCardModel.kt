package com.alfifi.tvtracker.feature.details.ui

import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint

/** The star-and-score line both share cards print; [votes] only applies to the public IMDb score. */
internal data class ShareCardScore(
    val value: Double,
    val votes: Int? = null,
)

/**
 * The pure decisions behind the share card's ratings source: which source can draw, which
 * scores it draws, and which score the card headlines. All of them are guarded so a missing,
 * zero or non-finite score never leaks the other source's numbers into an export.
 */
internal object ShareCardModel {

    /** Picks the requested source when it has ratings, otherwise whichever source can draw. */
    fun resolveSource(
        requested: ShareRatingsSource,
        publicAvailable: Boolean,
        mineAvailable: Boolean,
    ): ShareRatingsSource = when {
        requested == ShareRatingsSource.MINE && mineAvailable -> ShareRatingsSource.MINE
        publicAvailable -> ShareRatingsSource.PUBLIC
        mineAvailable -> ShareRatingsSource.MINE
        else -> ShareRatingsSource.PUBLIC
    }

    /** The positive, finite episode scores the chart draws for the chosen source. */
    fun ratings(
        source: ShareRatingsSource,
        publicRatings: Map<Int, Map<Int, RatingValue>>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): Map<Int, Map<Int, Double>> = if (source == ShareRatingsSource.MINE) {
        states.mapNotNull { (season, episodes) ->
            episodes.mapNotNull { (number, state) ->
                state.userRating
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?.let { number to it }
            }.toMap().takeIf { it.isNotEmpty() }?.let { season to it }
        }.toMap()
    } else {
        publicRatings.mapNotNull { (season, episodes) ->
            episodes.mapNotNull { (number, rating) ->
                rating.value
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.let { number to it }
            }.toMap().takeIf { it.isNotEmpty() }?.let { season to it }
        }.toMap()
    }

    /**
     * The score on the card's headline row. Public mode keeps IMDb's score and votes; my mode
     * shows my title rating, or my episode average when the title itself is unrated, and never
     * falls back to IMDb's score. Null when the chosen source has nothing to print.
     */
    fun headerScore(
        details: MediaDetails,
        titleRating: Double?,
        episodePoints: List<SeasonRatingPoint>,
        source: ShareRatingsSource,
    ): ShareCardScore? = if (source == ShareRatingsSource.PUBLIC) {
        val imdb = details.imdbRating?.takeIf { it.rating.isFinite() && it.rating > 0.0 }
        imdb?.let { ShareCardScore(value = it.rating, votes = it.votes) }
    } else {
        val mine = titleRating?.takeIf { it.isFinite() && it > 0.0 }
            ?: episodePoints.weightedAverage()
        mine?.let { ShareCardScore(value = it) }
    }

    /** The first textless poster (no baked-in logo) in the alternatives, if any. */
    fun textlessPoster(choices: List<ImageChoice>): ImageChoice? =
        choices.firstOrNull { it.isTextless }

    /** Episode-count weighted mean of the drawn season points; null when none are valid. */
    private fun List<SeasonRatingPoint>.weightedAverage(): Double? {
        val valid = filter { point ->
            point.average.isFinite() && point.average > 0.0 && point.episodeCount > 0
        }
        val episodes = valid.sumOf { it.episodeCount }
        if (episodes <= 0) return null
        val total = valid.sumOf { it.average * it.episodeCount }
        return total.takeIf { it.isFinite() }?.div(episodes)
    }
}
