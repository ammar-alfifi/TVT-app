package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * The Bot API's error vocabulary: which answers are final, which are retryable, and how long to
 * wait. Every branch of the parser is exercised against real error bodies.
 */
class TelegramErrorsTest {

    @Test
    fun `a rate limit carries the stated wait`() {
        val failure = TelegramErrors.failureOf(429, "Too Many Requests", 17)

        assertThat(failure).isEqualTo(CloudResult.Failure(CloudFailure.RATE_LIMITED, "Too Many Requests", 17))
    }

    @Test
    fun `a rate limit without a stated wait still retries for one second`() {
        val failure = TelegramErrors.failureOf(429, null, null)

        assertThat(failure).isEqualTo(CloudResult.Failure(CloudFailure.RATE_LIMITED, null, 1))
    }

    @Test
    fun `auth answers are permanent, not retryable`() {
        assertThat(TelegramErrors.failureOf(401, "Unauthorized", null).reason)
            .isEqualTo(CloudFailure.INVALID_CREDENTIALS)
        assertThat(TelegramErrors.failureOf(403, "Forbidden", null).reason)
            .isEqualTo(CloudFailure.INVALID_CREDENTIALS)
    }

    @Test
    fun `every server answer is a server failure`() {
        for (code in listOf(500, 502, 503, 504)) {
            assertThat(TelegramErrors.failureOf(code, "boom", null).reason).isEqualTo(CloudFailure.SERVER)
        }
    }

    @Test
    fun `a client answer is final and reads as not found`() {
        assertThat(TelegramErrors.failureOf(400, "message to forward not found", null))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND, "message to forward not found"))
    }

    @Test
    fun `a missing code reads as not found`() {
        assertThat(TelegramErrors.failureOf(null, null, null).reason).isEqualTo(CloudFailure.NOT_FOUND)
    }

    @Test
    fun `the rate limit wait is obeyed literally`() {
        val wait = TelegramErrors.waitMillis(
            CloudResult.Failure(CloudFailure.RATE_LIMITED, retryAfterSeconds = 17),
            attempt = 0,
        )

        assertThat(wait).isEqualTo(17_000L)
    }

    @Test
    fun `the rate limit wait is honored literally beyond a minute`() {
        val wait = TelegramErrors.waitMillis(
            CloudResult.Failure(CloudFailure.RATE_LIMITED, retryAfterSeconds = 180),
            attempt = 2,
        )

        assertThat(wait).isEqualTo(180_000L)
    }

    @Test
    fun `a zero, missing, or negative wait becomes the one-second floor`() {
        val zero = TelegramErrors.waitMillis(
            CloudResult.Failure(CloudFailure.RATE_LIMITED, retryAfterSeconds = 0),
            attempt = 0,
        )
        val missing = TelegramErrors.waitMillis(
            CloudResult.Failure(CloudFailure.RATE_LIMITED, retryAfterSeconds = null),
            attempt = 0,
        )
        val negative = TelegramErrors.waitMillis(
            CloudResult.Failure(CloudFailure.RATE_LIMITED, retryAfterSeconds = -5),
            attempt = 0,
        )

        assertThat(zero).isEqualTo(1_000L)
        assertThat(missing).isEqualTo(1_000L)
        assertThat(negative).isEqualTo(1_000L)
    }

    @Test
    fun `any other failure backs off linearly with the attempt`() {
        val failure = CloudResult.Failure(CloudFailure.SERVER)

        assertThat(TelegramErrors.waitMillis(failure, attempt = 0)).isEqualTo(1_000L)
        assertThat(TelegramErrors.waitMillis(failure, attempt = 1)).isEqualTo(2_000L)
        assertThat(TelegramErrors.waitMillis(failure, attempt = 2)).isEqualTo(3_000L)
    }

    @Test
    fun `a full error body parses to code, description and wait`() {
        val error = httpError(
            429,
            """{"ok":false,"error_code":429,"description":"Too Many Requests",""" +
                """"parameters":{"retry_after":17}}""",
        )

        assertThat(TelegramErrors.parse(error, json))
            .isEqualTo(TelegramErrors.Parsed(code = 429, description = "Too Many Requests", retryAfter = 17))
    }

    @Test
    fun `an empty object parses to nothing known`() {
        val error = httpError(400, "{}")

        assertThat(TelegramErrors.parse(error, json)).isEqualTo(TelegramErrors.Parsed())
    }

    @Test
    fun `a non-object body parses to nothing known`() {
        val array = httpError(500, "[1,2]")
        val text = httpError(500, "\"just text\"")

        assertThat(TelegramErrors.parse(array, json)).isEqualTo(TelegramErrors.Parsed())
        assertThat(TelegramErrors.parse(text, json)).isEqualTo(TelegramErrors.Parsed())
    }

    @Test
    fun `a malformed body parses to nothing known`() {
        val error = httpError(500, "{")

        assertThat(TelegramErrors.parse(error, json)).isEqualTo(TelegramErrors.Parsed())
    }

    @Test
    fun `fields of the wrong shape degrade to null`() {
        val error = httpError(
            400,
            """{"error_code":"soon","description":{"a":1},"parameters":"none"}""",
        )

        assertThat(TelegramErrors.parse(error, json)).isEqualTo(TelegramErrors.Parsed())
    }

    @Test
    fun `a non-numeric retry_after is ignored`() {
        val error = httpError(429, """{"error_code":429,"parameters":{"retry_after":"soon"}}""")

        assertThat(TelegramErrors.parse(error, json))
            .isEqualTo(TelegramErrors.Parsed(code = 429, retryAfter = null))
    }

    private fun httpError(code: Int, body: String): HttpException = HttpException(
        Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())),
    )

    private companion object {
        val json: Json = Json
    }
}
