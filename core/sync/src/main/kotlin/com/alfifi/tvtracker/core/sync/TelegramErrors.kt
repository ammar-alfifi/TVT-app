package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException

/**
 * The failure vocabulary of the Bot API, in one place.
 *
 * `429` is the only answer with a contract attached (`retry_after`); everything above `500` is
 * worth retrying; a `4xx` is a definite answer — usually a deleted message — and retrying it only
 * wastes quota.
 */
internal object TelegramErrors {

    const val MAX_ATTEMPTS: Int = 3

    private const val BACKOFF_STEP_MILLIS = 1_000L

    val RETRYABLE_CODES = setOf(429, 500, 502, 503, 504)

    data class Parsed(
        val code: Int? = null,
        val description: String? = null,
        val retryAfter: Int? = null,
    )

    fun failureOf(code: Int?, description: String?, retryAfter: Int?): CloudResult.Failure = when {
        code == 429 -> CloudResult.Failure(CloudFailure.RATE_LIMITED, description, retryAfter ?: 1)
        // A revoked token or a bot removed from the channel is permanent: retrying it forever only
        // burns quota, and the UI needs a reason it can act on («أعد ربط الحساب»).
        code == 401 || code == 403 -> CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, description)
        code != null && code >= 500 -> CloudResult.Failure(CloudFailure.SERVER, description)
        else -> CloudResult.Failure(CloudFailure.NOT_FOUND, description)
    }

    /**
     * Delay before the next attempt. For `429`, the stated `retry_after` is honored literally
     * and in full: Telegram escalates blocks when the wait is ignored or shortened. Only a
     * floor applies — a zero, missing, or negative wait becomes one second, never less. Any
     * other failure backs off linearly with the attempt.
     */
    fun waitMillis(failure: CloudResult.Failure, attempt: Int): Long = when (failure.reason) {
        CloudFailure.RATE_LIMITED ->
            (failure.retryAfterSeconds ?: 1).coerceAtLeast(1) * 1_000L

        else -> (attempt + 1) * BACKOFF_STEP_MILLIS
    }

    /** The error body is read exactly once: a second read on the same response returns nothing. */
    fun parse(error: HttpException, json: Json): Parsed = runCatching {
        val body = error.response()?.errorBody()?.string().orEmpty()
        val root = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching Parsed()
        Parsed(
            code = root.string("error_code")?.toIntOrNull(),
            description = root.string("description"),
            retryAfter = (root["parameters"] as? JsonObject)?.string("retry_after")?.toIntOrNull(),
        )
    }.getOrDefault(Parsed())

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.content
}
