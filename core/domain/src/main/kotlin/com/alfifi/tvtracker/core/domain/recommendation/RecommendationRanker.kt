package com.alfifi.tvtracker.core.domain.recommendation

import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.isAnime
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow

// A four-digit ISO year prefix («2026-…» or «2026»); truncated/garbled dates claim no decade.
@Suppress("ReturnCount") // one early exit per malformed shape
private fun isoYear(date: String?): Int? {
    if (date == null || date.length < 4) return null
    if (date.length > 4 && date[4] != '-') return null
    val year = date.take(4)
    return if (year.all { it.isDigit() }) year.toIntOrNull() else null
}

/**
 * Local hybrid ranker: explicit taste first, provider similarity second, quality as a tie-breaker.
 *
 * It deliberately has no model file or remote profile. The user's library is the training data,
 * TMDB supplies candidates, and a small greedy pass keeps the row from becoming fourteen copies
 * of the same genre. Everything here is pure so the ranking can be tested without Android.
 */

@Suppress("TooManyFunctions") // one small step per ranking concern.
object RecommendationRanker {

    fun hasTaste(signals: List<RecommendationSignal>, nowMillis: Long): Boolean =
        confidence(decayedAffinities(signals, nowMillis)) != RecommendationConfidence.COLD

    fun anchors(
        signals: List<RecommendationSignal>,
        kind: MediaKind,
        limit: Int,
        nowMillis: Long,
    ): List<RecommendationSignal> = signals
        .mapNotNull { signal ->
            // The affinity is computed once here; the sort below reads the stored value
            // instead of recomputing the decay inside the comparator.
            if (signal.mediaType != kind.raw) {
                null
            } else {
                decayedAffinity(signal, nowMillis)
                    .takeIf { it >= RecommendationPolicy.MIN_ANCHOR_AFFINITY }
                    ?.let { affinity -> signal to affinity }
            }
        }
        .sortedWith(
            compareByDescending<Pair<RecommendationSignal, Double>> { it.second }
                .thenByDescending { it.first.updatedAt },
        )
        .take(limit.coerceAtLeast(0))
        .map { it.first }

    fun favoriteGenres(
        signals: List<RecommendationSignal>,
        limit: Int,
        nowMillis: Long,
    ): List<Int> = genreWeights(signals, decayedAffinities(signals, nowMillis)).entries
        .filter { it.value > RecommendationPolicy.MIN_GENRE_WEIGHT }
        .sortedWith(compareByDescending<Map.Entry<Int, Double>> { it.value }.thenBy { it.key })
        .take(limit.coerceAtLeast(0))
        .map { it.key }

    /**
     * [includeAnime] lifts the default isolation (ANIME_SUPPORT D2) — only the Anime tab passes
     * it; every other surface ranks with the predicate applied. The old blanket genre-16
     * exclusion is gone: non-Japanese animation ranks like everything else.
     */
    fun rank(
        signals: List<RecommendationSignal>,
        candidates: List<RecommendationCandidate>,
        limit: Int,
        nowMillis: Long,
        includeAnime: Boolean = false,
        includeDonghua: Boolean = false,
    ): RecommendationFeed {
        val profile = TasteProfile.from(signals, nowMillis)
        if (limit <= 0) return RecommendationFeed(profile.personalized, emptyList(), profile.confidence)
        val tracked = signals.mapTo(HashSet()) { it.key }
        val unique = candidates
            .asSequence()
            .filter { it.media.key !in tracked }
            .filterNot { it.media.isAdult }
            .filter { candidate ->
                // Default surfaces drop effective anime; the Anime tab keeps effective anime
                // only (donghua included/excluded per the setting, exactly like the predicate).
                candidate.media.isAnime(includeDonghua) == includeAnime
            }
            .sortedWith(
                compareBy<RecommendationCandidate> { sourcePriority(it.source) }
                    .thenBy { it.sourceRank },
            )
            .distinctBy { it.media.key }
            .toList()
        val scored = unique.map { candidate ->
            ScoredCandidate(candidate, score(profile, candidate), reason(profile, candidate))
        }
        val remaining = scored.toMutableList()
        val selected = mutableListOf<Recommendation>()
        val genreCounts = mutableMapOf<Int, Int>()
        val decadeCounts = mutableMapOf<Int, Int>()
        val explorationSlots = if (
            profile.confidence != RecommendationConfidence.COLD &&
            limit >= RecommendationPolicy.MIN_EXPLORATION_LIMIT
        ) {
            ceil(limit * RecommendationPolicy.EXPLORATION_RATIO).toInt()
        } else {
            0
        }
        val mainLimit = limit - explorationSlots

        while (selected.size < mainLimit && remaining.isNotEmpty()) {
            val pool = if (
                explorationSlots > 0 &&
                remaining.any { profile.positiveGenreMatch(it.candidate.media.genreIds) > 0.0 }
            ) {
                remaining.filter { profile.positiveGenreMatch(it.candidate.media.genreIds) > 0.0 }
            } else {
                remaining
            }
            selectNext(pool, remaining, selected, profile, genreCounts, decadeCounts)
        }
        if (explorationSlots > 0) {
            selected += takeExploration(profile, remaining, explorationSlots, nowMillis)
        }
        while (selected.size < limit && remaining.isNotEmpty()) {
            selectNext(remaining, remaining, selected, profile, genreCounts, decadeCounts)
        }
        return RecommendationFeed(profile.personalized, selected, profile.confidence)
    }

