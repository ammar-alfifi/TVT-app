package com.alfifi.tvtracker.core.network.api

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Streaming

/**
 * Downloads a file Telegram already resolved through `getFile`.
 *
 * The key is the **file path**, not the file id (`/telegram-file/<file_path>`), and the path
 * contains slashes — hence the encoded path parameter.
 */
interface TelegramFileApi {

    @Streaming
    @GET("telegram-file/{path}")
    suspend fun download(@Path(value = "path", encoded = true) path: String): ResponseBody
}
