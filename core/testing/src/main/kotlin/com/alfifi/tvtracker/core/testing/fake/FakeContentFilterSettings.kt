package com.alfifi.tvtracker.core.testing.fake

import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** In-memory [ContentFilterSettings] shared by the details/data tests; hides adult by default. */
class FakeContentFilterSettings(
    initial: Boolean = true,
) : ContentFilterSettings {

    private val state = MutableStateFlow(initial)

    override val hideAdult: StateFlow<Boolean> = state

    override suspend fun setHideAdult(value: Boolean) {
        state.value = value
    }
}
