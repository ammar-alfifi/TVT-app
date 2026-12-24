@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GoogleErrorsTest {

    @Test
    fun `status mapping covers reconnect, quota, rate limit, missing and server`() {
        assertThat(GoogleErrors.failureOf(401, null, null).reason).isEqualTo(CloudFailure.NEEDS_RECONNECT)
        assertThat(GoogleErrors.failureOf(403, GoogleErrors.ErrorBody("storageQuotaExceeded", "full"), null).reason)
            .isEqualTo(CloudFailure.QUOTA_EXCEEDED)
        val limited = GoogleErrors.failureOf(429, GoogleErrors.ErrorBody("rateLimitExceeded", "slow"), 17)
        assertThat(limited.reason).isEqualTo(CloudFailure.RATE_LIMITED)
        assertThat(limited.retryAfterSeconds).isEqualTo(17)
        assertThat(GoogleErrors.failureOf(404, null, null).reason).isEqualTo(CloudFailure.NOT_FOUND)
        assertThat(GoogleErrors.failureOf(503, null, null).reason).isEqualTo(CloudFailure.SERVER)
        assertThat(GoogleErrors.failureOf(403, null, null).reason).isEqualTo(CloudFailure.NEEDS_RECONNECT)
        assertThat(GoogleErrors.failureFromResponse(400, "{\"error\":\"invalid_grant\"}", null).reason)
            .isEqualTo(CloudFailure.NEEDS_RECONNECT)
    }

    @Test
    fun `parses drive error body and oauth error body`() {
        val drive = GoogleErrors.parse(
            """{"error":{"code":403,"message":"quota","errors":[{"reason":"storageQuotaExceeded","message":"Drive full"}]}}""",
        )
        assertThat(drive).isEqualTo(GoogleErrors.ErrorBody("storageQuotaExceeded", "Drive full"))

        val oauth = GoogleErrors.parse("""{"error":"access_denied","error_description":"denied"}""")
        assertThat(oauth.reason).isEqualTo("access_denied")
        assertThat(oauth.message).isEqualTo("denied")
        assertThat(GoogleErrors.parse("not json")).isEqualTo(GoogleErrors.ErrorBody())
        assertThat(GoogleErrors.parse(null)).isEqualTo(GoogleErrors.ErrorBody())
    }

    @Test
    fun `rate limit waits honour retry-after and fall back to linear backoff`() {
        val limited = CloudResult.Failure(CloudFailure.RATE_LIMITED, null, 7)
        assertThat(GoogleErrors.waitMillis(limited, 0)).isEqualTo(7_000L)
        val noHeader = CloudResult.Failure(CloudFailure.RATE_LIMITED)
        assertThat(GoogleErrors.waitMillis(noHeader, 0)).isEqualTo(1_000L)
        val server = CloudResult.Failure(CloudFailure.SERVER)
        assertThat(GoogleErrors.waitMillis(server, 0)).isEqualTo(1_000L)
        assertThat(GoogleErrors.waitMillis(server, 2)).isEqualTo(3_000L)
        assertThat(CloudResult.Failure(CloudFailure.NETWORK).asFailure().reason)
            .isEqualTo(CloudFailure.NETWORK)
        assertThat(CloudResult.Success(1).asFailure().reason).isEqualTo(CloudFailure.SERVER)
    }
}
