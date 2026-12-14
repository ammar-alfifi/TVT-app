package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.network.model.TelegramResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Every retry decision of the gateway, driven through the fake channel: `4xx` is a final answer,
 * `429` obeys its `retry_after`, `5xx` and dead connections are retried with a linear backoff, and
 * nothing ever escapes as an exception.
 */
class TelegramGatewayTest {

    @Test
    fun `a successful call returns the payload`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.documents[1] = FakeTelegramApi.Stored(1, "backup_1.json", null, "{}")
        api.pinnedMessageId = 1

        val result = gateway.chat()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat((result as CloudResult.Success).value.pinnedMessage?.messageId).isEqualTo(1L)
    }

    @Test
    fun `a client error is final and not retried`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)

        val result = gateway.forward(42)

        assertThat(result).isEqualTo(
            CloudResult.Failure(CloudFailure.NOT_FOUND, "Bad Request: message to forward not found"),
        )
        assertThat(api.calls.count { it.startsWith("forwardMessage") }).isEqualTo(1)
        assertThat(testScheduler.currentTime).isEqualTo(0L)
    }

    @Test
    fun `a rate limit is retried after the stated delay`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.rateLimitOnce = 3

        val result = gateway.upload("backup.json", "payload".toByteArray(), "MY_CAP")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat(testScheduler.currentTime).isEqualTo(3_000L)
        assertThat(api.calls.count { it.startsWith("sendDocument") }).isEqualTo(2)
    }

    @Test
    fun `the rate limit wait is honored literally beyond a minute`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.rateLimitOnce = 180

        gateway.upload("backup.json", "payload".toByteArray(), "MY_CAP")

        assertThat(testScheduler.currentTime).isEqualTo(180_000L)
    }

    @Test
    fun `a server error is retried until the attempts run out`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.failPin = true

        val result = gateway.pin(7)

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.SERVER, "Internal Server Error"))
        assertThat(api.calls.count { it.startsWith("pinChatMessage") }).isEqualTo(TelegramErrors.MAX_ATTEMPTS)
        assertThat(testScheduler.currentTime).isEqualTo(3_000L)
    }

    @Test
    fun `an envelope failure is a final answer`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.scriptedChatResponses += TelegramResponse(ok = false, errorCode = 404, description = "Not Found")

        val result = gateway.chat()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND, "Not Found"))
        assertThat(api.calls.count { it == "getChat" }).isEqualTo(1)
    }

    @Test
    fun `a retryable envelope failure is retried and can recover`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.scriptedChatResponses += TelegramResponse(ok = false, errorCode = 503, description = "Bad Gateway")

        val result = gateway.chat()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat(api.calls.count { it == "getChat" }).isEqualTo(2)
        assertThat(testScheduler.currentTime).isEqualTo(1_000L)
    }

    @Test
    fun `a retryable envelope failure that never ends reports the server failure`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        repeat(TelegramErrors.MAX_ATTEMPTS) {
            api.scriptedChatResponses += TelegramResponse(ok = false, errorCode = 503, description = "Bad Gateway")
        }

        val result = gateway.chat()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.SERVER, "Bad Gateway"))
        assertThat(api.calls.count { it == "getChat" }).isEqualTo(TelegramErrors.MAX_ATTEMPTS)
    }

    @Test
    fun `an ok envelope without a result is a failure`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.scriptedChatResponses += TelegramResponse(ok = true)

        val result = gateway.chat()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND))
        assertThat(api.calls.count { it == "getChat" }).isEqualTo(1)
    }

    @Test
    fun `a dead connection is retried and reported as network`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.failChatWithIoTimes = Int.MAX_VALUE

        val result = gateway.chat()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.NETWORK, "offline"))
        assertThat(api.calls.count { it == "getChat" }).isEqualTo(TelegramErrors.MAX_ATTEMPTS)
        assertThat(testScheduler.currentTime).isEqualTo(3_000L)
    }

    @Test
    fun `a connection that comes back is a success`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.failChatWithIoTimes = 1

        val result = gateway.chat()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat(api.calls.count { it == "getChat" }).isEqualTo(2)
        assertThat(testScheduler.currentTime).isEqualTo(1_000L)
    }

    @Test
    fun `an upload carries the body and the caption verbatim`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)

        val result = gateway.upload("backup.json", "payload".toByteArray(), "MY_CAP")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val stored = api.documents.values.last()
        assertThat(stored.body).isEqualTo("payload")
        assertThat(stored.caption).isEqualTo("MY_CAP")
    }

    @Test
    fun `download returns the file text`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.files["file-7"] = "hello"

        assertThat(gateway.download("documents/file-7.json")).isEqualTo(CloudResult.Success("hello"))
    }

    @Test
    fun `a missing file downloads as not found`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)

        assertThat(gateway.download("documents/nope.json"))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND, "Not Found"))
    }

    @Test
    fun `a dead connection downloading is a network failure`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.failDownloads = true

        assertThat(gateway.download("documents/file-7.json"))
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK, "offline"))
    }

    @Test
    fun `delete answers whether the message existed`() = runTest {
        val api = FakeTelegramApi()
        val gateway = TelegramGateway(api, api)
        api.documents[1] = FakeTelegramApi.Stored(1, "backup_1.json", null, "{}")

        assertThat(gateway.delete(1)).isEqualTo(CloudResult.Success(true))
        assertThat(gateway.delete(1)).isEqualTo(CloudResult.Success(false))
    }
}
