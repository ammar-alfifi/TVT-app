package com.alfifi.tvtracker.tour

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.FirstRunTourSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Holds the first-run tour seen flag.
 *
 * The flag is read from DataStore once on creation and persisted again whenever the tour is
 * finished or skipped; finishing and skipping both count as seen, so nobody is nagged twice.
 */
@HiltViewModel
class FirstRunTourViewModel @Inject constructor(
    private val settings: FirstRunTourSettings,
) : ViewModel() {

    private val _tourSeen = MutableStateFlow<Boolean?>(null)

    /** null until the first DataStore read lands; the shell holds its first frame on it. */
    val tourSeen: StateFlow<Boolean?> = _tourSeen.asStateFlow()

    init {
        viewModelScope.launch {
            // A failed read must still publish: the shell shows a blank box while this stays
            // null. Treat the tour as not seen (it can be skipped, and replayed from Settings).
            _tourSeen.value = runCatchingCancellable {
                withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
                    settings.isFirstRunTourSeen()
                }
            }.getOrNull() ?: false
        }
    }

    private companion object {
        const val READ_TIMEOUT_MILLIS = 2_000L
    }

    /** Persists the seen flag and publishes it so the shell can react immediately. */
    fun markSeen() {
        _tourSeen.value = true
        viewModelScope.launch {
            runCatchingCancellable { settings.setFirstRunTourSeen() }
        }
    }
}
