package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.CrewMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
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

    /**
     * The watched count, episode count and remaining runtime of [seasonNumber]'s episodes.
     *
     * Progress and debt follow the marks, not the calendar: an announced episode that the user
     * recorded counts as watched, and one they did not is not owed minutes. The air date stays a
     * display fact (the row warns «لم تُعرض بعد») and only keeps an unwatched future episode out of
     * [SeasonProgress.minutesLeft].
     */
    fun seasonProgress(
        episodes: List<EpisodeItem>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        seasonNumber: Int,
    ): SeasonProgress {
        val seasonStates = states[seasonNumber].orEmpty()
        val watched = episodes.count { seasonStates[it.episodeNumber]?.isWatched == true }
        val remaining = episodes.filter { seasonStates[it.episodeNumber]?.isWatched != true }
        // An episode that has not aired yet is not a debt: it owes no minutes, whatever its runtime.
        val now = System.currentTimeMillis()
        val owed = remaining.filter { AirTimeFormatter.hasAired(it.airDate, now) }
        return SeasonProgress(
            watched = watched,
            total = episodes.size,
            minutesLeft = owed.sumOf { it.runtime ?: 0 },
            // A missing runtime is not zero minutes; say the number is approximate instead.
            partial = owed.any { it.runtime == null },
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

/**
 * The spoiler-protection derivations: pure, and the only place the rich/restricted
 * decision and its replacements are computed.
 */
object SpoilerInsights {
    /**
     * The one spoiler rule for an episode row: still, overview and IMDb score are rich content
     * only when the episode is watched or was deliberately revealed during this visit. Titles,
     * numbers, air dates and runtimes never pass through here — they stay visible by the owner's
     * ruling, so no caller may invent a second gate for them.
     */
    fun isEpisodeRich(
        episode: EpisodeItem,
        states: Map<Int, EpisodeWatchState>,
        revealed: Set<Pair<Int, Int>>,
    ): Boolean =
        states[episode.episodeNumber]?.isWatched == true ||
            (episode.seasonNumber to episode.episodeNumber) in revealed

    /**
     * The one protection decision for a series. A per-series choice beats the global preference,
     * and the started gate is absolute: an unstarted series is never protected, whatever was
     * chosen, because there is nothing of the user's yet to protect it from.
     */
    fun effectiveSpoilerProtection(
        global: Boolean,
        override: Boolean?,
        watchedEpisodes: Int,
    ): Boolean = watchedEpisodes > 0 && (override ?: global)

    /**
     * True while the next unwatched episode has not aired yet.
     *
     * The series badge is not the condition — a returning series may sit between seasons while
     * its next episode is still unannounced, and an ended one may hold a dated special. What
     * narrows the protection to stills and overviews only is the concrete state of the episode
     * waiting to be watched: dated in the future and not yet recorded. An undated or unloaded
     * episode never qualifies — unknown dates keep the full scope.
     */
    fun nextEpisodeUnaired(
        nextUp: NextUp?,
        loadedSeasons: Map<Int, SeasonDetails>,
        now: Long,
    ): Boolean {
        val next = nextUp ?: return false
        val airDate = loadedSeasons[next.seasonNumber]
            ?.episodes
            ?.firstOrNull { it.episodeNumber == next.episodeNumber }
            ?.airDate
        // Compared as an instant, never as a gate: an air date selects a display scope here,
        // it must never decide what the user may record (the season-progress rule).
        val airedAt = AirTimeFormatter.parseAirdate(airDate)
        return airedAt != null && airedAt > now
    }

    /**
     * IMDb episode scores with the unwatched ones removed — the spoiler-safe view of the same
     * map the ratings models draw from. My own ratings are never filtered here: they are built
     * from episode states elsewhere and stay visible even on an unwatched row.
     */
    fun spoilerSafeRatings(
        ratings: Map<Int, Map<Int, RatingValue>>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        revealed: Set<Pair<Int, Int>>,
    ): Map<Int, Map<Int, RatingValue>> = ratings.mapValues { (seasonNumber, seasonRatings) ->
        val seasonStates = states[seasonNumber].orEmpty()
        seasonRatings.filterKeys { episodeNumber ->
            seasonStates[episodeNumber]?.isWatched == true ||
                (seasonNumber to episodeNumber) in revealed
        }
    }

    /**
     * True when every episode on the season's spine is watched — its original overview and
     * community average may show.
     */
    fun isSeasonComplete(
        summary: SeasonSummary,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): Boolean {
        val numbers = summary.effectiveNumbers
        if (numbers.isEmpty()) return false
        val seasonStates = states[summary.seasonNumber].orEmpty()
        return numbers.all { seasonStates[it]?.isWatched == true }
    }

    /**
     * The highest season (specials excluded) holding at least one watched episode — the season
     * the hero borrows its poster from while spoiler protection is on.
     */
    fun currentWatchedSeason(
        details: MediaDetails,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): SeasonSummary? = details.seasons
        .filter { it.seasonNumber > 0 }
        .filter { summary -> states[summary.seasonNumber].orEmpty().values.any { it.isWatched } }
        .maxByOrNull { it.seasonNumber }

    /**
     * The last watched episode among the loaded seasons — the highest (season, episode) pair the
     * user actually saw. [preferredSeason] wins when it has a loaded watched episode; otherwise
     * the highest loaded one stands in, so the hero replacement never reaches for unwatched art.
     */
    fun lastWatchedEpisode(
        loadedSeasons: Collection<SeasonDetails>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
        preferredSeason: Int? = null,
    ): EpisodeItem? {
        val watched = loadedSeasons.flatMap { season ->
            val seasonStates = states[season.seasonNumber].orEmpty()
            season.episodes.filter { seasonStates[it.episodeNumber]?.isWatched == true }
        }
        if (watched.isEmpty()) return null
        val preferred = preferredSeason?.let { number ->
            watched.filter { it.seasonNumber == number }
        }.orEmpty()
        val pool = preferred.ifEmpty { watched }
        return pool.maxWithOrNull(compareBy({ it.seasonNumber }, { it.episodeNumber }))
    }

    /** Watched episodes of one loaded season that carry a still — the media strip's spoiler-safe replacement. */
    fun watchedEpisodeStills(
        season: SeasonDetails?,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): List<EpisodeItem> {
        if (season == null) return emptyList()
        val seasonStates = states[season.seasonNumber].orEmpty()
        return season.episodes.filter { episode ->
            seasonStates[episode.episodeNumber]?.isWatched == true &&
                !episode.stillPath.isNullOrBlank()
        }
    }
}
