package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.network.api.TelegramApi
import com.alfifi.tvtracker.core.network.api.TelegramFileApi
import com.alfifi.tvtracker.core.network.model.TelegramChat
import com.alfifi.tvtracker.core.network.model.TelegramFile
import com.alfifi.tvtracker.core.network.model.TelegramMessage
import com.alfifi.tvtracker.core.network.model.TelegramResponse
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every Telegram call, with the retry policy the protocol needs and no exception escaping.
 *
 * `429` is the one answer that must be obeyed literally: Telegram states how long to wait, and
 * ignoring it escalates the block. `5xx` is retried with a linear backoff; a `4xx` is a real answer
 * (a deleted message, a wrong id) and is returned to the caller instead of being retried.
 */
@Singleton
class TelegramGateway @Inject constructor(
    private val api: TelegramApi,
    private val files: TelegramFileApi,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Suppress("ReturnCount") // each retry class is a distinct, named decision.
    suspend fun <T> call(block: suspend () -> TelegramResponse<T>): CloudResult<T> {
        var lastFailure: CloudResult.Failure = CloudResult.Failure(CloudFailure.NETWORK)
        repeat(TelegramErrors.MAX_ATTEMPTS) { attempt ->
            try {
                val response = block()
                val value = response.result
                if (response.ok && value != null) {
                    return CloudResult.Success(value)
                }
                val failure = TelegramErrors.failureOf(
                    response.errorCode,
                    response.description,
                    response.parameters?.retryAfter,
                )
                if (failure.reason != CloudFailure.RATE_LIMITED && failure.reason != CloudFailure.SERVER) {
                    return failure
                }
                lastFailure = failure
                delay(TelegramErrors.waitMillis(failure, attempt))
            } catch (error: HttpException) {
                val parsed = TelegramErrors.parse(error, json)
                val code = parsed.code ?: error.code()
                val failure = TelegramErrors.failureOf(code, parsed.description, parsed.retryAfter)
                if (code !in TelegramErrors.RETRYABLE_CODES) return failure
                lastFailure = failure
                delay(TelegramErrors.waitMillis(failure, attempt))
            } catch (error: IOException) {
                lastFailure = CloudResult.Failure(CloudFailure.NETWORK, error.message)
                delay(TelegramErrors.waitMillis(lastFailure, attempt))
            }
        }
        return lastFailure
    }

    suspend fun upload(fileName: String, bytes: ByteArray, caption: String): CloudResult<TelegramMessage> {
        val body = bytes.toRequestBody(JSON_MEDIA_TYPE)
        val part = MultipartBody.Part.createFormData("document", fileName, body)
        return call { api.sendDocument(part, caption.toRequestBody(TEXT_MEDIA_TYPE)) }
    }

    suspend fun forward(messageId: Long): CloudResult<TelegramMessage> =
        call { api.forwardMessage(messageId) }

    suspend fun delete(messageId: Long): CloudResult<Boolean> =
        call { api.deleteMessage(messageId) }

    suspend fun pin(messageId: Long): CloudResult<Boolean> =
        call { api.pinChatMessage(messageId) }

    suspend fun chat(): CloudResult<TelegramChat> = call { api.getChat() }

    suspend fun file(fileId: String): CloudResult<TelegramFile> = call { api.getFile(fileId) }

    /** The file's text, fetched through `/telegram-file/<path>` — the only body endpoint. */
    suspend fun download(filePath: String): CloudResult<String> = try {
        CloudResult.Success(files.download(filePath).use { body -> body.string() })
    } catch (error: HttpException) {
        val parsed = TelegramErrors.parse(error, json)
        TelegramErrors.failureOf(parsed.code ?: error.code(), parsed.description, parsed.retryAfter)
    } catch (error: IOException) {
        CloudResult.Failure(CloudFailure.NETWORK, error.message)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val TEXT_MEDIA_TYPE = "text/plain".toMediaType()
    }
}
