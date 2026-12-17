package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState

/**
 * The series' regular-spine episode total: sum of season > 0 counts. Specials (season 0) are
 * never part of it, so an unsealed/special-inclusive TMDB total can never keep protection alive
 * (or mark the series unfinished) after the regular run is complete. A series with no regular
 * season data falls back to TMDB's total minus its specials count; 0 means unknown.
 */
internal fun MediaDetails.regularEpisodeTotal(): Int {
    val regular = seasons.filter { it.seasonNumber > 0 }
    val regularSum = regular.sumOf { it.episodeCount.coerceAtLeast(0) }
    val specials = seasons.firstOrNull { it.seasonNumber == 0 }?.episodeCount?.coerceAtLeast(0) ?: 0
    val total = numberOfEpisodes?.takeIf { it > 0 }
    // Raw TMDB `number_of_episodes` includes specials when it equals regular + specials;
    // normalised documents already exclude them, so equal totals are trusted as they are.
    return when {
        regularSum > 0 && total == null -> regularSum
        regularSum > 0 && specials > 0 && total == regularSum + specials -> regularSum
        regularSum > 0 -> total ?: regularSum
        total != null -> (total - specials).coerceAtLeast(0)
        else -> 0
    }
}

/** Everything the details screen renders, derived from the cached aggregate + personal state. */
data class DetailsUiState(
    val mediaType: String = "movie",
    val mediaId: Long = 0L,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: Boolean = false,
    val details: MediaDetails? = null,
    val userState: UserMediaState? = null,
    /** episodeStates[season][episode] — O(1) lookup while rendering the episode list. */
    val episodeStates: Map<Int, Map<Int, EpisodeWatchState>> = emptyMap(),
    val seasons: Map<Int, SeasonDetails> = emptyMap(),
    val selectedSeason: Int? = null,
    val seasonLoading: Boolean = false,
    /**
     * The selected season could not be loaded at all (no cache, network down). Shown as an
     * inline error with a retry instead of an empty season silently drawing nothing.
     */
    val seasonError: Boolean = false,
    /** episodeRatings[season][episode] — IMDb first (MODIFICATIONS §1). */
    val episodeRatings: Map<Int, Map<Int, RatingValue>> = emptyMap(),
    /**
     * Seasons whose IMDb episode ratings the network could not answer. Published only from the
     * request path (a stored season still paints), and cleared only by a successful re-request.
     */
    val episodeRatingsFailedSeasons: Set<Int> = emptySet(),
    /** IMDb parents guide, or null when unavailable (falls back to the external IMDb link). */
    val parentsGuide: ParentsGuide? = null,
    val parentsGuideImdbId: String? = null,
    /** True when an adult-flagged title is opened while the adult filter is on (MODIFICATIONS §5.3). */
    val blocked: Boolean = false,
    /** Custom artwork for this title, or null while it uses its TMDB poster. */
    val customPosterUrl: String? = null,
    /** The local «include donghua» setting, for the anime classification on this screen. */
    val includeDonghuaInAnime: Boolean = false,
    /** TMDB posters offered by the artwork picker. */
    val posterChoices: List<ImageChoice> = emptyList(),
    val posterChoicesLoading: Boolean = false,
    val posterChoicesFailed: Boolean = false,
    /** A bulk series completion is downloading its seasons and writing their episodes. */
    val bulkWorking: Boolean = false,
    val bulkDone: Int = 0,
    val bulkTotal: Int = 0,
    /** True while [bulkWorking] is clearing an existing completion instead of creating one. */
    val bulkUncompleting: Boolean = false,
    /**
     * The episode whose rating sheet is open: set by the post-watch prompt or by the row's menu.
     * Null when no sheet is shown.
     */
    val ratingSheetEpisode: EpisodeItem? = null,
    /** The title's own feedback sheet (rating, favorite flag and review), opened from the hero. */
    val titleRatingOpen: Boolean = false,
    /**
     * Watched/total episodes across the loaded seasons, for the header stats line.
     *
     * Stored, not a getter: it used to scan every watched episode on every read, and the header
     * reads it on every frame of a scroll.
     */
    val watchedEpisodes: Int = 0,
    /**
     * The episode to offer next; null for a series nobody started and for a finished one.
     *
     * Stored, not a getter: the resume scan walks every season's states, and the next-up card reads
     * it on every frame of a scroll.
     */
    val nextUp: NextUp? = null,
    /**
     * A series whose every episode is watched is watched even if its own flag was never written
     * (an import or a seed can produce that). The header action then agrees with the progress.
     */
    val effectivelyWatched: Boolean = false,
    /** Watched/total/remaining for the **selected** season only — the one on screen. */
    val selectedSeasonProgress: SeasonProgress? = null,
    /**
     * Spoiler protection as resolved for this title (per-series choice over the global
     * preference, behind the started and finished gates) — written only by the ViewModel,
     * read by every spoiler branch on this screen so no composable re-derives it.
     */
    val spoilerProtection: Boolean = false,
    /**
     * The visual-only scope: stills and overviews of unwatched episodes. Always at least the
     * full scope's reach — equal to [spoilerProtection] normally, and the *only* scope active
     * while the next unwatched episode has not aired yet, where scores and hero art stay visible.
     */
    val spoilerVisualProtection: Boolean = false,
    /** This series' own choice, or null while it follows the global preference. */
    val spoilerOverride: Boolean? = null,
) {

    val isSeries: Boolean get() = details?.isSeries == true

    val watchlist: Boolean get() = userState?.isInWatchlist == true

    val watched: Boolean get() = userState?.isWatched == true

    val liked: Boolean get() = userState?.isLiked == true

    val userRating: Double? get() = userState?.userRating

    /**
     * Watched episodes measured against the completion total: regular seasons only
     * (season > 0 — specials stay out of the sealed total) and, where a spine is known,
     * only numbers inside it. Counting every watched row let specials and orphans finish
     * a series with regular episodes still unwatched.
     */
    private fun countedWatchedEpisodes(): Int = episodeStates.entries
        .filter { (season, _) -> season > 0 }
        .sumOf { (season, states) ->
            val spine = seasons[season]?.numbers?.takeIf { it.isNotEmpty() }
                ?: details?.seasons?.firstOrNull { it.seasonNumber == season }
                    ?.numbers?.takeIf { it.isNotEmpty() }
            if (spine == null) {
                states.values.count { it.isWatched }
            } else {
                val spineSet = spine.toSet()
                states.count { (number, state) -> state.isWatched && number in spineSet }
            }
        }

    /**
     * Recomputes the four derived values from the data they actually depend on.
     *
     * One place, called from the ViewModel on every state write — never from a composable. The
     * identity is kept when nothing changed so `StateFlow` still drops the equal emission.
     */
    fun withDerived(): DetailsUiState {
        val watchedCount = countedWatchedEpisodes()
        val total = details?.regularEpisodeTotal() ?: 0
        val resume = if (isSeries && watchedCount > 0) {
            details?.let { EpisodeResume.nextUp(it.seasons, episodeStates, seasons) }
        } else {
            null
        }
        val progress = selectedSeason?.let { number ->
            val loaded = seasons[number]
            // Orphans (rows outside the spine) are shown by their number but never counted as
            // episodes of the season: the spine is what progress and completion mean.
            val episodes = loaded?.episodes?.filter {
                loaded.numbers.isEmpty() || it.episodeNumber in loaded.numbers
            }
            if (episodes.isNullOrEmpty()) {
                null
            } else {
                DetailsInsights.seasonProgress(episodes, episodeStates, number)
            }
        }
        val done = watched || (isSeries && total > 0 && watchedCount >= total)
        val before = Derived(watchedEpisodes, nextUp, effectivelyWatched, selectedSeasonProgress)
        val after = Derived(watchedCount, resume, done, progress)
        // Keeping the identity when nothing changed lets StateFlow drop the equal emission.
        return if (before == after) {
            this
        } else {
            copy(
                watchedEpisodes = after.watched,
                nextUp = after.nextUp,
                effectivelyWatched = after.done,
                selectedSeasonProgress = after.progress,
            )
        }
    }

    /** The four derived values as one comparable unit. */
    private data class Derived(
        val watched: Int,
        val nextUp: NextUp?,
        val done: Boolean,
        val progress: SeasonProgress?,
    )
}

/** Detached snapshot of the aggregate, used for the personal-action writes and "add to list". */
internal fun MediaDetails.toSummary(): MediaSummary = MediaSummary(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    originalTitle = originalTitle,
    posterPath = posterPath,
    backdropPath = backdropPath,
    overview = overview,
    releaseDate = releaseDate,
    imdbRating = imdbRating?.rating,
    ratingSource = imdbRating?.let { RatingSource.IMDB },
    genreIds = genres.map { it.id },
    runtimeMinutes = runtime,
    originCountries = originCountries,
    originalLanguage = originalLanguage,
)
