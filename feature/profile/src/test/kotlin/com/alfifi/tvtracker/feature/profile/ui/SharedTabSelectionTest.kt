package com.alfifi.tvtracker.feature.profile.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharedTabSelectionTest {

    private val tabs = listOf(
        SharedTab(key = "profile", label = "الملف"),
        SharedTab(key = "titles", label = "عناوين مختارة"),
        SharedTab(key = "badges", label = "الشارات"),
    )

    @Test
    fun `the requested tab wins when it exists`() {
        assertThat(effectiveTab(tabs, requestedKey = "titles").key).isEqualTo("titles")
        assertThat(effectiveTab(tabs, requestedKey = "profile").key).isEqualTo("profile")
    }

    @Test
    fun `a vanished shelf falls back to the first tab`() {
        assertThat(effectiveTab(tabs, requestedKey = "watchlist").key).isEqualTo("profile")
    }

    @Test
    fun `a single-tab screen always shows its only tab`() {
        val only = listOf(SharedTab(key = "profile", label = "الملف"))

        assertThat(effectiveTab(only, requestedKey = "lists").key).isEqualTo("profile")
    }
}
