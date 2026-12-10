package com.alfifi.tvtracker.core.common.base

import kotlinx.coroutines.CancellationException

/**
 * `runCatching` for suspend work: cancellation is never a result. Swallowing it let a
 * superseded job paint its failure over the newer request's state (and defeated caller
 * timeouts), so the one canonical helper always rethrows it. Formerly `feature:library`'s
 * private copy; it lives in `core:common` because several features need the same rule and
 * features may not depend on each other.
 *
 * The return type is spelled `kotlin.Result` because this package has its own `Result`.
 */
@Suppress("TooGenericExceptionCaught") // the boundary converts every failure to a Result
suspend fun <T> runCatchingCancellable(block: suspend () -> T): kotlin.Result<T> =
    try {
        kotlin.Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        kotlin.Result.failure(error)
    }
