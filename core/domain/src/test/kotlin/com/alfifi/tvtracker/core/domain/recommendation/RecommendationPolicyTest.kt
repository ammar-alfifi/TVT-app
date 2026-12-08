package com.alfifi.tvtracker.core.domain.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The build-time guard on the published rule.
 *
 * `docs/RECOMMENDATIONS.md` is the contract; these are its numbers. A tuning change that forgets
 * the document — or a document edit that forgets the code — fails here instead of shipping a
 * policy nobody can audit.
 */
class RecommendationPolicyTest {

    @Test
    fun `the taste thresholds are the published ones`() {
        assertThat(RecommendationPolicy.COLD_STRENGTH).isEqualTo(0.5)
        assertThat(RecommendationPolicy.STRONG_STRENGTH).isEqualTo(5.0)
        assertThat(RecommendationPolicy.MIN_ANCHOR_AFFINITY).isEqualTo(0.45)
        assertThat(RecommendationPolicy.MIN_GENRE_WEIGHT).isEqualTo(0.1)
        assertThat(RecommendationPolicy.TOP_GENRE_MATCHES).isEqualTo(2)
    }

    @Test
    fun `the source boosts are the published ones`() {
        assertThat(RecommendationPolicy.ANCHOR_BOOST).isEqualTo(0.28)
        assertThat(RecommendationPolicy.CACHED_BOOST).isEqualTo(0.22)
        assertThat(RecommendationPolicy.GENRE_BOOST).isEqualTo(0.16)
        assertThat(RecommendationPolicy.TRENDING_BOOST).isEqualTo(0.03)
    }

    @Test
    fun `the score weights are the published ones`() {
        assertThat(RecommendationPolicy.GENRE_WEIGHT).isEqualTo(0.34)
        assertThat(RecommendationPolicy.DECADE_WEIGHT).isEqualTo(0.10)
        assertThat(RecommendationPolicy.RUNTIME_WEIGHT).isEqualTo(0.08)
        assertThat(RecommendationPolicy.QUALITY_WEIGHT).isEqualTo(0.18)
        assertThat(RecommendationPolicy.PROVIDER_RANK_WEIGHT).isEqualTo(0.07)
        assertThat(RecommendationPolicy.DISLIKE_PENALTY).isEqualTo(1.0)
    }

    @Test
    fun `the diversity and exploration budgets are the published ones`() {
        assertThat(RecommendationPolicy.GENRE_OVERUSE_PENALTY).isEqualTo(0.65)
        assertThat(RecommendationPolicy.GENRE_REPEAT_PENALTY).isEqualTo(0.08)
        assertThat(RecommendationPolicy.DECADE_REPEAT_PENALTY).isEqualTo(0.02)
        assertThat(RecommendationPolicy.EXPLORATION_RATIO).isEqualTo(0.15)
        assertThat(RecommendationPolicy.MIN_EXPLORATION_LIMIT).isEqualTo(8)
    }

    @Test
    fun `the taste memory and quality prior are the published ones`() {
        assertThat(RecommendationPolicy.DECAY_HALF_LIFE_DAYS).isEqualTo(60.0)
        assertThat(RecommendationPolicy.DECAY_FLOOR).isEqualTo(0.3)
        assertThat(RecommendationPolicy.QUALITY_PRIOR).isEqualTo(6.8)
        assertThat(RecommendationPolicy.QUALITY_PRIOR_VOTES).isEqualTo(400.0)
    }
}
