package com.ammar.tvtracker.core.network

import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

@Serializable
data class ImgBBResponse(
    val success: Boolean = false,
    val data: ImgBBData? = null,
    val error: ImgBBError? = null,
)

@Serializable
data class ImgBBData(
    val url: String? = null,
)

@Serializable
data class ImgBBError(
    val message: String? = null,
)

interface ImgBBApi {
    @Multipart
    @POST("imgbb")
    suspend fun uploadImage(@Part image: MultipartBody.Part): ImgBBResponse
}
