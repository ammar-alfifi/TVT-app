package com.alfifi.tvtracker.core.domain.recommendation

import com.alfifi.tvtracker.core.domain.model.MediaSummary

/** Where a recommendation candidate came from; stronger evidence wins duplicates. */
enum class RecommendationSource { ANCHOR, CACHED, GENRE, TRENDING }

/** How much reliable taste evidence the local profile currently carries. */
enum class RecommendationConfidence { COLD, GROWING, STRONG }

/** One local tracking row, reduced to the signals the ranker actually uses. */
data class RecommendationSignal(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val genreIds: List<Int>,
    val releaseDate: String?,
    val runtimeMinutes: Int?,
    val isLiked: Boolean,
    val rating: Double?,
    val isWatched: Boolean,
    val inWatchlist: Boolean,
    val updatedAt: Long,
    val episodeCompletion: Double = 0.0,
    val episodeRating: Double? = null,
    val abandoned: Boolean = false,
) {
    val key: String get() = "$mediaType:$mediaId"

    /** Positive means taste, negative means dislike; ratings use the app's unified 0–10 scale. */
    val affinity: Double
        get() {
            val ratingAffinity = rating?.let { ((it - 5.0) / 5.0).coerceIn(-1.0, 1.0) * 1.8 } ?: 0.0
            val completionBoost = if (mediaType == "tv") {
                0.4 * episodeCompletion.coerceIn(0.0, 1.0)
            } else {
                0.0
            }
            val watchAffinity = minOf(
                0.5,
                (if (isWatched) 0.25 else 0.0) + completionBoost,
            )
            val episodeRatingAffinity = if (mediaType == "tv") {
                episodeRating?.let { ((it - 5.0) / 5.0).coerceIn(-1.0, 1.0) * 0.25 } ?: 0.0
            } else {
                0.0
            }
            return (if (isLiked) 1.4 else 0.0) +
                ratingAffinity +
                watchAffinity +
                (if (inWatchlist) 0.15 else 0.0) +
                episodeRatingAffinity -
                (if (abandoned) 0.3 else 0.0)
        }
}

/** A provider result plus the evidence that put it in the candidate pool. */
data class RecommendationCandidate(
    val media: MediaSummary,
    val source: RecommendationSource,
    val sourceRank: Int,
    val anchorTitle: String? = null,
    val anchorLiked: Boolean = false,
)

/** A short, user-facing explanation; identifiers stay out of the text until the UI resolves them. */
sealed interface RecommendationReason {
    data class SimilarTo(val title: String, val liked: Boolean) : RecommendationReason
    data class FavoriteGenre(val genreId: Int) : RecommendationReason
    data object Trending : RecommendationReason
    data object Discovery : RecommendationReason
}

data class Recommendation(
    val media: MediaSummary,
    val reason: RecommendationReason,
    val score: Double,
)

data class RecommendationFeed(
    val personalized: Boolean,
    val items: List<Recommendation>,
    val confidence: RecommendationConfidence = if (personalized) {
        RecommendationConfidence.GROWING
    } else {
        RecommendationConfidence.COLD
    },
)
