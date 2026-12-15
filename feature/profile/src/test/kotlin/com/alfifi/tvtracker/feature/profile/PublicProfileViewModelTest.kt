package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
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
class PublicProfileViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val profiles = FakeProfileRepository()
    private val details = FakeDetailsRepository()
    private val browse = FakeBrowseRepository()
    private val viewModel = PublicProfileViewModel(profiles, details, browse)

    private val PublicProfileUiState.loadedOrNull: PublicProfileView?
        get() = (this as? PublicProfileUiState.Loaded)?.profile

    private fun PublicProfileView.titles(key: String): List<SharedContentItem> {
        val section = sections.firstOrNull { it is PublicProfileSection.Titles && it.key == key }
        return (section as? PublicProfileSection.Titles)?.items.orEmpty()
    }

    @Test
    fun `loadSnapshot decodes the payload into a viewed profile`() {
        profiles.decoded = ProfileShare(
            name = "أمّار",
            points = 60,
            level = "هاوي",
            stats = ProfileStats(watched = 3),
            badgeIds = listOf("first_like"),
            highlights = listOf(SharedContentItem(key = "movie:603", title = "المصفوفة")),
        )

        viewModel.loadSnapshot("https://shownow.pages.dev/profile?data=abc")

        val profile = viewModel.uiState.value.loadedOrNull
        assertThat(profile?.name).isEqualTo("أمّار")
        assertThat(profile?.points).isEqualTo(60)
        assertThat(profile?.levelId).isEqualTo("هاوي")
        assertThat(profile?.provenance)
            .isEqualTo(PublicProfileProvenance.Snapshot(createdAtMillis = 0L))
        assertThat(profile?.stats?.map { it.value }).containsExactly(3, 0, 0, 0, 0).inOrder()
        assertThat(profile?.stats?.map { it.sectionKey })
            .containsExactly(null, "highlights", null, "highlights", "badges")
            .inOrder()
        assertThat(profile?.pendingEnrichment).isFalse()
        assertThat(profile?.titles("highlights")?.single()?.title).isEqualTo("المصفوفة")
        assertThat(profile?.sections?.filterIsInstance<PublicProfileSection.Badges>())
            .containsExactly(PublicProfileSection.Badges(listOf("first_like")))
    }

    @Test
    fun `a snapshot with no shelves leaves every stat inert`() {
        profiles.decoded = ProfileShare(
            name = "أمّار",
            points = 0,
            level = "beginner",
            stats = ProfileStats(watched = 5, rated = 2, liked = 1),
            badgeIds = emptyList(),
        )

        viewModel.loadSnapshot("https://shownow.pages.dev/profile?data=abc")

        val profile = viewModel.uiState.value.loadedOrNull
        assertThat(profile?.sections).isEmpty()
        assertThat(profile?.stats?.map { it.sectionKey }).containsExactly(null, null, null, null, null)
            .inOrder()
    }

    @Test
    fun `a malformed snapshot payload lands on the invalid state`() {
        profiles.decoded = null

        viewModel.loadSnapshot("garbage")

        assertThat(viewModel.uiState.value).isEqualTo(PublicProfileUiState.Invalid)
    }

    @Test
    fun `loadLive publishes the fetched profile with its shelves`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 3,
                likedCount = 1,
                watchlistCount = 2,
                lists = listOf(SharedCloudList(name = "قائمتي", itemCount = 4)),
                listsHidden = false,
                likedItems = listOf(SharedContentItem(key = "movie:603")),
            ),
        )

        viewModel.loadLive("ammar", "token-1")

        val profile = viewModel.uiState.value.loadedOrNull
        assertThat(profile?.name).isEqualTo("ammar")
        assertThat(profile?.levelId).isNull()
        assertThat(profile?.provenance).isEqualTo(PublicProfileProvenance.Live)
        assertThat(profile?.stats?.map { it.value }).containsExactly(3, 1, 2, 1).inOrder()
        assertThat(profile?.stats?.map { it.sectionKey })
            .containsExactly("rated", "liked", "watchlist", "lists")
            .inOrder()
        assertThat(profile?.pendingEnrichment).isFalse()
        assertThat(profile?.titles("liked")?.single()?.key).isEqualTo("movie:603")
        assertThat(
            profile?.sections?.filterIsInstance<PublicProfileSection.Lists>()
                ?.single()?.lists?.single()?.name,
        ).isEqualTo("قائمتي")
        assertThat(profiles.fetchedCloudUsername).isEqualTo("ammar")
        assertThat(profiles.fetchedCloudToken).isEqualTo("token-1")
    }

    @Test
    fun `loadLive enriches shelf items with their tmdb titles and posters`() = runTest(testDispatcher) {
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

        viewModel.loadLive("ammar", "token-1")

        val profile = viewModel.uiState.value.loadedOrNull
        assertThat(profile?.imageUrl).isEqualTo("data:image/jpeg;base64,AAAA")
        val liked = profile?.titles("liked")?.single()
        assertThat(liked?.title).isEqualTo("المصفوفة")
        assertThat(liked?.posterPath).isEqualTo("/f89.jpg")
        assertThat(liked?.year).isEqualTo(1999)
        val listed = profile?.sections?.filterIsInstance<PublicProfileSection.Lists>()
            ?.single()?.lists?.single()?.items?.single()
        assertThat(listed?.title).isEqualTo("بوابة النجوم")
        assertThat(listed?.posterPath).isEqualTo("/stargate.jpg")
    }

    @Test
    fun `enrichment fills the wide row fields for every key of the work`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 0,
                likedCount = 2,
                watchlistCount = 0,
                lists = listOf(
                    SharedCloudList(
                        name = "قائمتي",
                        itemCount = 2,
                        items = listOf(
                            SharedContentItem(key = "tv:1396"),
                            SharedContentItem(key = "tv:1396:s1:e1"),
                        ),
                    ),
                ),
                listsHidden = false,
                likedItems = listOf(SharedContentItem(key = "tv:1396:s2", rating = 8.0)),
            ),
        )
        details.put(
            "tv", 1396, "بوابة النجوم", "/stargate.jpg", "1997-07-27",
            backdropPath = "/stargate-wide.jpg",
            imdbRating = 8.6,
            genreIds = listOf(10765),
            ageRating = "+16",
            runtimeMinutes = 44,
        )

        viewModel.loadLive("ammar", "token-1")

        val profile = viewModel.uiState.value.loadedOrNull
        val liked = profile?.titles("liked")?.single()
        assertThat(liked?.posterPath).isEqualTo("/stargate.jpg")
        assertThat(liked?.backdropPath).isEqualTo("/stargate-wide.jpg")
        assertThat(liked?.imdbRating).isEqualTo(8.6)
        assertThat(liked?.genreIds).containsExactly(10765)
        assertThat(liked?.ageRating).isEqualTo("+16")
        assertThat(liked?.runtimeMinutes).isEqualTo(44)
        val listed = profile?.sections?.filterIsInstance<PublicProfileSection.Lists>()
            ?.single()?.lists?.single()?.items
        assertThat(listed).hasSize(1)
        assertThat(listed?.single()?.title).isEqualTo("بوابة النجوم")
    }

    @Test
    fun `a series and its seasons draw as one card with the best owner rating`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 0,
                likedCount = 3,
                watchlistCount = 0,
                lists = emptyList(),
                listsHidden = true,
                likedItems = listOf(
                    SharedContentItem(key = "tv:1396", rating = 8.0),
                    SharedContentItem(key = "tv:1396:s1:e1", rating = 9.5),
                    SharedContentItem(key = "tv:1396:s2", rating = 7.0),
                ),
            ),
        )

        viewModel.loadLive("ammar", "token-1")

        val liked = viewModel.uiState.value.loadedOrNull?.titles("liked")
        assertThat(liked).hasSize(1)
        assertThat(liked?.single()?.key).isEqualTo("tv:1396:s1:e1")
        assertThat(liked?.single()?.rating).isEqualTo(9.5)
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

        viewModel.loadLive("ammar", "token-1")

        val profile = viewModel.uiState.value.loadedOrNull
        assertThat(profile?.titles("liked")?.single()?.key).isEqualTo("movie:999999")
        assertThat(profile?.titles("liked")?.single()?.title).isNull()
        assertThat(profile?.sections).contains(PublicProfileSection.ListsHidden)
        assertThat(profile?.stats?.lastOrNull()?.sectionKey).isNull()
    }

    @Test
    fun `a network failure is retryable, not invalid`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Failure(CloudFailure.NETWORK)

        viewModel.loadLive("ammar", "token-1")

        assertThat(viewModel.uiState.value).isEqualTo(PublicProfileUiState.Retryable)
        assertThat(profiles.fetchCloudCount).isEqualTo(1)
    }

    @Test
    fun `retry refetches with the same credentials after a healable failure`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Failure(CloudFailure.SERVER)
        viewModel.loadLive("ammar", "token-1")
        assertThat(viewModel.uiState.value).isEqualTo(PublicProfileUiState.Retryable)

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

        assertThat(profiles.fetchCloudCount).isEqualTo(2)
        assertThat(profiles.fetchedCloudUsername).isEqualTo("ammar")
        assertThat(profiles.fetchedCloudToken).isEqualTo("token-1")
        assertThat(viewModel.uiState.value.loadedOrNull?.name).isEqualTo("ammar")
    }

    @Test
    fun `refreshLive replaces the profile without blanking it`() = runTest(testDispatcher) {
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
        viewModel.loadLive("ammar", "token-1")
        assertThat(viewModel.uiState.value.loadedOrNull?.stats?.firstOrNull()?.value).isEqualTo(1)

        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 7,
                likedCount = 0,
                watchlistCount = 0,
                lists = emptyList(),
                listsHidden = true,
            ),
        )
        viewModel.refreshLive()

        val state = viewModel.uiState.value as PublicProfileUiState.Loaded
        assertThat(state.refreshing).isFalse()
        assertThat(state.profile.stats.firstOrNull()?.value).isEqualTo(7)
        assertThat(state.profile.pendingEnrichment).isFalse()
        assertThat(profiles.fetchCloudCount).isEqualTo(2)
    }

    @Test
    fun `a failed refresh keeps the standing profile`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 4,
                likedCount = 0,
                watchlistCount = 0,
                lists = emptyList(),
                listsHidden = true,
            ),
        )
        viewModel.loadLive("ammar", "token-1")

        profiles.sharedCloud = CloudResult.Failure(CloudFailure.NETWORK)
        viewModel.refreshLive()

        val state = viewModel.uiState.value as PublicProfileUiState.Loaded
        assertThat(state.refreshing).isFalse()
        assertThat(state.profile.stats.firstOrNull()?.value).isEqualTo(4)
    }

    @Test
    fun `loading the same live link twice fetches once`() = runTest(testDispatcher) {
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

        viewModel.loadLive("ammar", "token-1")
        viewModel.loadLive("ammar", "token-1")

        assertThat(profiles.fetchCloudCount).isEqualTo(1)
        assertThat(viewModel.uiState.value.loadedOrNull?.name).isEqualTo("ammar")
    }

    @Test
    fun `loading the same snapshot twice keeps the loaded profile`() {
        profiles.decoded = ProfileShare(
            name = "أمّار",
            points = 0,
            level = "beginner",
            stats = ProfileStats(watched = 1),
            badgeIds = emptyList(),
        )
        viewModel.loadSnapshot("payload-1")
        profiles.decoded = null

        viewModel.loadSnapshot("payload-1")

        assertThat(viewModel.uiState.value.loadedOrNull?.name).isEqualTo("أمّار")
    }

    @Test
    fun `person items enrich with their name and portrait`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Success(
            SharedCloudProfile(
                username = "ammar",
                ratedCount = 0,
                likedCount = 1,
                watchlistCount = 0,
                lists = listOf(
                    SharedCloudList(
                        name = "قائمتي",
                        itemCount = 1,
                        items = listOf(SharedContentItem(key = "character:31:1399")),
                    ),
                ),
                listsHidden = false,
                likedItems = listOf(SharedContentItem(key = "person:31")),
            ),
        )
        browse.put(31, "توم هانكس", "/tom.jpg")

        viewModel.loadLive("ammar", "token-1")

        val profile = viewModel.uiState.value.loadedOrNull
        val liked = profile?.titles("liked")?.single()
        assertThat(liked?.title).isEqualTo("توم هانكس")
        assertThat(liked?.posterPath).isEqualTo("/tom.jpg")
        val listed = profile?.sections?.filterIsInstance<PublicProfileSection.Lists>()
            ?.single()?.lists?.single()?.items?.single()
        assertThat(listed?.title).isEqualTo("توم هانكس")
    }

    @Test
    fun `a refused token lands on the invalid state`() = runTest(testDispatcher) {
        profiles.sharedCloud = CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS)

        viewModel.loadLive("ammar", "revoked")

        assertThat(viewModel.uiState.value).isEqualTo(PublicProfileUiState.Invalid)
    }
}
