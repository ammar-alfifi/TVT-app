package com.alfifi.tvtracker.application

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-shot signal that the stored preferences (language, title/poster languages) have been applied.
 *
 * Applying them used to happen inside `Application.onCreate` through `runBlocking`, which blocked the
 * main thread on a DataStore read before the first frame (BUG-04). The read now runs on the
 * application scope and the UI waits for this flag instead: one empty frame, never a stalled one.
 */
@Singleton
class AppStartup @Inject constructor() {

    private val mutableReady = MutableStateFlow(false)

    /** `false` until the stored preferences are applied; the UI renders a blank frame meanwhile. */
    val ready: StateFlow<Boolean> = mutableReady.asStateFlow()

    /** The snapshot read before the gate opens, so the first UI frame uses stored values. */
    private val mutablePreferences = MutableStateFlow<AppPreferences?>(null)
    val preferences: StateFlow<AppPreferences?> = mutablePreferences.asStateFlow()

    /** Idempotent: a second call is a no-op. */
    fun markReady(preferences: AppPreferences? = null) {
        if (preferences != null) mutablePreferences.value = preferences
        mutableReady.value = true
    }
}

/**
 * How long the UI waits for the stored preferences before it opens with the defaults.
 *
 * The gate is the only thing between the process start and the first frame, so it needs a floor:
 * a DataStore read that never completes (corrupt file, blocked I/O) would otherwise leave the app
 * on a blank screen with no way out.
 */
internal const val STARTUP_TIMEOUT_MS = 2_000L

/**
 * Runs [block] under the startup deadline; `null` means the deadline passed.
 *
 * A separate function rather than an inline `withTimeoutOrNull` so the fallback is pinned by a
 * test: the interesting case (a read that never returns) cannot be produced by the real store.
 */
internal suspend fun <T> withStartupTimeout(block: suspend () -> T): T? =
    withTimeoutOrNull(STARTUP_TIMEOUT_MS) { block() }