    private fun selectNext(
        pool: List<ScoredCandidate>,
        remaining: MutableList<ScoredCandidate>,
        selected: MutableList<Recommendation>,
        profile: TasteProfile,
        genreCounts: MutableMap<Int, Int>,
        decadeCounts: MutableMap<Int, Int>,
    ) {
        val next = pool.maxBy { candidate ->
            candidate.baseScore - diversityPenalty(candidate, profile, genreCounts, decadeCounts)
        }
        remaining.remove(next)
        val penalty = diversityPenalty(next, profile, genreCounts, decadeCounts)
        selected += Recommendation(next.candidate.media, next.reason, next.baseScore - penalty)
        next.candidate.media.primaryGenre(profile)?.let { genre ->
            genreCounts[genre] = (genreCounts[genre] ?: 0) + 1
        }
        next.candidate.media.decade()?.let { decade -> decadeCounts[decade] = (decadeCounts[decade] ?: 0) + 1 }
    }

    private fun takeExploration(
        profile: TasteProfile,
        remaining: MutableList<ScoredCandidate>,
        slots: Int,
        nowMillis: Long,
    ): List<Recommendation> {
        val pool = remaining
            .filter { profile.positiveGenreMatch(it.candidate.media.genreIds) <= 0.0 }
            .sortedWith(compareByDescending<ScoredCandidate> { it.baseScore }.thenBy { it.candidate.media.key })
        if (pool.isEmpty()) return emptyList()
        val day = Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
        val offset = ((day % pool.size).toInt() + pool.size) % pool.size
        val rotated = pool.drop(offset) + pool.take(offset)
        val chosen = rotated.take(slots)
        remaining.removeAll(chosen)
        return chosen.map { candidate ->
            Recommendation(candidate.candidate.media, RecommendationReason.Discovery, candidate.baseScore)
        }
    }

    private fun score(profile: TasteProfile, candidate: RecommendationCandidate): Double {
        val media = candidate.media
        val quality = quality(media)
        val window = RecommendationPolicy.PROVIDER_RANK_WINDOW
        val providerRank = (
            1.0 - candidate.sourceRank.coerceIn(0, window.toInt()) / window
            ).coerceIn(0.0, 1.0)
        if (profile.confidence == RecommendationConfidence.COLD) {
            return quality * RecommendationPolicy.QUALITY_WEIGHT +
                providerRank * RecommendationPolicy.PROVIDER_RANK_WEIGHT
        }
        val genre = profile.positiveGenreMatch(media.genreIds)
        val dislike = profile.negativeGenreMatch(media.genreIds)
        val decade = profile.decadeScores[media.decade()]?.coerceAtLeast(0.0) ?: 0.0
        val runtime = profile.runtimeMinutes?.let { preferred ->
            media.runtimeMinutes?.let { actual ->
                val tolerance = RecommendationPolicy.RUNTIME_TOLERANCE_MINUTES
                (1.0 - abs(actual - preferred) / tolerance).coerceIn(0.0, 1.0)
            } ?: RecommendationPolicy.NEUTRAL
        } ?: RecommendationPolicy.NEUTRAL
        val genreWeight = if (profile.confidence == RecommendationConfidence.GROWING) {
            RecommendationPolicy.GENRE_WEIGHT * RecommendationPolicy.GROWING_TASTE_MULTIPLIER
        } else {
            RecommendationPolicy.GENRE_WEIGHT
        }
        return sourceBoost(profile.confidence, candidate.source) +
            genre * genreWeight +
            decade * RecommendationPolicy.DECADE_WEIGHT +
            runtime * RecommendationPolicy.RUNTIME_WEIGHT +
            quality * RecommendationPolicy.QUALITY_WEIGHT +
            providerRank * RecommendationPolicy.PROVIDER_RANK_WEIGHT -
            dislike * RecommendationPolicy.DISLIKE_PENALTY
    }

