package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Achievements screen state holder: catalog grid + unlock ledger. */
@HiltViewModel
class BadgesViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BadgesUiState())
    val uiState: StateFlow<BadgesUiState> = _uiState.asStateFlow()

    private var collectJob: Job? = null

    init {
        startCollecting()
    }

    /** «إعادة المحاولة» after a failed stream: a terminal catch used to strand the screen. */
    fun onRetry() = startCollecting()

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = viewModelScope.launch {
            try {
                profiles.observeBadges().collect { value ->
                    _uiState.update { it.copy(badges = value, failed = false) }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update { it.copy(failed = true) }
            }
        }
    }

    fun onCategorySelect(category: BadgeCategory?) = _uiState.update { it.copy(category = category) }
}
