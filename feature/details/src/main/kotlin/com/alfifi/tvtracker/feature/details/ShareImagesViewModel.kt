package com.alfifi.tvtracker.feature.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The remote pictures the share sheet offers for its poster and cover slots, loaded when the
 * sheet opens — the same offer the lists' image picker makes, fetched through the one
 * [ImageChoicesRepository]. Each kind loads and fails on its own: posters arriving must not
 * wait for backdrops, and one failed fetch must not blank the other row.
 *
 * Selections themselves stay in the sheet (they are export-session state, like its format and
 * layout — never the title's own artwork, and never persisted): this holder only supplies the
 * choices. A device pick is held as the picker's temporary Uri grant and drawn straight from
 * it; nothing is copied to storage for the share card.
 */
@HiltViewModel
class ShareImagesViewModel @Inject constructor(
    private val repository: ImageChoicesRepository,
) : ViewModel() {

    data class UiState(
        val posters: List<ImageChoice> = emptyList(),
        val postersLoading: Boolean = false,
        val postersFailed: Boolean = false,
        val backdrops: List<ImageChoice> = emptyList(),
        val backdropsLoading: Boolean = false,
        val backdropsFailed: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadedKey: String? = null
    private var mediaType: String = ""
    private var mediaId: Long = 0L
    private var postersJob: Job? = null
    private var backdropsJob: Job? = null

    fun load(mediaType: String, mediaId: Long) {
        val key = "$mediaType:$mediaId"
        if (loadedKey == key) return
        loadedKey = key
        this.mediaType = mediaType
        this.mediaId = mediaId
        loadKinds()
    }

    /** Re-fetches both kinds after a failure; [load]'s guard would skip it otherwise. */
    fun retry() {
        if (loadedKey == null) return
        loadKinds()
    }

    private fun loadKinds() {
        postersJob?.cancel()
        backdropsJob?.cancel()
        _uiState.value = UiState(postersLoading = true, backdropsLoading = true)
        postersJob = viewModelScope.launch {
            runCatchingCancellable { repository.posters(mediaType, mediaId) }
                .onSuccess { choices ->
                    _uiState.update {
                        it.copy(posters = choices, postersLoading = false, postersFailed = false)
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(postersLoading = false, postersFailed = true) }
                }
        }
        backdropsJob = viewModelScope.launch {
            runCatchingCancellable { repository.backdrops(mediaType, mediaId) }
                .onSuccess { choices ->
                    _uiState.update {
                        it.copy(backdrops = choices, backdropsLoading = false, backdropsFailed = false)
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(backdropsLoading = false, backdropsFailed = true) }
                }
        }
    }
}
