package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OnboardingStartKeysTest {

    @Test
    fun `the first launch stacks the tour above home`() {
        assertThat(startKeys(null, onboardingCompleted = false).toList())
            .isEqualTo(listOf(Home, Onboarding))
    }

    @Test
    fun `a completed tour starts at home only`() {
        assertThat(startKeys(null, onboardingCompleted = true).toList())
            .isEqualTo(listOf(Home))
    }

    @Test
    fun `a deep link wins over the unfinished tour`() {
        assertThat(startKeys("tvt://details?type=tv&id=1399", onboardingCompleted = false).toList())
            .isEqualTo(listOf(Home, Details(mediaType = "tv", mediaId = 1399)))
    }
}
