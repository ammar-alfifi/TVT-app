package com.alfifi.tvtracker.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
            _onboardingCompleted.value = settings.isOnboardingCompleted()
        }
    }

    /** Persists the completion flag and publishes it so the nav graph can react immediately. */
    fun markCompleted() {
        viewModelScope.launch {
            settings.setOnboardingCompleted(true)
            _onboardingCompleted.value = true
        }
    }
}
