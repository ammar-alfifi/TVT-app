package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The remote pictures offered for one list item, loaded when its image sheet opens. */
@HiltViewModel
class ItemImageViewModel @Inject constructor(
    private val repository: ImageChoicesRepository,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val choices: List<ImageChoice> = emptyList(),
        val failed: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadedKey: String? = null
    private var job: Job? = null

    fun load(item: ListItem) {
        if (loadedKey == item.key) return
        loadChoices(item)
    }

    /** Re-fetches the same item after a failed request; [load]'s guard would skip it otherwise. */
    fun retry(item: ListItem) {
        loadChoices(item)
    }

    private fun loadChoices(item: ListItem) {
        loadedKey = item.key
        job?.cancel()
        _uiState.value = UiState(loading = true)
        job = viewModelScope.launch {
            val result = runCatchingCancellable { repository.choices(item) }
            // Key-scoped publish guard: cancelling the prior job is not enough on its own,
            // because a fetch that ignores cancellation (or finishes just as a newer load
            // starts) would otherwise overwrite the newer item's choices/loading state.
            if (loadedKey != item.key) return@launch
            _uiState.value = UiState(
                loading = false,
                choices = result.getOrDefault(emptyList()),
                failed = result.isFailure,
            )
        }
    }
}
