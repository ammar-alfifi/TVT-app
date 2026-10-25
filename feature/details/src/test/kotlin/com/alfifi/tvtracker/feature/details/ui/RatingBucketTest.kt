package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RatingBucketTest {

    private val buckets = defaultRatingBuckets()

    @Test
    fun `every band is contiguous and covers 0 to 10`() {
        assertThat(buckets.first().minInclusive).isEqualTo(0.0)
        assertThat(buckets.last().maxExclusive).isAtLeast(10.0)
        buckets.zipWithNext().forEach { (lower, upper) ->
            assertThat(upper.minInclusive).isEqualTo(lower.maxExclusive)
        }
    }

    @Test
    fun `a score lands in the band that contains it`() {
        assertThat(bucketFor(4.9, buckets)?.label).isEqualTo("<5")
        assertThat(bucketFor(5.0, buckets)?.label).isEqualTo("5–6")
        assertThat(bucketFor(7.4, buckets)?.label).isEqualTo("7–8")
        assertThat(bucketFor(9.2, buckets)?.label).isEqualTo("9–9.7")
        assertThat(bucketFor(9.7, buckets)?.label).isEqualTo("9.7+")
        assertThat(bucketFor(9.9, buckets)?.label).isEqualTo("9.7+")
    }

    @Test
    fun `band boundaries are lower-inclusive and upper-exclusive`() {
        assertThat(bucketFor(6.0, buckets)?.label).isEqualTo("6–7")
        assertThat(bucketFor(6.999, buckets)?.label).isEqualTo("6–7")
        assertThat(bucketFor(7.0, buckets)?.label).isEqualTo("7–8")
        assertThat(bucketFor(9.699, buckets)?.label).isEqualTo("9–9.7")
        assertThat(bucketFor(9.7, buckets)?.label).isEqualTo("9.7+")
    }

    @Test
    fun `every band pairs its colour with a readable text colour`() {
        buckets.forEach { bucket ->
            assertThat(bucket.contentColor).isAnyOf(Color.White, Color(0xFF1A1A1A), Color(0xFF10240F))
        }
    }

    @Test
    fun `missing or zero scores have no band`() {
        assertThat(bucketFor(null, buckets)).isNull()
        assertThat(bucketFor(0.0, buckets)).isNull()
    }

    @Test
    fun `every band has a distinct colour`() {
        assertThat(buckets.map { it.color }.toSet()).hasSize(buckets.size)
    }
}
