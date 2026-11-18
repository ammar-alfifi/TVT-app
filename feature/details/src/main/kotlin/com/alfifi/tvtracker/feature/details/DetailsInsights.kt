package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.CrewMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.VideoItem
import java.util.Locale
import kotlin.math.roundToInt

/** One point on the "quality over time" chart. */
data class SeasonRatingPoint(
    val seasonNumber: Int,
    val average: Double,
    val episodeCount: Int,
)

/** One rated episode on a season's rating curve. */
data class EpisodeRatingPoint(
    val episodeNumber: Int,
    val rating: Double,
)

/** A season's rated episodes plus their average. */
data class SeasonRatingSummary(
    val points: List<EpisodeRatingPoint>,
    val average: Double,
)

/** Watched/remaining counters for one season, computed from the live episode state. */
data class SeasonProgress(
    val watched: Int,
    val total: Int,
    val minutesLeft: Int,
    /** True when some remaining episode has no runtime, so [minutesLeft] is a lower bound. */
    val partial: Boolean = false,
) {
    val fraction: Float get() = if (total > 0) watched.toFloat() / total else 0f
}

/**
 * Details-screen analytics that are derived purely from data the app already has. Keeping them
 * outside the composables makes them unit-testable and keeps the UI free of arithmetic.
 */
object DetailsInsights {

    /** Episodes per IMDb score bucket (`1..10`); index 0 is score 1, index 9 is score 10. */
    fun ratingHistogram(ratings: Map<Int, Map<Int, RatingValue>>): List<Int> {
        val buckets = MutableList(RATING_BUCKETS) { 0 }
        ratings.values.forEach { season ->
            season.values.forEach { rating ->
                val index = rating.value.roundToInt().coerceIn(1, RATING_BUCKETS) - 1
                buckets[index]++
            }
        }
        return buckets
    }

    /**
     * Season averages over the episode ratings that are known. Seasons without any rated episode
     * are omitted — a gap is honest, a fabricated zero is not.
     */
    fun seasonRatingAverages(
        seasons: List<SeasonSummary>,
        ratings: Map<Int, Map<Int, RatingValue>>,
    ): List<SeasonRatingPoint> = seasons
        .filter { it.seasonNumber > 0 }
        .sortedBy { it.seasonNumber }
        .mapNotNull { season ->
            val values = ratings[season.seasonNumber]?.values.orEmpty()
            if (values.isEmpty()) return@mapNotNull null
            SeasonRatingPoint(
                seasonNumber = season.seasonNumber,
                average = values.sumOf { it.value } / values.size,
                episodeCount = values.size,
            )
        }

    /**
     * A season's episode scores sorted by episode number, with their average.
     * Unknown scores are skipped; a season without any score returns null rather than a fake zero.
     */
    fun seasonRatingSummary(ratings: Map<Int, RatingValue>): SeasonRatingSummary? {
        val points = ratings.entries
            .mapNotNull { (episodeNumber, rating) ->
                rating.value.takeIf { it.isFinite() }?.let { score ->
                    EpisodeRatingPoint(episodeNumber = episodeNumber, rating = score)
                }
            }
            .sortedBy { it.episodeNumber }
        if (points.isEmpty()) return null
        return SeasonRatingSummary(
            points = points,
            average = points.sumOf { it.rating } / points.size,
        )
    }

    /** The watched count, episode count and remaining runtime of [seasonNumber]'s aired episodes. */
    fun seasonProgress(
        episodes: List<EpisodeItem>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        seasonNumber: Int,
    ): SeasonProgress {
        val seasonStates = states[seasonNumber].orEmpty()
        // The card counts only what the user can watch: an announced episode with a future air
        // date is neither progress nor debt — the same aired() rule the mark action applies, so
        // a season caught up with broadcast can actually complete. Undated episodes stay in: a
        // missing air date must not hide a real episode.
        val now = System.currentTimeMillis()
        val aired = episodes.filter { AirTimeFormatter.hasAired(it.airDate, now) }
        val watched = aired.count { seasonStates[it.episodeNumber]?.isWatched == true }
        val remaining = aired.filter { seasonStates[it.episodeNumber]?.isWatched != true }
        return SeasonProgress(
            watched = watched,
            total = aired.size,
            minutesLeft = remaining.sumOf { it.runtime ?: 0 },
            // A missing runtime is not zero minutes; say the number is approximate instead.
            partial = remaining.any { it.runtime == null },
        )
    }

    /** Series creators, or the directing crew for movies (first two distinct people). */
    fun headlinePeople(details: MediaDetails): List<CrewMember> {
        val source = if (details.isSeries && details.creators.isNotEmpty()) {
            details.creators
        } else {
            details.crew.filter { it.job.equals(DIRECTOR, ignoreCase = true) }
        }
        return source.distinctBy { it.personId }.take(2)
    }

    /** The best playable trailer: official trailer, then any trailer, then any teaser/clip. */
    fun trailer(details: MediaDetails): VideoItem? = details.videos
        .sortedWith(
            compareByDescending<VideoItem> { it.type.equals(TRAILER, ignoreCase = true) }
                .thenByDescending { it.official },
        )
        .firstOrNull()

    /** Main cast = billing order under ten, matching the industry's "top billed" convention. */
    fun mainCast(cast: List<CastMember>): List<CastMember> = cast.filter { it.order < MAIN_CAST_LIMIT }

    fun supportingCast(cast: List<CastMember>): List<CastMember> =
        cast.filter { it.order >= MAIN_CAST_LIMIT }

    /** Public page used when sharing a title (TMDB is the app's metadata source). */
    fun shareLink(details: MediaDetails): String {
        val path = if (details.isSeries) "tv" else "movie"
        return "https://www.themoviedb.org/$path/${details.mediaId}"
    }

    /** `2,692,312` → `2.7M`, `5,556` → `5.6K`; the suffixes come from the UI's language. */
    fun formatCompactCount(count: Int, millionSuffix: String, thousandSuffix: String): String = when {
        count >= 1_000_000 -> String.format(
            Locale.US,
            millionSuffix,
            String.format(Locale.US, "%.1f", count / 1_000_000.0),
        )
        count >= 10_000 -> String.format(
            Locale.US,
            thousandSuffix,
            String.format(Locale.US, "%.0f", count / 1_000.0),
        )
        count >= 1_000 -> String.format(
            Locale.US,
            thousandSuffix,
            String.format(Locale.US, "%.1f", count / 1_000.0),
        )
        else -> count.toString()
    }

    /** Season average as `85%`, matching the app's percentage rating scale. */
    fun formatSeasonAverage(average: Double): String =
        String.format(Locale.US, "%.0f%%", average * 10)

    private const val RATING_BUCKETS = 10
    private const val MAIN_CAST_LIMIT = 10
    private const val DIRECTOR = "Director"
    private const val TRAILER = "Trailer"
}
