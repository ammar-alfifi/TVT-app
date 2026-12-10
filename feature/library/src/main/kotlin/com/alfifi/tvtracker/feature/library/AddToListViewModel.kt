package com.alfifi.tvtracker.feature.library
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the "add to list" sheet. Membership is observed per title, so the check marks stay correct
 * even when the same title is edited from the library screen in the background.
 */
@HiltViewModel
class AddToListViewModel @Inject constructor(
    private val repository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddToListUiState())
    val uiState: StateFlow<AddToListUiState> = _uiState.asStateFlow()

    private var membershipJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeLists().collect { lists ->
                // A smart list fills itself: offering it as a destination would accept a tap that
                // silently writes nothing.
                _uiState.update {
                    it.copy(lists = lists.filterNot { list -> list.kind is CustomListKind.Smart }, loading = false)
                }
            }
        }
    }

    /** Binds the sheet to a title (called every time it opens). */
    fun load(media: MediaSummary) {
        _uiState.update { it.copy(target = media, newListName = "", feedback = null) }
        membershipJob?.cancel()
        val key = media.toListItemRef().itemKey
        membershipJob = viewModelScope.launch {
            repository.observeListIdsFor(key)
                .collect { ids -> _uiState.update { it.copy(memberListIds = ids) } }
        }
    }

    fun onToggleMembership(listId: Long) {
        val state = _uiState.value
        val media = state.target ?: return
        val isMember = listId in state.memberListIds
        val listName = state.lists.firstOrNull { it.id == listId }?.name.orEmpty()
        viewModelScope.launch {
            // «أُضيف»/«أُزيل» only follow a write Room accepted; a failure says so instead.
            val written = writeOrFail {
                if (isMember) {
                    repository.removeFromList(listId, media.toListItemRef().itemKey)
                } else {
                    repository.addToList(listId, media.toListItemRef(), media.toListItemSnapshot())
                }
            }
            if (!written) return@launch
            _uiState.update {
                it.copy(
                    feedback = if (isMember) {
                        AddToListFeedback.Removed(listName)
                    } else {
                        AddToListFeedback.Added(listName)
                    },
                )
            }
        }
    }

    /** Lets the sheet hide its inline confirmation once the user has seen it. */
    fun onFeedbackShown() = _uiState.update { it.copy(feedback = null) }

    fun onNewListNameChange(value: String) = _uiState.update { it.copy(newListName = value) }

    fun onCreateAndAdd() {
        val media = _uiState.value.target ?: return
        val name = _uiState.value.newListName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            // One transaction: a failed add rolls the fresh list back instead of leaving an
            // empty list behind while the user reads «أُضيفت».
            val written = writeOrFail {
                repository.createListWithItem(
                    name,
                    null,
                    null,
                    media.toListItemRef(),
                    media.toListItemSnapshot(),
                )
            }
            if (!written) return@launch
            _uiState.update {
                it.copy(newListName = "", feedback = AddToListFeedback.Added(name))
            }
        }
    }

    /**
     * Runs one membership write, reporting [AddToListFeedback.WriteFailed] instead of killing the
     * coroutine silently. A success confirmation only ever follows a write Room accepted.
     */
    private suspend fun writeOrFail(write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        _uiState.update { it.copy(feedback = AddToListFeedback.WriteFailed) }
        false
    }
}

/** A movie/series summary maps to its web-compatible key (MODIFICATIONS §2.1). */
internal fun MediaSummary.toListItemRef(): ListItemRef =
    if (mediaType == "tv") ListItemRef.Series(mediaId) else ListItemRef.Movie(mediaId)

/** Display snapshot captured at add time (offline-first rendering). */
internal fun MediaSummary.toListItemSnapshot(): ListItemSnapshot = ListItemSnapshot(
    title = title,
    subtitle = releaseDate?.take(4),
    imagePath = posterPath,
    // The classification inputs ride in the meta so the row can answer «anime» offline,
    // exactly like a resolver-built snapshot does.
    meta = ListMeta(
        genreIds = genreIds,
        originCountries = originCountries,
        originalLanguage = originalLanguage,
    ),
)
