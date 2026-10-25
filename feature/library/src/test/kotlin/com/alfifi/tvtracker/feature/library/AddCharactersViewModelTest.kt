package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.CharacterCastMember
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.CharacterCastRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddCharactersViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeLibraryRepository()
    private val browse = FakeBrowseRepository()
    private val cast = FakeCharacterCastRepository()

    private fun viewModel(): AddCharactersViewModel {
        val viewModel = AddCharactersViewModel(library, browse, cast)
        viewModel.bind(LIST_ID)
        return viewModel
    }

    @Test
    fun `works already in the list are offered, without the other item kinds`() = runTest(testDispatcher) {
        library.listItems.value = mapOf(
            LIST_ID to listOf(
                workItem(key = "tv:1396", type = ListItemType.TV, title = "Breaking Bad"),
                workItem(key = "movie:603", type = ListItemType.MOVIE, title = "The Matrix"),
                workItem(key = "person:9", type = ListItemType.PERSON, title = "Someone"),
            ),
        )

        val state = viewModel().uiState.value

        assertThat(state.inListWorks.map { it.title })
            .containsExactly("Breaking Bad", "The Matrix")
            .inOrder()
        assertThat(state.inListWorks.map { it.isMovie }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `picking a work lists its roles with the TVmaze portrait`() = runTest(testDispatcher) {
        cast.members = listOf(
            CharacterCastMember(
                personId = 1,
                characterName = "Walter White",
                actorName = "Bryan Cranston",
                characterImageUrl = "https://tv/ww.jpg",
                actorProfilePath = "/bryan.jpg",
            ),
        )

        val viewModel = viewModel()
        viewModel.onPickWork(work())

        val state = viewModel.uiState.value
        assertThat(state.step).isEqualTo(CharacterPickerStep.CAST)
        val character = state.characters.single()
        assertThat(character.characterName).isEqualTo("Walter White")
        assertThat(character.actorName).isEqualTo("Bryan Cranston")
        assertThat(character.imagePath).isEqualTo("https://tv/ww.jpg")
        assertThat(character.added).isFalse()
    }

    @Test
    fun `confirming adds character keys with the role portrait and work context`() = runTest(testDispatcher) {
        cast.members = listOf(
            CharacterCastMember(
                personId = 1,
                characterName = "Walter White",
                actorName = "Bryan Cranston",
                characterImageUrl = "https://tv/ww.jpg",
            ),
            CharacterCastMember(
                personId = 3,
                characterName = "Jesse Pinkman",
                actorName = "Aaron Paul",
                actorProfilePath = "/aaron.jpg",
            ),
        )
        val viewModel = viewModel()
        viewModel.onPickWork(work())
        viewModel.onToggle(1)
        viewModel.onToggle(3)

        viewModel.onConfirm()

        val added = library.addedItems.map { it.second }
        assertThat(added.map { it.first.itemKey })
            .containsExactly("character:1:1396", "character:3:1396")
            .inOrder()
        val walter = added.first().second
        assertThat(walter.title).isEqualTo("Walter White")
        assertThat(walter.subtitle).isEqualTo("Bryan Cranston")
        assertThat(walter.workTitle).isEqualTo("Breaking Bad")
        assertThat(walter.imagePath).isEqualTo("https://tv/ww.jpg")
        assertThat(walter.imageKind).isEqualTo(ListImageKind.PROFILE)
        // The actor's TMDB profile still stands in when TVmaze has no picture of the role.
        assertThat(added[1].second.imagePath).isEqualTo("/aaron.jpg")
        assertThat(viewModel.uiState.value.message).isEqualTo(CharacterMessage.Added(2))
    }

    @Test
    fun `an already added role is shown as added and cannot be selected twice`() = runTest(testDispatcher) {
        library.listItems.value = mapOf(
            LIST_ID to listOf(
                workItem(key = "character:1:1396", type = ListItemType.CHARACTER, title = "Walter White"),
            ),
        )
        cast.members = listOf(
            CharacterCastMember(personId = 1, characterName = "Walter White", actorName = "Bryan Cranston"),
        )
        val viewModel = viewModel()

        viewModel.onPickWork(work())

        assertThat(viewModel.uiState.value.characters.single().added).isTrue()
        viewModel.onToggle(1)
        assertThat(viewModel.uiState.value.selected).isEmpty()
    }

    @Test
    fun `a work that cannot be read offers a retry instead of an empty cast`() = runTest(testDispatcher) {
        cast.returnsNull = true

        val viewModel = viewModel()
        viewModel.onPickWork(work())

        assertThat(viewModel.uiState.value.error).isTrue()
        assertThat(viewModel.uiState.value.characters).isEmpty()
    }

    @Test
    fun `searching returns movies and series as pickable works`() = runTest(testDispatcher) {
        browse.results = listOf(
            SearchResult.Media(media(1, "tv", "Breaking Bad", "2008-01-20")),
            SearchResult.Media(media(2, "movie", "The Matrix", "1999-03-31")),
            SearchResult.Person(PersonSummary(3, "Keanu Reeves", null, "Acting")),
        )
        val viewModel = viewModel()

        viewModel.onQueryChange("ma")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.results.map { it.title }).containsExactly("Breaking Bad", "The Matrix").inOrder()
        assertThat(state.results.map { it.isMovie }).containsExactly(false, true).inOrder()
        assertThat(state.searching).isFalse()
    }

    private fun work() = CharacterWorkOption(
        mediaId = SHOW_ID,
        title = "Breaking Bad",
        year = "2008",
        posterPath = "/show.jpg",
    )

    private fun workItem(key: String, type: ListItemType, title: String) = ListItem(
        itemKey = key,
        itemType = type,
        title = title,
        subtitle = null,
        workTitle = null,
        imagePath = "/p.jpg",
        imageKind = ListImageKind.POSTER,
        personalRating = null,
        customImagePath = null,
        position = 0,
    )

    private fun media(id: Long, kind: String, title: String, date: String) = MediaSummary(
        mediaId = id,
        mediaType = kind,
        title = title,
        originalTitle = null,
        posterPath = null,
        backdropPath = null,
        overview = null,
        releaseDate = date,
    )

    private class FakeCharacterCastRepository : CharacterCastRepository {

        var members: List<CharacterCastMember>? = emptyList()
        var returnsNull = false
        val requested = mutableListOf<Pair<Long, Boolean>>()

        override suspend fun cast(mediaId: Long, isMovie: Boolean): List<CharacterCastMember>? {
            requested += mediaId to isMovie
            return if (returnsNull) null else members
        }
    }

    private class FakeBrowseRepository : BrowseRepository {

        var results: List<SearchResult> = emptyList()

        override fun browsePaging(filters: BrowseFilters) = error("unused")

        override suspend fun refresh(filters: BrowseFilters) = Unit

        override suspend fun genres(kind: MediaKind, language: String): List<Genre> = emptyList()

        override suspend fun watchProviders(
            kind: MediaKind,
            region: String,
            language: String,
        ): List<WatchProvider> = emptyList()

        override suspend fun search(query: String, language: String): List<SearchResult> = results

        override suspend fun personDetail(personId: Long, language: String): PersonDetail =
            PersonDetail(
                person = PersonSummary(personId, "Person", null, null),
                biography = null,
                birthday = null,
                placeOfBirth = null,
                credits = emptyList(),
            )
    }

    private companion object {
        const val LIST_ID = 7L
        const val SHOW_ID = 1396L
    }
}
