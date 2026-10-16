package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.ui.graphics.Color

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

/** Seven bands from «رديء» to «تحفة» in the reference app's vivid, solid palette. */
fun defaultRatingBuckets(): List<RatingBucket> = listOf(
    RatingBucket("<5", 0.0, 5.0, Color(0xFF7C4DFF), Color.White),
    RatingBucket("5–6", 5.0, 6.0, Color(0xFFEF5350), Color.White),
    RatingBucket("6–7", 6.0, 7.0, Color(0xFFF5A524), Color(0xFF1A1A1A)),
    RatingBucket("7–8", 7.0, 8.0, Color(0xFFF2C94C), Color(0xFF1A1A1A)),
    RatingBucket("8–9", 8.0, 9.0, Color(0xFF2FA84F), Color(0xFF10240F)),
    RatingBucket("9–9.5", 9.0, 9.5, Color(0xFF127A3E), Color.White),
    RatingBucket("9.5+", 9.5, 10.01, Color(0xFF29B6F6), Color.White),
)

/** The band a score belongs to, or `null` when the score is missing/out of range. */
fun bucketFor(value: Double?, buckets: List<RatingBucket>): RatingBucket? {
    if (value == null || value <= 0.0) return null
    return buckets.firstOrNull { value >= it.minInclusive && value < it.maxExclusive }
}
