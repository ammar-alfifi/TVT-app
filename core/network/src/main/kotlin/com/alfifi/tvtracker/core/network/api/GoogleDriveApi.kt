package com.alfifi.tvtracker.core.network.api

import com.alfifi.tvtracker.core.network.model.DriveFile
import com.alfifi.tvtracker.core.network.model.DriveFileList
import com.alfifi.tvtracker.core.network.model.DriveFileMetadata
import com.alfifi.tvtracker.core.network.model.DrivePermission
import com.alfifi.tvtracker.core.network.model.GoogleTokenResponse
import com.alfifi.tvtracker.core.network.model.GoogleUserInfo
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FieldMap
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Url

/**
 * Google Drive v3 and OAuth endpoints used directly by the app with `drive.file` only.
 * Every Drive call carries the short-lived access token in `Authorization`; nothing here is
 * cached on disk (see GoogleHttpClient) and no access log/body logger is attached.
 */
@Suppress("TooManyFunctions")
interface GoogleDriveApi {

    @GET("drive/v3/files")
    suspend fun listFiles(
        @Header("Authorization") authorization: String,
        @Query("q") query: String,
        @Query("fields") fields: String =
            "files(id,name,mimeType,createdTime,modifiedTime,appProperties,size,parents),nextPageToken",
        @Query("pageSize") pageSize: Int = 100,
        @Query("pageToken") pageToken: String? = null,
        @Query("spaces") spaces: String = "drive",
    ): DriveFileList

    @GET("drive/v3/files/{fileId}")
    suspend fun getFile(
        @Header("Authorization") authorization: String,
        @Path("fileId") fileId: String,
        @Query("fields") fields: String =
            "id,name,mimeType,createdTime,modifiedTime,appProperties,size,parents",
    ): DriveFile

    @Streaming
    @GET("drive/v3/files/{fileId}")
    suspend fun downloadFile(
        @Header("Authorization") authorization: String,
        @Path("fileId") fileId: String,
        @Query("alt") alt: String = "media",
    ): ResponseBody

    @POST("drive/v3/files")
    suspend fun createFile(
        @Header("Authorization") authorization: String,
        @Query("fields") fields: String =
            "id,name,mimeType,createdTime,modifiedTime,appProperties,size,parents",
        @Body metadata: DriveFileMetadata,
    ): DriveFile

    /** Starts a resumable upload session; the response Location header is the session URL. */
    @POST("https://www.googleapis.com/upload/drive/v3/files")
    suspend fun initResumableUpload(
        @Header("Authorization") authorization: String,
        @Query("uploadType") uploadType: String = "resumable",
        @Query("fields") fields: String =
            "id,name,mimeType,createdTime,modifiedTime,appProperties,size,parents",
        @Header("X-Upload-Content-Length") contentLength: String,
        @Header("X-Upload-Content-Type") contentType: String = "application/octet-stream",
        @Body metadata: RequestBody,
    ): Response<ResponseBody>

    /** Uploads one chunk of a resumable session to its absolute session URL. */
    @PUT
    suspend fun uploadChunk(
        @Url url: String,
        @Header("Authorization") authorization: String,
        @Header("Content-Range") contentRange: String,
        @Header("Content-Type") contentType: String = "application/octet-stream",
        @Body chunk: RequestBody,
    ): Response<ResponseBody>

    /** Replaces the media content of an existing file (used for live public share updates). */
    @PATCH("https://www.googleapis.com/upload/drive/v3/files/{fileId}")
    suspend fun updateMedia(
        @Header("Authorization") authorization: String,
        @Path("fileId") fileId: String,
        @Query("uploadType") uploadType: String = "media",
        @Query("fields") fields: String =
            "id,name,mimeType,createdTime,modifiedTime,appProperties,size,parents",
        @Body bytes: RequestBody,
    ): DriveFile

    @DELETE("drive/v3/files/{fileId}")
    suspend fun deleteFile(
        @Header("Authorization") authorization: String,
        @Path("fileId") fileId: String,
    ): Response<Unit>

    @POST("drive/v3/files/{fileId}/permissions")
    suspend fun createPermission(
        @Header("Authorization") authorization: String,
        @Path("fileId") fileId: String,
        @Query("fields") fields: String = "id,type,role,allowFileDiscovery",
        @Body permission: DrivePermission,
    ): DrivePermission

    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/token")
    suspend fun token(@FieldMap fields: Map<String, String>): GoogleTokenResponse

    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/revoke")
    suspend fun revoke(@Field("token") token: String): Response<Unit>

    @GET("https://openidconnect.googleapis.com/v1/userinfo")
    suspend fun userInfo(@Header("Authorization") authorization: String): GoogleUserInfo

    /**
     * Public, unauthenticated download of a file shared as anyone/reader. Uses Drive's direct
     * download endpoint so no API key is embedded in the app.
     */
    @Streaming
    @GET("https://drive.google.com/uc")
    suspend fun publicDownload(
        @Query("export") export: String = "download",
        @Query("id") fileId: String,
    ): ResponseBody
}
