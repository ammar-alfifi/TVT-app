package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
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
    private val details = FakeDetailsRepository()
    private val viewModel = SharedCloudProfileViewModel(profiles, details)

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
    fun `load enriches shelf items with their tmdb titles and posters`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 1,
                likedCount = 1,
                watchlistCount = 0,
                lists = listOf(
                    SharedCloudList(
                        name = "قائمتي",
                        itemCount = 1,
                        items = listOf(SharedContentItem(key = "tv:1396")),
                    ),
                ),
                listsHidden = false,
                imageUrl = "data:image/jpeg;base64,AAAA",
                likedItems = listOf(SharedContentItem(key = "movie:603")),
            ),
        )
        details.put("movie", 603, "المصفوفة", "/f89.jpg", "1999-03-31")
        details.put("tv", 1396, "بوابة النجوم", "/stargate.jpg", "1997-07-27")

        viewModel.load("ammar", "token-1")

        val profile = viewModel.uiState.value.profile
        assertThat(profile?.imageUrl).isEqualTo("data:image/jpeg;base64,AAAA")
        val liked = profile?.likedItems?.single()
        assertThat(liked?.title).isEqualTo("المصفوفة")
        assertThat(liked?.posterPath).isEqualTo("/f89.jpg")
        assertThat(liked?.year).isEqualTo(1999)
        val listed = profile?.lists?.single()?.items?.single()
        assertThat(listed?.title).isEqualTo("بوابة النجوم")
        assertThat(listed?.posterPath).isEqualTo("/stargate.jpg")
    }

    @Test
    fun `a title tmdb cannot answer keeps its openable key card`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 0,
                likedCount = 1,
                watchlistCount = 0,
                lists = emptyList(),
                listsHidden = true,
                likedItems = listOf(SharedContentItem(key = "movie:999999")),
            ),
        )

        viewModel.load("ammar", "token-1")

        val state = viewModel.uiState.value
        assertThat(state.invalid).isFalse()
        assertThat(state.profile?.likedItems?.single()?.key).isEqualTo("movie:999999")
        assertThat(state.profile?.likedItems?.single()?.title).isNull()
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
