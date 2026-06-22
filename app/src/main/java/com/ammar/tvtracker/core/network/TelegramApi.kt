package com.ammar.tvtracker.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*
import retrofit2.http.Streaming

@Serializable
data class TelegramResponse<T>(
    val ok: Boolean = false,
    val description: String? = null,
    @SerialName("error_code") val errorCode: Int? = null,
    val result: T? = null,
)
@Serializable
data class TelegramMessage(
    @SerialName("message_id") val messageId: Int = 0,
    val document: TelegramDocument? = null,
    val caption: String? = null,
)
@Serializable
data class TelegramDocument(
    @SerialName("file_id") val fileId: String = "",
)
@Serializable
data class TelegramFileResult(
    @SerialName("file_id") val fileId: String? = null,
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("file_size") val fileSize: Int? = null,
)
@Serializable
data class TelegramUpdate(
    @SerialName("update_id") val updateId: Long = 0,
    val message: TelegramMessage? = null,
    @SerialName("channel_post") val channelPost: TelegramMessage? = null,
)
@Serializable
data class TelegramChat(
    val id: Long = 0,
    val type: String? = null,
    @SerialName("pinned_message") val pinnedMessage: TelegramMessage? = null,
)
@Serializable
data class TelegramSendResult(
    @SerialName("message_id") val messageId: Int = 0,
)

interface TelegramApi {
    @Streaming
    @GET
    suspend fun downloadFile(@Url url: String): Response<ResponseBody>

    @Multipart
    @POST("telegram/sendDocument")
    suspend fun sendDocument(@Part document: MultipartBody.Part, @Part("caption") caption: okhttp3.RequestBody): Response<TelegramResponse<TelegramSendResult>>

    @GET("telegram/getChat")
    suspend fun getChat(): TelegramResponse<TelegramChat>

    @GET("telegram/getFile")
    suspend fun getFile(@Query("file_id") fileId: String): TelegramResponse<TelegramFileResult>

    @GET("telegram/forwardMessage")
    suspend fun forwardMessage(@Query("message_id") messageId: String): Response<TelegramResponse<TelegramMessage>>

    @GET("telegram/deleteMessage")
    suspend fun deleteMessage(@Query("message_id") messageId: String): Response<TelegramResponse<Boolean>>

    @GET("telegram/pinChatMessage")
    suspend fun pinChatMessage(@Query("message_id") messageId: Int): Response<TelegramResponse<Boolean>>

    @GET("telegram/getUpdates")
    suspend fun getUpdates(
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int? = null,
    ): TelegramResponse<List<TelegramUpdate>>

    @GET("telegram/getRecentMessages")
    suspend fun getRecentMessages(
        @Query("limit") limit: Int = 10
    ): TelegramResponse<List<TelegramMessage>>
}
