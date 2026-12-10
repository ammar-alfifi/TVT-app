package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the import dialog is showing right now. */
data class ImportWebListUiState(
    val preview: WebImportPreview? = null,
    val report: WebImportReport? = null,
    val mode: WebImportMode = WebImportMode.SKIP_EXISTING,
    val busy: Boolean = false,
    /** The payload could not be read as a web backup. */
    val invalid: Boolean = false,
    /** The payload was valid but the write failed — a different remedy than «not a backup». */
    val failed: Boolean = false,
    val source: WebImportSource = WebImportSource.BACKUP_FILE,
) {
    val hasPreview: Boolean get() = preview != null
}

/**
 * Drives "استيراد من الويب": read the payload → show exactly what will be added → import → report.
 *
 * Nothing is written before the user confirms, and the size of the payload is the only thing the
 * screen needs to know about the file — the parsing itself happens in `WebImportRepository`.
 */
@HiltViewModel
class ImportWebListViewModel @Inject constructor(
    private val importer: WebImportRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportWebListUiState())
    val uiState: StateFlow<ImportWebListUiState> = _uiState.asStateFlow()

    private var payload: String? = null
    private var inspectJob: kotlinx.coroutines.Job? = null
    private var importJob: kotlinx.coroutines.Job? = null

    /** Accepts the raw file body or a pasted share link. */
    fun onPayloadLoaded(text: String, source: WebImportSource) {
        payload = text
        inspectJob?.cancel()
        _uiState.update { it.copy(busy = true, invalid = false, source = source, report = null) }
        inspectJob = viewModelScope.launch {
            val preview = runCatchingCancellable { importer.inspect(text) }.getOrNull()
            // Only the current payload's preview may land: a slow inspect for the previous
            // text must never describe the payload the user is about to confirm.
            if (payload == text) {
                _uiState.update {
                    it.copy(
                        busy = false,
                        preview = preview,
                        invalid = preview == null,
                    )
                }
            }
        }
    }

    fun onModeChange(mode: WebImportMode) = _uiState.update { it.copy(mode = mode) }

    fun onConfirm() {
        if (_uiState.value.busy || importJob?.isActive == true) return
        val text = payload ?: return
        val source = _uiState.value.source
        val mode = _uiState.value.mode
        _uiState.update { it.copy(busy = true) }
        importJob = viewModelScope.launch {
            val report = runCatchingCancellable { importer.import(text, source, mode) }.getOrNull()
            if (payload != text) return@launch
            // A failed write is not an unreadable file: the preview was already built, so blaming
            // the backup sent the user to re-download something that was fine.
            _uiState.update {
                it.copy(busy = false, report = report, failed = report == null)
            }
        }
    }

    fun onReset() {
        inspectJob?.cancel()
        importJob?.cancel()
        payload = null
        _uiState.value = ImportWebListUiState()
    }
}
