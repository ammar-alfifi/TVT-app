package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.network.api.TelegramApi
import com.alfifi.tvtracker.core.network.api.TelegramFileApi
import com.alfifi.tvtracker.core.network.model.TelegramChat
import com.alfifi.tvtracker.core.network.model.TelegramFile
import com.alfifi.tvtracker.core.network.model.TelegramMessage
import com.alfifi.tvtracker.core.network.model.TelegramResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The one JSON config every Telegram parse in this module shares, so the parses cannot drift apart. */
internal val telegramJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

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

    // The whole point of this adapter is that no exception crosses it: the catch-all at the end
    // converts a converter/serialization failure into a typed answer.
    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    suspend fun <T> call(
        attempts: Int = TelegramErrors.MAX_ATTEMPTS,
        retryNetwork: Boolean = true,
        block: suspend () -> TelegramResponse<T>,
    ): CloudResult<T> {
        var lastFailure: CloudResult.Failure = CloudResult.Failure(CloudFailure.NETWORK)
        repeat(attempts) { attempt ->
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
                waitOnFailure(attempt, attempts, failure)
            } catch (error: HttpException) {
                val parsed = TelegramErrors.parse(error, telegramJson)
                val code = parsed.code ?: error.code()
                val failure = TelegramErrors.failureOf(code, parsed.description, parsed.retryAfter)
                if (code !in TelegramErrors.RETRYABLE_CODES) return failure
                lastFailure = failure
                waitOnFailure(attempt, attempts, failure)
            } catch (error: IOException) {
                lastFailure = CloudResult.Failure(CloudFailure.NETWORK, error.message)
                // A multipart POST is not idempotent: a read timeout may have arrived after Telegram
                // accepted the file, so retrying here left a second, unreferenced document behind.
                // A definite HTTP answer (429, 5xx) is still retried above.
                if (!retryNetwork) return lastFailure
                waitOnFailure(attempt, attempts, lastFailure)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // A 200 whose body is not the expected JSON (a proxy that died after the headers,
                // a truncated document) throws from the converter, which is neither HttpException
                // nor IOException. Without this it escaped `call` — documented as never throwing —
                // and took down the viewModelScope that had launched the upload.
                return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD, error.message)
            }
        }
        return lastFailure
    }

    /** Sleeps between attempts only: waiting after the final failure buys nothing. */
    private suspend fun waitOnFailure(attempt: Int, attempts: Int, failure: CloudResult.Failure) {
        if (attempt < attempts - 1) delay(TelegramErrors.waitMillis(failure, attempt))
    }

    suspend fun upload(fileName: String, bytes: ByteArray, caption: String): CloudResult<TelegramMessage> {
        val body = bytes.toRequestBody(JSON_MEDIA_TYPE)
        val part = MultipartBody.Part.createFormData("document", fileName, body)
        // Retries a definite rejection (429/5xx) but never an ambiguous one: the document may
        // already exist, and the worker retries the whole upload on a network failure.
        return call(retryNetwork = false) {
            api.sendDocument(part, caption.toRequestBody(TEXT_MEDIA_TYPE))
        }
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
        val parsed = TelegramErrors.parse(error, telegramJson)
        TelegramErrors.failureOf(parsed.code ?: error.code(), parsed.description, parsed.retryAfter)
    } catch (error: IOException) {
        CloudResult.Failure(CloudFailure.NETWORK, error.message)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val TEXT_MEDIA_TYPE = "text/plain".toMediaType()
    }
}

/** A cleanup delete whose failure is logged, never silently dropped (orphaned documents). */
internal suspend fun TelegramGateway.deleteLogged(messageId: Long) {
    val result = delete(messageId)
    if (result is CloudResult.Failure) {
        Timber.w("telegram delete of %d failed: %s", messageId, result.reason)
    }
}
