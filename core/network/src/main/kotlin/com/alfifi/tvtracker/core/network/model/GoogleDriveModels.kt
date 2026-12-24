package com.alfifi.tvtracker.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DriveFile(
    val id: String = "",
    val name: String = "",
    @SerialName("mimeType") val mimeType: String = "",
    @SerialName("createdTime") val createdTime: String? = null,
    @SerialName("modifiedTime") val modifiedTime: String? = null,
    @SerialName("appProperties") val appProperties: Map<String, String>? = null,
    val size: String? = null,
    val parents: List<String>? = null,
) {
    val isFolder: Boolean get() = mimeType == FOLDER_MIME

    companion object {
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}

@Serializable
data class DriveFileList(
    val files: List<DriveFile> = emptyList(),
    @SerialName("nextPageToken") val nextPageToken: String? = null,
)

@Serializable
data class DriveFileMetadata(
    val name: String,
    val mimeType: String? = null,
    val parents: List<String>? = null,
    val appProperties: Map<String, String>? = null,
)

@Serializable
data class DrivePermission(
    val type: String,
    val role: String,
    @SerialName("allowFileDiscovery") val allowFileDiscovery: Boolean = false,
)

@Serializable
data class GoogleTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val scope: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

@Serializable
data class GoogleUserInfo(
    val sub: String = "",
    val email: String? = null,
    @SerialName("email_verified") val emailVerified: Boolean? = null,
    val name: String? = null,
)
