package com.alfifi.tvtracker.core.common.preference

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The tour gate across the update: either generation's answer keeps the tour hidden. */
class FirstRunTourSeenTest {

    @Test
    fun `a brand-new install is offered the tour`() {
        assertThat(isFirstRunTourSeen(legacyTourCompleted = false, tourSeen = false)).isFalse()
    }

    @Test
    fun `finishing or skipping the legacy tour counts as seen`() {
        assertThat(isFirstRunTourSeen(legacyTourCompleted = true, tourSeen = false)).isTrue()
        assertThat(isFirstRunTourSeen(legacyTourCompleted = false, tourSeen = true)).isTrue()
        assertThat(isFirstRunTourSeen(legacyTourCompleted = true, tourSeen = true)).isTrue()
    }
}
