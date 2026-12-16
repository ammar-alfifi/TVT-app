package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.format.RatingFormat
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

    /**
     * Episodes per IMDb score bucket (`1..10`); index 0 is score 1, index 9 is score 10.
     *
     * Only spine numbers count (a sealed season's), mirroring the cells that draw them: an
     * orphan score outside the spine must not move a bucket the grid never shows. Non-finite
     * values are skipped rather than crashing `roundToInt`.
     */
    fun ratingHistogram(
        seasons: List<SeasonSummary>,
        ratings: Map<Int, Map<Int, RatingValue>>,
    ): List<Int> {
        val buckets = MutableList(RATING_BUCKETS) { 0 }
        seasons.filter { it.seasonNumber > 0 }.forEach { season ->
            val spine = season.numbers.takeIf { it.isNotEmpty() }?.toSet()
            ratings[season.seasonNumber].orEmpty().forEach { (number, rating) ->
                if (spine != null && number !in spine) return@forEach
                if (!rating.value.isFinite()) return@forEach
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
            // Spine-filtered like the histogram: orphan scores outside the season's numbers
            // have no cell, so they must not move the average the title prints.
            val spine = season.numbers.takeIf { it.isNotEmpty() }?.toSet()
            val values = ratings[season.seasonNumber].orEmpty()
                .entries
                .filter { (number, rating) ->
                    (spine == null || number in spine) && rating.value.isFinite()
                }
                .map { it.value }
            if (values.isEmpty()) return@mapNotNull null
            SeasonRatingPoint(
                seasonNumber = season.seasonNumber,
                average = values.sumOf { it.value } / values.size,
                episodeCount = values.size,
            )
        }

    /**
     * The owner's own season averages, for the share chart's «my ratings» source: the seasons
     * they rated at least one episode in, spine-filtered like [seasonRatingAverages].
     */
    fun seasonUserRatingAverages(
        seasons: List<SeasonSummary>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): List<SeasonRatingPoint> = seasons
        .filter { it.seasonNumber > 0 }
        .sortedBy { it.seasonNumber }
        .mapNotNull { season ->
            val spine = season.numbers.takeIf { it.isNotEmpty() }?.toSet()
            val values = states[season.seasonNumber].orEmpty().entries
                .filter { (number, state) ->
                    (spine == null || number in spine) &&
                        (state.userRating?.takeIf { it.isFinite() && it > 0.0 } != null)
                }
                .mapNotNull { (_, state) -> state.userRating }
            if (values.isEmpty()) return@mapNotNull null
            SeasonRatingPoint(
                seasonNumber = season.seasonNumber,
                average = values.sumOf { it } / values.size,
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

/** The headline numbers under a series' ratings-chart header (see [ShareInsights.chartStats]). */
data class ShareChartStats(
    val overallAverage: Double,
    val bestSeasonNumber: Int,
    val bestSeasonAverage: Double,
    val ratedEpisodes: Int,
    val myAverage: Double?,
)

/**
 * The share payload derivations: the public link, the text every exit carries, and
 * the card's file name. Split from [DetailsInsights] so both objects stay reviewable;
 * they share its pure-function rule.
 */
object ShareInsights {

    /** Public page used when sharing a title (TMDB is the app's metadata source). */
    fun shareLink(details: MediaDetails): String {
        val path = if (details.isSeries) "tv" else "movie"
        return "https://www.themoviedb.org/$path/${details.mediaId}"
    }

    /**
     * The text payload every share exit carries: the title and its original title, the
     * caller-built meta line (type, year, genres, scale), the owner's own verdict — my
     * rating, IMDb's, the watched badge, the review — and the link last. A bare URL used
     * to be the whole message, which reads as noise in a chat the recipient never asked
     * for; the labels arrive already localised, the order and the omissions live here.
     */
    fun shareText(
        details: MediaDetails,
        link: String,
        metaLine: String,
        userRating: Double?,
        review: String?,
        watched: Boolean,
        myRatingFormat: String,
        imdbFormat: String,
        watchedLabel: String,
        showImdbScore: Boolean = true,
        likedLabel: String? = null,
        progressLabel: String? = null,
    ): String = buildList {
        add(details.title)
        val original = details.originalTitle?.trim()
        if (!original.isNullOrEmpty() && !original.equals(details.title.trim(), ignoreCase = true)) {
            add(original)
        }
        metaLine.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
        userRating?.takeIf { it.isFinite() }?.let {
            add(myRatingFormat.format(RatingFormat.oneDecimal(it)))
        }
        if (showImdbScore) {
            details.imdbRating?.rating?.takeIf { it.isFinite() && it > 0.0 }?.let {
                add(imdbFormat.format(RatingFormat.oneDecimal(it)))
            }
        }
        if (watched) add(watchedLabel)
        likedLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        progressLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        review?.trim()?.takeIf { it.isNotEmpty() }?.let { add("“$it”") }
        add(link)
    }.filter { it.isNotBlank() }.joinToString("\n")

    /**
     * The card's body line, in the owner's voice first: my review, then the title's tagline,
     * then its overview. The first non-blank wins — a card that stacked all three would be a
     * synopsis leaflet, not a recommendation.
     */
    fun cardBodyText(review: String?, tagline: String?, overview: String?): String? =
        listOf(review, tagline, overview)
            .firstNotNullOfOrNull { it?.trim()?.takeIf { text -> text.isNotEmpty() } }

    /** True when [cardBodyText] would quote the owner rather than the title's own words. */
    fun isOwnReview(review: String?): Boolean = !review.isNullOrBlank()

    /** My average over the episodes I rated myself; null when I rated none. */
    fun userEpisodeAverage(
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): Double? {
        val values = states.values.flatMap { it.values }
            .mapNotNull { it.userRating?.takeIf { rating -> rating.isFinite() && rating > 0.0 } }
        return values.takeIf { it.isNotEmpty() }?.let { it.sumOf { rating -> rating } / it.size }
    }

    /**
     * The chart card's headline numbers, derived once here so the card and its height agree:
     * the episode-count-weighted average, the best season, how many episodes carry a score,
     * and my own average when I rated episodes. Null for a series with no rated season.
     */
    fun chartStats(
        seasonPoints: List<SeasonRatingPoint>,
        states: Map<Int, Map<Int, EpisodeWatchState>>,
    ): ShareChartStats? {
        val best = seasonPoints.maxByOrNull { it.average } ?: return null
        val ratedEpisodes = seasonPoints.sumOf { it.episodeCount }
        val weighted = seasonPoints.sumOf { it.average * it.episodeCount }
        return ShareChartStats(
            overallAverage = if (ratedEpisodes > 0) weighted / ratedEpisodes else best.average,
            bestSeasonNumber = best.seasonNumber,
            bestSeasonAverage = best.average,
            ratedEpisodes = ratedEpisodes,
            myAverage = userEpisodeAverage(states),
        )
    }

    /**
     * Watched fraction for the progress strip: null until the owner watched something and the
     * series total is known — a strip at zero (or against an invented total) would lie.
     */
    fun watchedFraction(watched: Int, total: Int?): Float? {
        if (watched <= 0 || total == null || total <= 0) return null
        return (watched.toFloat() / total).coerceIn(0f, 1f)
    }

    /**
     * Cache/gallery file name for a title's share card: the title slugified to letters,
     * digits and single dashes (Arabic titles keep their letters — and their vowel marks,
     * so «العرّاب» does not come out as «العر-اب»), falling back to a neutral name when
     * the title is all punctuation.
     */
    fun shareFileName(details: MediaDetails): String {
        val slug = buildString {
            var dashed = false
            for (char in details.title.trim()) {
                if (char.isLetterOrDigit() || char == '_' || char.isMark()) {
                    append(char)
                    dashed = false
                } else if (!dashed && isNotEmpty()) {
                    append('-')
                    dashed = true
                }
            }
        }.trim('-').take(SHARE_FILE_NAME_LIMIT).trim('-')
        return "${slug.ifEmpty { FALLBACK_SHARE_FILE }}-card.png"
    }

    /** Arabic vowel marks (shadda, tanwin) ride along with their base letter. */
    private fun Char.isMark(): Boolean =
        category == CharCategory.NON_SPACING_MARK ||
            category == CharCategory.COMBINING_SPACING_MARK ||
            category == CharCategory.ENCLOSING_MARK

    private const val SHARE_FILE_NAME_LIMIT = 40
    private const val FALLBACK_SHARE_FILE = "media"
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
     * between two absolute gates. The started gate: an unstarted series is never protected,
     * whatever was chosen, because there is nothing of the user's yet to protect it from. The
     * finished gate: a series whose regular run is complete is never protected either, because
     * there is nothing left in the run to spoil. Both counts measure the regular spine only —
     * [watchedEpisodes] is the counted regular watched count and [totalEpisodes] the sealed
     * regular total — so specials (season 0) are in neither number: unwatched specials can
     * neither start protection nor keep it alive after the regular run is finished. An unknown
     * total (0) never closes the finished gate.
     */
    fun effectiveSpoilerProtection(
        global: Boolean,
        override: Boolean?,
        watchedEpisodes: Int,
        totalEpisodes: Int,
    ): Boolean = watchedEpisodes > 0 &&
        (totalEpisodes <= 0 || watchedEpisodes < totalEpisodes) &&
        (override ?: global)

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
        loadedNumbers: List<Int> = emptyList(),
    ): Boolean {
        // Before the seal, the loaded season's real numbers outrank the summary's dense
        // 1..N fallback, which would never match an offset season's stored states; a
        // sealed summary always wins over a possibly partial loaded list.
        val numbers = if (summary.numbers.isEmpty()) {
            loadedNumbers.ifEmpty { summary.effectiveNumbers }
        } else {
            summary.effectiveNumbers
        }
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
