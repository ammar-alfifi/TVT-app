package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Profile state holder: the header, the live counters, the unlocked badges and the tab grids.
 * The grids reuse [LibraryRepository], so the profile and the library never disagree.
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    /** Non-null while a custom-list tab is selected. */
    private val selectedListId = MutableStateFlow<Long?>(null)

    init {
        viewModelScope.launch {
            profiles.observeProfile().collect { value -> _uiState.update { it.copy(profile = value) } }
        }
        viewModelScope.launch {
            profiles.observeStats().collect { value ->
                _uiState.update { it.copy(stats = value, loading = false) }
            }
        }
        viewModelScope.launch {
            profiles.observeBadges().collect { value -> _uiState.update { it.copy(badges = value) } }
        }
        viewModelScope.launch {
            profiles.observeDashboard().collect { value -> _uiState.update { it.copy(dashboard = value) } }
        }
        viewModelScope.launch {
            library.observeRated().collect { value -> _uiState.update { it.copy(rated = value) } }
        }
        viewModelScope.launch {
            library.observeWatchlist().collect { value -> _uiState.update { it.copy(watchlist = value) } }
        }
        viewModelScope.launch {
            library.observeLists().collect { value -> _uiState.update { it.copy(lists = value) } }
        }
        viewModelScope.launch {
            selectedListId
                .flatMapLatest { listId ->
                    if (listId == null) flowOf(emptyList()) else library.observeListItems(listId)
                }
                .collect { value -> _uiState.update { it.copy(listItems = value) } }
        }
    }

    fun onTabSelect(tab: ProfileTab) {
        selectedListId.value = (tab as? ProfileTab.CustomList)?.listId
        _uiState.update { it.copy(selectedTab = tab, sort = ProfileSort.RECENT) }
    }

    fun onSortSelect(sort: ProfileSort) = _uiState.update { it.copy(sort = sort) }

    fun onSaveProfile(name: String, imageUrl: String, coverUrl: String) {
        viewModelScope.launch { profiles.updateProfile(name, imageUrl, coverUrl) }
    }

    /** Builds the self-contained share link for the current snapshot. */
    suspend fun shareLink(): String = profiles.shareLink()
}
