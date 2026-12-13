package com.alfifi.tvtracker.core.common.base

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Test

/**
 * The one canonical suspend `runCatching`: cancellation must never become a [kotlin.Result]
 * failure, or a superseded job paints its failure over the newer request's state.
 */
class CancellableRunCatchingTest {

    @Test
    fun `a successful block returns its value`() = runTest {
        val result = runCatchingCancellable { 42 }

        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isEqualTo(42)
    }

    @Test
    fun `a failing block returns the failure instead of throwing`() = runTest {
        val boom = IllegalStateException("boom")

        val result = runCatchingCancellable { throw boom }

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isSameInstanceAs(boom)
    }

    @Test
    fun `cancellation is rethrown, never wrapped as a failure`() = runTest {
        val cancelled = CancellationException("gone")
        var thrown: Throwable? = null
        try {
            runCatchingCancellable { throw cancelled }
        } catch (error: CancellationException) {
            thrown = error
        }

        assertThat(thrown).isSameInstanceAs(cancelled)
    }

    @Test
    fun `a timeout cancellation is rethrown too`() = runTest {
        var thrown: Throwable? = null
        try {
            runCatchingCancellable { withTimeout(1L) { delay(Long.MAX_VALUE) } }
        } catch (error: CancellationException) {
            thrown = error
        }

        assertThat(thrown).isInstanceOf(TimeoutCancellationException::class.java)
    }
}
