package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult

/**
 * The failure vocabulary of Google OAuth and Drive, in one place: 401/403 permission is a
 * reconnect, 403 quota is final, 403/429 rate limit honours Retry-After, 404 is a missing file
 * and 5xx is retryable.
 */
@Suppress("CyclomaticComplexMethod", "ReturnCount")
internal object GoogleErrors {

    const val MAX_ATTEMPTS: Int = 3
    private const val BACKOFF_STEP_MILLIS = 1_000L
    private const val ERROR_BODY_LIMIT = 4_096

    val RETRYABLE_CODES = setOf(429, 500, 502, 503, 504)

    data class ErrorBody(val reason: String? = null, val message: String? = null)

    fun failureOf(code: Int?, body: ErrorBody? = null, retryAfter: Int? = null): CloudResult.Failure = when {
        code == 401 -> CloudResult.Failure(CloudFailure.NEEDS_RECONNECT, body?.message)
        code == 403 && body?.reason == "storageQuotaExceeded" ->
            CloudResult.Failure(CloudFailure.QUOTA_EXCEEDED, body.message)
        code == 403 && isRateLimit(body?.reason) ->
            CloudResult.Failure(CloudFailure.RATE_LIMITED, body?.message, retryAfter ?: 1)
        code == 429 -> CloudResult.Failure(CloudFailure.RATE_LIMITED, body?.message, retryAfter ?: 1)
        code == 403 -> CloudResult.Failure(CloudFailure.NEEDS_RECONNECT, body?.message)
        code == 404 -> CloudResult.Failure(CloudFailure.NOT_FOUND, body?.message)
        code == 400 && body?.message?.contains("invalid_grant") == true ->
            CloudResult.Failure(CloudFailure.NEEDS_RECONNECT, body.message)
        code != null && code >= 500 -> CloudResult.Failure(CloudFailure.SERVER, body?.message)
        else -> CloudResult.Failure(CloudFailure.SERVER, body?.message)
    }

    private fun isRateLimit(reason: String?): Boolean =
        reason == "userRateLimitExceeded" ||
            reason == "rateLimitExceeded" ||
            reason == "quotaExceeded"

    fun waitMillis(failure: CloudResult.Failure, attempt: Int): Long = when (failure.reason) {
        CloudFailure.RATE_LIMITED ->
            (failure.retryAfterSeconds ?: 1).coerceAtLeast(1) * 1_000L
        else -> (attempt + 1) * BACKOFF_STEP_MILLIS
    }

    /**
     * Parses a Google error body `{error:{errors:[{reason,message}], message}}` or
     * OAuth `{error,error_description}`.
     */
    fun parse(body: String?): ErrorBody {
        if (body.isNullOrBlank()) return ErrorBody()
        val trimmed = body.take(ERROR_BODY_LIMIT)
        val json = kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
        val root = runCatching { json.parseToJsonElement(trimmed) as? kotlinx.serialization.json.JsonObject }
            .getOrNull() ?: return ErrorBody()
        val error = root["error"]
        if (error is kotlinx.serialization.json.JsonObject) {
            val first = (error["errors"] as? kotlinx.serialization.json.JsonArray)
                ?.firstOrNull() as? kotlinx.serialization.json.JsonObject
            val reason = (first?.get("reason") as? kotlinx.serialization.json.JsonPrimitive)?.content
            val message = (first?.get("message") as? kotlinx.serialization.json.JsonPrimitive)?.content
                ?: (error["message"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            return ErrorBody(reason, message)
        }
        val reason = (error as? kotlinx.serialization.json.JsonPrimitive)?.content
        val message = (root["error_description"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: (root["message"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        return ErrorBody(reason, message ?: reason)
    }

    /** Maps a raw HTTP status/body/Retry-After header into a typed failure. */
    fun failureFromResponse(code: Int, body: String?, retryAfterHeader: String?): CloudResult.Failure =
        failureOf(code, parse(body), retryAfterHeader?.toIntOrNull())
}

/** Narrows a failure out of a [CloudResult] without losing its typed reason. */
internal fun <T> CloudResult<T>.asFailure(): CloudResult.Failure = this as? CloudResult.Failure
    ?: CloudResult.Failure(CloudFailure.SERVER)
