package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
        loadedKey = item.key
        job?.cancel()
        _uiState.value = UiState(loading = true)
        job = viewModelScope.launch {
            val choices = runCatching { repository.choices(item) }.getOrDefault(emptyList())
            _uiState.value = UiState(
                loading = false,
                choices = choices,
                failed = choices.isEmpty(),
            )
        }
    }
}
