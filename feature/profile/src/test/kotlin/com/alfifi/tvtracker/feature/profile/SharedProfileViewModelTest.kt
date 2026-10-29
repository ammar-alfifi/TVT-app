package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharedProfileViewModelTest {

    private val profiles = FakeProfileRepository()

    @Test
    fun `load decodes the payload`() {
        profiles.decoded = ProfileShare(
            name = "أمّار",
            points = 60,
            level = "هاوي",
            stats = ProfileStats(watched = 3),
            badgeIds = listOf("first_like"),
        )
        val viewModel = SharedProfileViewModel(profiles)

        viewModel.load("https://shownow.pages.dev/profile?data=abc")

        val state = viewModel.uiState.value
        assertThat(state.share?.name).isEqualTo("أمّار")
        assertThat(state.share?.points).isEqualTo(60)
        assertThat(state.invalid).isFalse()
    }

    @Test
    fun `a malformed payload marks the state invalid`() {
        profiles.decoded = null
        val viewModel = SharedProfileViewModel(profiles)

        viewModel.load("garbage")

        val state = viewModel.uiState.value
        assertThat(state.share).isNull()
        assertThat(state.invalid).isTrue()
    }
}
