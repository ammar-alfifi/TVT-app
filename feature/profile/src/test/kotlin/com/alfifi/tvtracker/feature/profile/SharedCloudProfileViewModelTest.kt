package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SharedCloudProfileViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val profiles = FakeProfileRepository()
    private val viewModel = SharedCloudProfileViewModel(profiles)

    @Test
    fun `load publishes the fetched profile`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 3,
                likedCount = 1,
                watchlistCount = 2,
                lists = listOf(SharedCloudList(name = "قائمتي", itemCount = 4)),
                listsHidden = false,
            ),
        )

        viewModel.load("ammar", "token-1")

        val state = viewModel.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.invalid).isFalse()
        assertThat(state.profile?.username).isEqualTo("ammar")
        assertThat(state.profile?.lists?.single()?.name).isEqualTo("قائمتي")
        assertThat(profiles.fetchedCloudUsername).isEqualTo("ammar")
        assertThat(profiles.fetchedCloudToken).isEqualTo("token-1")
    }

    @Test
    fun `a network failure is retryable, not invalid`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Failure(CloudFailure.NETWORK)

        viewModel.load("ammar", "token-1")

        val state = viewModel.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.retryable).isTrue()
        assertThat(state.invalid).isFalse()
        assertThat(state.profile).isNull()
    }

    @Test
    fun `retry refetches with the same credentials after a healable failure`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Failure(CloudFailure.SERVER)
        viewModel.load("ammar", "token-1")
        assertThat(viewModel.uiState.value.retryable).isTrue()

        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 1,
                likedCount = 0,
                watchlistCount = 0,
                lists = emptyList(),
                listsHidden = true,
            ),
        )
        viewModel.retry()

        val state = viewModel.uiState.value
        assertThat(profiles.fetchCloudCount).isEqualTo(2)
        assertThat(profiles.fetchedCloudUsername).isEqualTo("ammar")
        assertThat(profiles.fetchedCloudToken).isEqualTo("token-1")
        assertThat(state.retryable).isFalse()
        assertThat(state.profile?.username).isEqualTo("ammar")
    }

    @Test
    fun `a refused token lands on the invalid state`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS)

        viewModel.load("ammar", "revoked")

        assertThat(viewModel.uiState.value.loading).isFalse()
        assertThat(viewModel.uiState.value.invalid).isTrue()
        assertThat(viewModel.uiState.value.profile).isNull()
    }
}
