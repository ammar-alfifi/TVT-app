package com.alfifi.tvtracker.core.data.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * `runCatching` for suspend work: a cancellation is never a result. Swallowing it defeats
 * caller timeouts and can be recorded as a real (negative) answer by the chain that follows.
 */
@Suppress("TooGenericExceptionCaught") // the boundary converts every failure to a Result
internal suspend fun <T> runSuspendingCatching(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

/**
 * Runs [transform] over the receiver with at most [limit] in flight, preserving order.
 *
 * Shared by the ratings chain and the web import: both fan out over a list of titles whose answers
 * are independent, and both must stay gentle enough that the host does not start refusing.
 */
internal suspend fun <T, R> Iterable<T>.mapParallel(
    limit: Int,
    transform: suspend (T) -> R,
): List<R> = coroutineScope {
    val semaphore = Semaphore(limit.coerceAtLeast(1))
    map { item -> async { semaphore.withPermit { transform(item) } } }.awaitAll()
}
