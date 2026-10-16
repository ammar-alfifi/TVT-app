package com.alfifi.tvtracker.core.domain.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * Adult-content protection (MODIFICATIONS §5.3). The list filter (dropping TMDB's `adult` flag) is
 * always on as defence in depth; this toggle gates the details/deep-link block and is on by default.
 */
interface ContentFilterSettings {

    /** `true` (default) hides adult-flagged titles from details/deep links. */
    val hideAdult: StateFlow<Boolean>

    suspend fun setHideAdult(value: Boolean)
}
