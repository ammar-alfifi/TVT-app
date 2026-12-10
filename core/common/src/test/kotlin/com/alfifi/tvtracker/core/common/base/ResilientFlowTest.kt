package com.alfifi.tvtracker.core.common.base

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A terminal read must not freeze collectors on the default for the life of the process. */
class ResilientFlowTest {

    @Test
    fun `a flow that fails once emits the default, resubscribes, and delivers the recovery`() =
        runTest {
            var attempts = 0
            val source = flow {
                attempts++
                if (attempts == 1) {
                    emit("before")
                    throw IllegalStateException("corrupt read")
                }
                emit("recovered")
            }

            source.retryWithDefault(default = "fallback").test {
                assertThat(awaitItem()).isEqualTo("before")
                assertThat(awaitItem()).isEqualTo("fallback")
                assertThat(awaitItem()).isEqualTo("recovered")
                awaitComplete()
            }
            assertThat(attempts).isEqualTo(2)
        }

    @Test
    fun `cancellation is never converted into the default`() = runTest {
        val source = flow<String> { throw CancellationException("gone") }

        val deferred = async { source.retryWithDefault(default = "fallback").first() }
        var thrown: Throwable? = null
        try {
            deferred.await()
        } catch (error: CancellationException) {
            thrown = error
        }
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }
}
