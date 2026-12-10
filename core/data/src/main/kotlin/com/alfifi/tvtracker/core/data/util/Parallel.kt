package com.alfifi.tvtracker.core.data.util

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// The suspend-catching helper lives in core:common as runCatchingCancellable (the one
// canonical implementation); this file keeps only the parallel fan-out.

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
