package com.alfifi.tvtracker.core.network

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GoogleRetrofit @Inject constructor(
    googleHttpClient: GoogleHttpClient,
    json: Json,
) {
    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl("https://www.googleapis.com/")
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .client(googleHttpClient.okHttpClient)
        .build()
}