    @Suppress("ReturnCount") // missing rating and missing votes are distinct neutral fallbacks.
    private fun quality(media: MediaSummary): Double {
        val rating = media.imdbRating?.coerceIn(0.0, 10.0) ?: return RecommendationPolicy.NEUTRAL
        val votes = media.imdbVotes ?: return rating / 10.0
        val safeVotes = votes.coerceAtLeast(0)
        val priorVotes = RecommendationPolicy.QUALITY_PRIOR_VOTES
        val shrunk = (rating * safeVotes + RecommendationPolicy.QUALITY_PRIOR * priorVotes) /
            (safeVotes + priorVotes)
        return (shrunk / 10.0).coerceIn(0.0, 1.0)
    }

    private fun sourceBoost(confidence: RecommendationConfidence, source: RecommendationSource): Double =
        when (source) {
            RecommendationSource.ANCHOR -> if (confidence == RecommendationConfidence.GROWING) {
                RecommendationPolicy.ANCHOR_BOOST * RecommendationPolicy.GROWING_ANCHOR_MULTIPLIER
            } else {
                RecommendationPolicy.ANCHOR_BOOST
            }

            RecommendationSource.CACHED -> RecommendationPolicy.CACHED_BOOST
            RecommendationSource.GENRE -> RecommendationPolicy.GENRE_BOOST
            RecommendationSource.TRENDING -> RecommendationPolicy.TRENDING_BOOST
        }

    @Suppress("ReturnCount") // cold start and item-to-item evidence are explicit early exits.
    private fun reason(profile: TasteProfile, candidate: RecommendationCandidate): RecommendationReason {
        if (profile.confidence == RecommendationConfidence.COLD) return RecommendationReason.Trending
        val anchor = candidate.anchorTitle?.takeIf { it.isNotBlank() }
        if ((candidate.source == RecommendationSource.ANCHOR || candidate.source == RecommendationSource.CACHED) &&
            anchor != null
        ) {
            return RecommendationReason.SimilarTo(anchor, candidate.anchorLiked)
        }
        val genre = profile.matchingFavoriteGenre(candidate.media.genreIds)
        return if (genre != null && candidate.source != RecommendationSource.TRENDING) {
            RecommendationReason.FavoriteGenre(genre)
        } else {
            RecommendationReason.Trending
        }
    }

    private fun diversityPenalty(
        candidate: ScoredCandidate,
        profile: TasteProfile,
        genreCounts: Map<Int, Int>,
        decadeCounts: Map<Int, Int>,
    ): Double {
        val genreRepeat = candidate.candidate.media.primaryGenre(profile)?.let { genreCounts[it] } ?: 0
        val decadeRepeat = candidate.candidate.media.decade()?.let { decadeCounts[it] } ?: 0
        val genrePenalty = if (genreRepeat > 0) {
            RecommendationPolicy.GENRE_OVERUSE_PENALTY + (genreRepeat - 1) * RecommendationPolicy.GENRE_REPEAT_PENALTY
        } else {
            0.0
        }
        return genrePenalty + decadeRepeat * RecommendationPolicy.DECADE_REPEAT_PENALTY
    }

    private fun confidence(affinities: List<Double>): RecommendationConfidence {
        val strength = affinities.sumOf { abs(it) }
        return when {
            strength < RecommendationPolicy.COLD_STRENGTH -> RecommendationConfidence.COLD
            strength < RecommendationPolicy.STRONG_STRENGTH -> RecommendationConfidence.GROWING
            else -> RecommendationConfidence.STRONG
        }
    }

    @Suppress("ReturnCount") // finite/undated/decayed are the three honest answers
    private fun decayedAffinity(signal: RecommendationSignal, nowMillis: Long): Double {
        if (!signal.affinity.isFinite()) return 0.0
        if (signal.updatedAt <= 0L) return signal.affinity
        val ageDays = ((nowMillis - signal.updatedAt).coerceAtLeast(0L) / DAY_MILLIS).toDouble()
        val decay = 0.5.pow(ageDays / RecommendationPolicy.DECAY_HALF_LIFE_DAYS)
            .coerceIn(RecommendationPolicy.DECAY_FLOOR, 1.0)
        return signal.affinity * decay
    }

