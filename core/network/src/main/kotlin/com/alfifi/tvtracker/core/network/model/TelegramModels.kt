package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The envelope every Telegram Bot API method returns, after the proxy forwards it unchanged.
 *
 * On failure Telegram answers with a non-2xx status and the same shape carrying `ok = false`, so
 * the caller must read the error body rather than rely on the HTTP status alone.
 */
@Serializable
data class TelegramResponse<T>(
    val ok: Boolean = false,
    val result: T? = null,
    @SerialName("error_code") val errorCode: Int? = null,
    val description: String? = null,
    val parameters: TelegramParameters? = null,
)

/** Present on `429 Too Many Requests`; the number of seconds to wait before retrying. */
@Serializable
data class TelegramParameters(
    @SerialName("retry_after") val retryAfter: Int? = null,
)

@Serializable
data class TelegramMessage(
    @SerialName("message_id") val messageId: Long,
    val document: TelegramDocument? = null,
    val chat: TelegramChat? = null,
    val caption: String? = null,
)

@Serializable
data class TelegramDocument(
    @SerialName("file_id") val fileId: String,
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("file_size") val fileSize: Long? = null,
)

/** Only the pinned message and the id are read: the index lives in the pinned document. */
@Serializable
data class TelegramChat(
    val id: Long = 0,
    @SerialName("pinned_message") val pinnedMessage: TelegramMessage? = null,
)

@Serializable
data class TelegramFile(
    @SerialName("file_id") val fileId: String,
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("file_size") val fileSize: Long? = null,
)
