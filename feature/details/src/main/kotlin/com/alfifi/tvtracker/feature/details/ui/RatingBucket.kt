package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.ui.graphics.Color
import com.alfifi.tvtracker.core.ui.theme.MediaPalette

/**
 * A rating band with its solid colour and matching text colour. The ratings matrix colours each
 * cell by the band its score falls in (MODIFICATIONS §4.4).
 */
data class RatingBucket(
    val label: String,
    val minInclusive: Double,
    val maxExclusive: Double,
    val color: Color,
    val contentColor: Color,
)

/**
 * Seven bands from «رديء» to «تحفة». The solids and their reading colours are design tokens:
 * [MediaPalette] owns them because the web shipped the same ramp to the same users.
 *
 * A value, not a function: the bands never change, and rebuilding them per call made every
 * composition carry a fresh list identity (no skipping) and seven new objects.
 */
internal val defaultRatingBuckets: List<RatingBucket> = listOf(
    band("<5", 0.0, 5.0, MediaPalette.bandPoor),
    band("5–6", 5.0, 6.0, MediaPalette.bandWeak),
    band("6–7", 6.0, 7.0, MediaPalette.bandFair),
    band("7–8", 7.0, 8.0, MediaPalette.bandGood),
    band("8–9", 8.0, 9.0, MediaPalette.bandGreat),
    band("9–9.7", 9.0, 9.7, MediaPalette.bandExcellent),
    band("9.7+", 9.7, 10.01, MediaPalette.bandMasterpiece),
)

private fun band(
    label: String,
    minInclusive: Double,
    maxExclusive: Double,
    color: MediaPalette.Band,
): RatingBucket = RatingBucket(label, minInclusive, maxExclusive, color.fill, color.content)

/** The band a score belongs to, or `null` when the score is missing/out of range. */
fun bucketFor(value: Double?, buckets: List<RatingBucket>): RatingBucket? {
    if (value == null || value <= 0.0) return null
    return buckets.firstOrNull { value >= it.minInclusive && value < it.maxExclusive }
}
