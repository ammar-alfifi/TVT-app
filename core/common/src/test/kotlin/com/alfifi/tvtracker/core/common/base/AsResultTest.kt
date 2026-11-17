package com.alfifi.tvtracker.core.common.base

import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.base.Failure
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException

/** The error type a user sees is decided here, and the original message must survive the mapping. */
class AsResultTest {

    @Test
    fun `loading comes before the value and completion`() = runTest {
        flowOf("ready").asResult().test {
            assertThat(awaitItem()).isEqualTo(Result.Loading)
            assertThat(awaitItem()).isEqualTo(Result.Success("ready"))
            awaitComplete()
        }
    }

    @Test
    fun `each failure kind keeps its own message`() = runTest {
        val cases = listOf(
            UnknownHostException("host-not-found") to Failure.NoInternet::class.java,
            SocketTimeoutException("socket-timed-out") to Failure.NoInternet::class.java,
            TimeoutException("wait-timed-out") to Failure.Timeout::class.java,
            IllegalStateException("unexpected-state") to Failure.Unknown::class.java,
        )

        cases.forEach { (error, expected) ->
            failingFlow<String>(error).asResult().test {
                assertThat(awaitItem()).isEqualTo(Result.Loading)
                val result = awaitItem() as Result.Error
                assertThat(result.failure).isInstanceOf(expected)
                assertThat((result.failure as Failure).msg).isEqualTo(error.message)
                awaitComplete()
            }
        }
    }

    private fun <T : Any> failingFlow(error: Throwable) = flow<T> { throw error }
}
