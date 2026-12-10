package com.alfifi.tvtracker.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.OnboardingSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds the first-run tour completion flag.
 *
 * The flag is read from DataStore once on creation and persisted again whenever the tour is left.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: OnboardingSettings,
) : ViewModel() {

    private val _onboardingCompleted = MutableStateFlow<Boolean?>(null)

    /** null until the first DataStore read lands; the nav graph gates its start keys on it. */
    val onboardingCompleted: StateFlow<Boolean?> = _onboardingCompleted.asStateFlow()

    init {
        viewModelScope.launch {
            // A failed read must still publish: the nav graph shows a blank box while this
            // stays null. Treat the tour as not completed (it can be skipped/watched again).
            _onboardingCompleted.value = runCatchingCancellable {
                kotlinx.coroutines.withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
                    settings.isOnboardingCompleted()
                }
            }.getOrNull() ?: false
        }
    }

    private companion object {
        const val READ_TIMEOUT_MILLIS = 2_000L
    }

    /** Persists the completion flag and publishes it so the nav graph can react immediately. */
    fun markCompleted() {
        _onboardingCompleted.value = true
        viewModelScope.launch {
            runCatchingCancellable { settings.setOnboardingCompleted(true) }
        }
    }
}
