package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.network.api.GoogleDriveApi
import com.alfifi.tvtracker.core.network.model.GoogleTokenResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** OAuth surface used by the repositories and Drive gateway, fakeable in unit tests. */
interface GoogleOAuthClient {
    fun authorizationUrl(): CloudResult<String>
    suspend fun exchange(callbackUri: String): CloudResult<GoogleIdentity>
    suspend fun accessToken(forceRefresh: Boolean = false): CloudResult<String>
    fun rememberAccessToken(token: String)
    fun clearAccessToken()
    suspend fun revoke(refreshToken: String): CloudResult<Unit>
}

/** The Google identity and OAuth tokens produced by one completed authorization. */
data class GoogleIdentity(
    val accessToken: String,
    val refreshToken: String,
    val accountLabel: String,
    val accountBinding: String,
)

/** Public installed-app OAuth configuration injected by Hilt (no client secret). */
data class GoogleOAuthSettings(
    val clientId: String,
    val redirectUri: String,
    val scope: String = "openid email https://www.googleapis.com/auth/drive.file",
)

/**
 * OAuth 2.0 PKCE for an installed Android app with no client secret. Access tokens live only in
 * memory; the refresh token is persisted encrypted by SessionStorage. A failed refresh marks the
 * session `needsReconnect` so the worker stops retrying until the user reconnects.
 */
