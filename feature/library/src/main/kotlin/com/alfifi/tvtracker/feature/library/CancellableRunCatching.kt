package com.alfifi.tvtracker.feature.library

import kotlinx.coroutines.CancellationException

/**
 * `runCatching` for suspend work in this feature: cancellation is never a result.
 * Swallowing it let a superseded search/load paint its failure over the newer request's state.
 */
@Suppress("TooGenericExceptionCaught") // the boundary converts every failure to a Result
internal suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }
