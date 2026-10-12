package com.alfifi.tvtracker.core.network

import kotlinx.serialization.Serializable

@Serializable
data class ErrorBody(
    val statusCode: Int,
    val error: String,
    val message: String,
)