@OptIn(ExperimentalEncodingApi::class)
@Singleton
@Suppress(
    "TooManyFunctions",
    "CyclomaticComplexMethod",
    "LongMethod",
    "ReturnCount",
) // one cohesive OAuth state machine
class GoogleOAuthManager @Inject constructor(
    private val api: GoogleDriveApi,
    private val sessions: SessionStorage,
    private val settings: GoogleOAuthSettings,
) : GoogleOAuthClient {

    private val random = SecureRandom()

    @Volatile
    private var accessToken: String? = null

    private var pending: PendingAuthorization? = null

    data class PendingAuthorization(
        val state: String,
        val verifier: String,
        val redirectUri: String,
    )

    /** Builds the authorization URL and remembers the PKCE verifier/state for the callback. */
    override fun authorizationUrl(): CloudResult<String> {
        if (!(settings.clientId.isNotBlank() && settings.redirectUri.isNotBlank())) {
            return CloudResult.Failure(
                CloudFailure.OAUTH_UNAVAILABLE,
                "Google OAuth client is not configured for this build",
            )
        }
        val verifier = randomVerifier()
        val state = java.util.UUID.randomUUID().toString()
        val redirect = settings.redirectUri
        pending = PendingAuthorization(state, verifier, redirect)
        val challenge = base64Url(sha256(verifier))
        val query = listOf(
            "client_id" to settings.clientId,
            "redirect_uri" to redirect,
            "response_type" to "code",
            "scope" to settings.scope,
            "state" to state,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
            "access_type" to "offline",
            "prompt" to "consent",
        ).joinToString("&") { (key, value) -> "$key=${urlEncode(value)}" }
        return CloudResult.Success("https://accounts.google.com/o/oauth2/v2/auth?$query")
    }

    /** Validates the redirect, exchanges the code for tokens and loads the Google identity. */
    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    override suspend fun exchange(callbackUri: String): CloudResult<GoogleIdentity> {
        val authorization = pending
            ?: return CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)
        val parsed = runCatching { java.net.URI(callbackUri) }.getOrNull()
            ?: return CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)
        val query = parseQuery(parsed.rawQuery)
        val error = query["error"]
        if (error != null) {
            pending = null
            return when (error) {
                "access_denied" -> CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)
                "invalid_scope", "insufficient_scope" ->
                    CloudResult.Failure(CloudFailure.INSUFFICIENT_SCOPE)
                else -> CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, error)
            }
        }
        val state = query["state"]
        val code = query["code"]
        if (state != authorization.state || code.isNullOrBlank()) {
            pending = null
            return CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)
        }
        pending = null
        val tokens = requestToken(
            mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "client_id" to settings.clientId,
                "redirect_uri" to authorization.redirectUri,
                "code_verifier" to authorization.verifier,
            ),
            missingIsReconnect = false,
        )
        val response = when (tokens) {
            is CloudResult.Failure -> return tokens
            is CloudResult.Success -> tokens.value
        }
        val access = response.accessToken
        val refresh = response.refreshToken
        if (access.isNullOrBlank() || refresh.isNullOrBlank()) {
            return CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, "Token response incomplete")
        }
        val user = try {
            withContext(Dispatchers.IO) { api.userInfo("Bearer $access") }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: HttpException) {
            return CloudResult.Failure(CloudFailure.NETWORK, error.message())
        } catch (error: IOException) {
            return CloudResult.Failure(CloudFailure.NETWORK, error.message)
        } catch (error: Exception) {
            return CloudResult.Failure(CloudFailure.SERVER, error.message)
        }
        val binding = accountBinding(user.sub)
        if (binding.isBlank()) {
            return CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, "Missing account subject")
        }
        accessToken = access
        return CloudResult.Success(
            GoogleIdentity(
                accessToken = access,
                refreshToken = refresh,
                accountLabel = user.email?.takeIf { it.isNotBlank() } ?: "Google Drive",
                accountBinding = binding,
            ),
        )
    }

    /** Returns a valid access token, refreshing once from the stored refresh token when needed. */
    override suspend fun accessToken(forceRefresh: Boolean): CloudResult<String> {
        if (!forceRefresh) {
            accessToken?.let { return CloudResult.Success(it) }
        }
        val session = sessions.current()
            ?: return CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        val refresh = session.refreshToken
        if (refresh.isBlank()) return CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
        val response = requestToken(
            mapOf(
                "grant_type" to "refresh_token",
                "refresh_token" to refresh,
                "client_id" to settings.clientId,
            ),
            missingIsReconnect = true,
        )
        return when (response) {
            is CloudResult.Failure -> {
                if (response.reason == CloudFailure.NEEDS_RECONNECT) markNeedsReconnect(session)
                response
            }
            is CloudResult.Success -> {
                val fresh = response.value.accessToken
                if (fresh.isNullOrBlank()) {
                    markNeedsReconnect(session)
                    return CloudResult.Failure(CloudFailure.NEEDS_RECONNECT)
                }
                accessToken = fresh
                val rotated = response.value.refreshToken
                if (!rotated.isNullOrBlank() && rotated != session.refreshToken) {
                    sessions.save(session.copy(refreshToken = rotated, needsReconnect = false))
                } else if (session.needsReconnect) {
                    sessions.save(session.copy(needsReconnect = false))
                }
                CloudResult.Success(fresh)
            }
        }
    }

    override fun rememberAccessToken(token: String) {
        accessToken = token
    }

    override fun clearAccessToken() {
        accessToken = null
    }

    override suspend fun revoke(refreshToken: String): CloudResult<Unit> = try {
        api.revoke(refreshToken)
        CloudResult.Success(Unit)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        CloudResult.Success(Unit)
    }

    private suspend fun markNeedsReconnect(session: CloudSession) {
        if (!session.needsReconnect) {
            runCatching { sessions.save(session.copy(needsReconnect = true)) }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun requestToken(
        params: Map<String, String>,
        missingIsReconnect: Boolean,
    ): CloudResult<GoogleTokenResponse> = try {
        val response = withContext(Dispatchers.IO) { api.token(params) }
        if (response.accessToken.isNullOrBlank()) {
            val reason = response.error
            val failure = when {
                reason == "invalid_grant" || reason == "invalid_client" ->
                    CloudFailure.NEEDS_RECONNECT
                reason == "invalid_scope" -> CloudFailure.INSUFFICIENT_SCOPE
                reason == null && missingIsReconnect -> CloudFailure.NEEDS_RECONNECT
                else -> CloudFailure.OAUTH_UNAVAILABLE
            }
            CloudResult.Failure(failure, response.errorDescription ?: reason)
        } else {
            CloudResult.Success(response)
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: HttpException) {
        val parsed = GoogleErrors.parse(error.response()?.errorBody()?.string())
        val failure = GoogleErrors.failureOf(error.code(), parsed)
        if (parsed.reason == "invalid_grant") {
            CloudResult.Failure(CloudFailure.NEEDS_RECONNECT, parsed.message)
        } else {
            failure
        }
    } catch (error: IOException) {
        CloudResult.Failure(CloudFailure.NETWORK, error.message)
    } catch (error: Exception) {
        CloudResult.Failure(CloudFailure.SERVER, error.message)
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> = rawQuery
        ?.split('&')
        ?.mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) null else part.substring(0, separator) to part.substring(separator + 1)
        }
        ?.distinctBy { it.first }
        ?.toMap()
        .orEmpty()

    private fun randomVerifier(): String =
        base64Url(ByteArray(VERIFIER_BYTES).also(random::nextBytes))

    private fun sha256(value: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))

    private fun base64Url(bytes: ByteArray): String =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private companion object {
        const val VERIFIER_BYTES = 48

        fun accountBinding(subject: String): String {
            if (subject.isBlank()) return ""
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(("tvt-google-binding-v1:" + subject).toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
