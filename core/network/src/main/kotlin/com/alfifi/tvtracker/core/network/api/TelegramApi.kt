package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.TelegramChat
import com.alfifi.tvtracker.core.network.model.TelegramFile
import com.alfifi.tvtracker.core.network.model.TelegramMessage
import com.alfifi.tvtracker.core.network.model.TelegramResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/**
 * The subset of the Telegram Bot API the web uses, reached through the proxy under
 * `api/telegram/…`.
 *
 * The proxy fills `chat_id` and `from_chat_id` from its own environment, so the client never holds a
 * token or a channel id — the same reason the web's browser code does not.
 *
 * Query-only methods are `GET` on purpose: the proxy parses the body of every `POST` as multipart
 * form data, so an empty `POST` (Retrofit's default for a method without a body) fails with a 1101
 * before it ever reaches Telegram. The web sends these exact three as `GET` for the same reason.
 */
interface TelegramApi {

    @Multipart
    @POST("telegram/sendDocument")
    suspend fun sendDocument(
        @Part document: MultipartBody.Part,
        @Part("caption") caption: RequestBody? = null,
    ): TelegramResponse<TelegramMessage>

    @GET("telegram/forwardMessage")
    suspend fun forwardMessage(@Query("message_id") messageId: Long): TelegramResponse<TelegramMessage>

    @GET("telegram/deleteMessage")
    suspend fun deleteMessage(@Query("message_id") messageId: Long): TelegramResponse<Boolean>

    @GET("telegram/pinChatMessage")
    suspend fun pinChatMessage(@Query("message_id") messageId: Long): TelegramResponse<Boolean>

    @GET("telegram/getChat")
    suspend fun getChat(): TelegramResponse<TelegramChat>

    @GET("telegram/getFile")
    suspend fun getFile(@Query("file_id") fileId: String): TelegramResponse<TelegramFile>
}
