package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The two scales share one storage: a five-point choice must snap to whole stored steps, and a
 * ten-point value must read back unchanged, or a saved rating would drift on every scale switch.
 */
class RatingScaleTest {

    @Test
    fun `storage stays on the ten-point grid`() {
        assertThat(RatingScale.normalizeTo(8.5, 10)).isEqualTo(8.5)
        assertThat(RatingScale.normalizeTo(8.3, 10)).isEqualTo(8.5)
        assertThat(RatingScale.normalizeTo(null, 10)).isNull()
    }

    @Test
    fun `a five-point control stores whole steps`() {
        assertThat(RatingScale.normalizeTo(8.4, 5)).isEqualTo(8.0)
        assertThat(RatingScale.normalizeTo(8.6, 5)).isEqualTo(9.0)
        assertThat(RatingScale.normalizeTo(11.0, 5)).isEqualTo(10.0)
    }

    @Test
    fun `display divides by the chosen scale`() {
        assertThat(RatingScale.display(8.0, 10)).isEqualTo(8.0)
        assertThat(RatingScale.display(8.0, 5)).isEqualTo(4.0)
        assertThat(RatingScale.display(10.0, 5)).isEqualTo(5.0)
    }

    @Test
    fun `an entered five-point value lands on the stored grid`() {
        assertThat(RatingScale.fromDisplay(4.0, 5)).isEqualTo(8.0)
        assertThat(RatingScale.fromDisplay(4.5, 5)).isEqualTo(9.0)
        assertThat(RatingScale.fromDisplay(0.0, 5)).isEqualTo(0.0)
    }

    @Test
    fun `importing a legacy web rating doubles it`() {
        assertThat(RatingScale.fromWeb(4.0, RatingScale.LEGACY_WEB_SCALE)).isEqualTo(8.0)
        assertThat(RatingScale.fromWeb(8.0, RatingScale.WEB_SCALE)).isEqualTo(8.0)
        assertThat(RatingScale.fromWeb(0.0, RatingScale.WEB_SCALE)).isNull()
    }
}
