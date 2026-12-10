package com.alfifi.tvtracker.core.common.base

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen

/**
 * Keeps a long-lived flow alive across a terminal read error.
 *
 * `.catch { emit(default) }` used to be the house pattern, but `catch` *completes* the flow
 * after emitting: one corrupt read (or a wrong-typed stored value) froze every collector of
 * the session on the default forever, because nothing resubscribed. This operator emits the
 * default, waits briefly (so a permanently corrupt file cannot hot-loop), and resubscribes —
 * the next healthy read then reaches collectors again in the same session.
 *
 * [onError] runs before each retry (e.g. removing a wrong-typed key so the next attempt can
 * succeed); [default] is what collectors see while the source is unreadable. The pause backs
 * off exponentially (capped) so a permanently corrupt file cannot hot-loop forever.
 */
fun <T> Flow<T>.retryWithDefault(
    default: T,
    delayMillis: Long = RETRY_DELAY_MILLIS,
    onError: suspend (Throwable) -> Unit = {},
): Flow<T> = retryWhen { cause, attempt ->
    if (cause is CancellationException) {
        false
    } else {
        onError(cause)
        emit(default)
        delay(backoffMillis(delayMillis, attempt))
        true
    }
}

/** 500ms doubling per consecutive failure, capped so a healthy read still resumes promptly. */
private fun backoffMillis(baseMillis: Long, attempt: Long): Long {
    val shift = attempt.coerceIn(0L, 6L)
    return (baseMillis shl shift.toInt()).coerceAtMost(MAX_RETRY_DELAY_MILLIS)
}

private const val RETRY_DELAY_MILLIS = 500L
private const val MAX_RETRY_DELAY_MILLIS = 30_000L
