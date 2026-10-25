package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.feature.library.data.ContinueWatchingPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [ContinueWatchingPreferences] for the library ViewModel tests. */
internal class FakeContinueWatchingPreferences : ContinueWatchingPreferences {

    private val collapsedState = MutableStateFlow(false)
    private val dismissedState = MutableStateFlow<Map<Long, Int>>(emptyMap())

    /** Every collapse value the ViewModel wrote, in call order. */
    val collapseWrites = mutableListOf<Boolean>()

    override val collapsed: Flow<Boolean> = collapsedState
    override val dismissed: Flow<Map<Long, Int>> = dismissedState

    /** Simulates a value restored from disk. */
    fun emitCollapsed(collapsed: Boolean) {
        collapsedState.value = collapsed
    }

    override suspend fun setCollapsed(collapsed: Boolean) {
        collapseWrites += collapsed
        collapsedState.value = collapsed
    }

    override suspend fun dismiss(mediaId: Long, watchedEpisodes: Int) {
        dismissedState.value = dismissedState.value + (mediaId to watchedEpisodes)
    }

    override suspend fun restore(mediaId: Long) {
        dismissedState.value = dismissedState.value - mediaId
    }
}