    private fun genreWeights(
        signals: List<RecommendationSignal>,
        affinities: List<Double>,
    ): Map<Int, Double> {
        val weights = mutableMapOf<Int, Double>()
        signals.forEachIndexed { index, signal ->
            val affinity = affinities[index]
            signal.genreIds.forEach { genre -> weights[genre] = (weights[genre] ?: 0.0) + affinity }
        }
        return weights
    }

    /** Every signal's decayed affinity, computed once for the derivations that read it repeatedly. */
    private fun decayedAffinities(
        signals: List<RecommendationSignal>,
        nowMillis: Long,
    ): List<Double> = signals.map { decayedAffinity(it, nowMillis) }

    private fun sourcePriority(source: RecommendationSource): Int = when (source) {
        RecommendationSource.ANCHOR -> 0
        RecommendationSource.CACHED -> 1
        RecommendationSource.GENRE -> 2
        RecommendationSource.TRENDING -> 3
    }

    private val MediaSummary.key: String get() = "$mediaType:$mediaId"

    private fun MediaSummary.decade(): Int? =
        isoYear(releaseDate)?.let { it / 10 * 10 }

    private fun MediaSummary.primaryGenre(profile: TasteProfile): Int? =
        genreIds.firstOrNull { it in profile.genreScores } ?: genreIds.firstOrNull()

    private data class TasteProfile(
        val personalized: Boolean,
        val confidence: RecommendationConfidence,
        val genreScores: Map<Int, Double>,
        val decadeScores: Map<Int, Double>,
        val runtimeMinutes: Double?,
    ) {
        fun positiveGenreMatch(genres: List<Int>): Double =
            genres.mapNotNull { genreScores[it] }.filter { it > 0.0 }
                .sortedDescending().take(RecommendationPolicy.TOP_GENRE_MATCHES).averageOrNull() ?: 0.0

        fun negativeGenreMatch(genres: List<Int>): Double =
            genres.mapNotNull { genreScores[it] }.filter { it < 0.0 }
                .minOrNull()?.let { abs(it) } ?: 0.0

        fun matchingFavoriteGenre(genres: List<Int>): Int? =
            genres.filter { (genreScores[it] ?: 0.0) > 0.0 }
                .maxByOrNull { genreScores.getValue(it) }

        companion object {
            fun from(signals: List<RecommendationSignal>, nowMillis: Long): TasteProfile {
                val affinities = decayedAffinities(signals, nowMillis)
                val confidence = confidence(affinities)
                val rawGenres = genreWeights(signals, affinities)
                val genreScale = maxOf(
                    rawGenres.values.maxOfOrNull { it } ?: 0.0,
                    rawGenres.values.maxOfOrNull { abs(it) } ?: 0.0,
                    1.0,
                )
                val rawDecades = mutableMapOf<Int, Double>()
                signals.forEachIndexed { index, signal ->
                    val decade = isoYear(signal.releaseDate)?.let { it / 10 * 10 }
                    if (decade != null) {
                        rawDecades[decade] = (rawDecades[decade] ?: 0.0) + affinities[index]
                    }
                }
                val decadeScale = maxOf(
                    rawDecades.values.maxOfOrNull { it } ?: 0.0,
                    rawDecades.values.maxOfOrNull { abs(it) } ?: 0.0,
                    1.0,
                )
                val positive = signals.zip(affinities).mapNotNull { (signal, affinity) ->
                    if (affinity > 0.0) {
                        signal.runtimeMinutes?.let { runtimeMinutes -> affinity to runtimeMinutes }
                    } else {
                        null
                    }
                }
                val weight = positive.sumOf { (affinity, _) -> affinity }
                val runtime = if (weight > 0.0) {
                    positive.sumOf { (affinity, runtimeMinutes) -> runtimeMinutes * affinity } / weight
                } else {
                    null
                }
                return TasteProfile(
                    personalized = confidence != RecommendationConfidence.COLD,
                    confidence = confidence,
                    genreScores = rawGenres.mapValues { (_, value) -> (value / genreScale).coerceIn(-1.0, 1.0) },
                    decadeScores = rawDecades.mapValues { (_, value) -> (value / decadeScale).coerceIn(-1.0, 1.0) },
                    runtimeMinutes = runtime,
                )
            }
        }
    }

    private data class ScoredCandidate(
        val candidate: RecommendationCandidate,
        val baseScore: Double,
        val reason: RecommendationReason,
    )

    private fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else sum() / size

    private const val DAY_MILLIS = 86_400_000L
}
