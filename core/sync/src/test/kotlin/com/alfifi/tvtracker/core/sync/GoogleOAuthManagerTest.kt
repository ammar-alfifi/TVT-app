@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.network.model.GoogleTokenResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class GoogleOAuthManagerTest {

    private val api = FakeGoogleDriveApi()
    private val storage = FakeSessionStorage()
    private val settings = GoogleOAuthSettings(
        clientId = "client-123.apps.googleusercontent.com",
        redirectUri = "com.alfifi.tvtracker.debug:/oauth2redirect",
        scope = "openid email https://www.googleapis.com/auth/drive.file",
    )
    private val manager = GoogleOAuthManager(api, storage, settings)

    @Test
    fun `an unconfigured build refuses to build an authorization URL`() {
        val unconfigured = GoogleOAuthManager(api, storage, settings.copy(clientId = ""))
        assertThat(unconfigured.authorizationUrl())
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, "Google OAuth client is not configured for this build"))
    }

    @Test
    fun `authorization URL carries PKCE, state and the minimal drive file scope`() {
        val url = (manager.authorizationUrl() as CloudResult.Success).value

        assertThat(url).startsWith("https://accounts.google.com/o/oauth2/v2/auth?")
        assertThat(url).contains("client_id=client-123.apps.googleusercontent.com")
        assertThat(url).contains("redirect_uri=com.alfifi.tvtracker.debug%3A%2Foauth2redirect")
        assertThat(url).contains("response_type=code")
        assertThat(url).contains("scope=openid%20email%20https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.file")
        assertThat(url).contains("code_challenge_method=S256")
        assertThat(url).contains("code_challenge=")
        assertThat(url).contains("state=")
        assertThat(url).doesNotContain("client_secret")
    }

    @Test
    fun `exchange validates state, sends the PKCE verifier and returns a hashed binding`() = runTest {
        val url = (manager.authorizationUrl() as CloudResult.Success).value
        val state = queryValue(url, "state")!!

        val result = manager.exchange("$REDIRECT?code=code-1&state=$state")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val identity = (result as CloudResult.Success).value
        assertThat(identity.accessToken).isEqualTo("access-token")
        assertThat(identity.refreshToken).isEqualTo("refresh-token")
        assertThat(identity.accountLabel).isEqualTo("ammar@example.com")
        assertThat(identity.accountBinding).hasLength(64)
        assertThat(identity.accountBinding).doesNotContain("google-sub-1")
        assertThat(api.tokenRequests.single()["grant_type"]).isEqualTo("authorization_code")
        assertThat(api.tokenRequests.single()["code"]).isEqualTo("code-1")
        assertThat(api.tokenRequests.single()["code_verifier"]).isNotEmpty()
        assertThat(api.tokenRequests.single().containsKey("client_secret")).isFalse()
        assertThat(api.userInfoTokenSeen).isEqualTo("Bearer access-token")
        assertThat((manager.accessToken() as CloudResult.Success).value).isEqualTo("access-token")
    }

    @Test
    fun `exchange maps cancellation, denied scope, wrong state and incomplete tokens`() = runTest {
        assertThat(manager.exchange("$REDIRECT?code=x")).isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_CANCELLED))

        manager.authorizationUrl()
        assertThat(manager.exchange("$REDIRECT?error=access_denied"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_CANCELLED))
        manager.authorizationUrl()
        assertThat(manager.exchange("$REDIRECT?error=invalid_scope"))
            .isEqualTo(CloudResult.Failure(CloudFailure.INSUFFICIENT_SCOPE))
        manager.authorizationUrl()
        assertThat(manager.exchange("$REDIRECT?error=other"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, "other"))

        val url = (manager.authorizationUrl() as CloudResult.Success).value
        val state = queryValue(url, "state")
        assertThat(manager.exchange("$REDIRECT?code=x&state=wrong"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_CANCELLED))
        manager.authorizationUrl()
        val state2 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")
        assertThat(manager.exchange("$REDIRECT?state=$state2"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_CANCELLED))

        api.tokenResponse = api.tokenResponse.copy(refreshToken = null)
        val stateIncomplete = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat(manager.exchange("$REDIRECT?code=c&state=$stateIncomplete"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, "Token response incomplete"))

        api.tokenResponse = api.tokenResponse.copy(
            accessToken = null,
            refreshToken = null,
            error = "invalid_grant",
            errorDescription = "revoked",
        )
        manager.authorizationUrl()
        val state3 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat(manager.exchange("$REDIRECT?code=c&state=$state3"))
            .isEqualTo(CloudResult.Failure(CloudFailure.NEEDS_RECONNECT, "revoked"))
        api.tokenResponse = api.tokenResponse.copy(error = "invalid_scope", errorDescription = "scope")
        manager.authorizationUrl()
        val state4 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat(manager.exchange("$REDIRECT?code=c&state=$state4"))
            .isEqualTo(CloudResult.Failure(CloudFailure.INSUFFICIENT_SCOPE, "scope"))
        api.tokenResponse = api.tokenResponse.copy(error = "server_error", errorDescription = "x")
        manager.authorizationUrl()
        val state5 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat(manager.exchange("$REDIRECT?code=c&state=$state5"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE, "x"))
    }

    @Test
    fun `exchange maps token and userinfo errors`() = runTest {
        val url = (manager.authorizationUrl() as CloudResult.Success).value
        val state = queryValue(url, "state")!!
        api.tokenException = IOException("offline")
        assertThat(manager.exchange("$REDIRECT?code=c&state=$state"))
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK, "offline"))

        api.tokenException = HttpException(
            Response.error<Any>(400, "{\"error\":\"invalid_grant\",\"error_description\":\"bad\"}".toResponseBody("application/json".toMediaType())),
        )
        val state2 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat(manager.exchange("$REDIRECT?code=c&state=$state2").let { (it as CloudResult.Failure).reason })
            .isEqualTo(CloudFailure.NEEDS_RECONNECT)
        api.tokenException = IllegalStateException("boom")
        val state3 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat((manager.exchange("$REDIRECT?code=c&state=$state3") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.SERVER)

        api.tokenException = null
        api.tokenResponse = api.tokenResponse.copy(accessToken = "access-token", refreshToken = "refresh-token", error = null)
        api.userInfoException = IOException("no network")
        val state4 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat((manager.exchange("$REDIRECT?code=c&state=$state4") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.NETWORK)
        api.userInfoException = RuntimeException("weird")
        val state5 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat((manager.exchange("$REDIRECT?code=c&state=$state5") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.SERVER)
        api.userInfoException = null
        api.userInfo = api.userInfo.copy(sub = "")
        val state6 = queryValue((manager.authorizationUrl() as CloudResult.Success).value, "state")!!
        assertThat((manager.exchange("$REDIRECT?code=c&state=$state6") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.OAUTH_UNAVAILABLE)
    }

    @Test
    fun `access token refreshes from stored refresh token and marks reconnect on invalid grant`() = runTest {
        assertThat(manager.accessToken()).isEqualTo(CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED))
        storage.save(testCloudSession())
        manager.clearAccessToken()
        api.tokenResponse = GoogleTokenResponse(accessToken = "fresh", refreshToken = "rotated", expiresIn = 1)
        assertThat((manager.accessToken() as CloudResult.Success).value).isEqualTo("fresh")
        assertThat(storage.current()!!.refreshToken).isEqualTo("rotated")
        assertThat(api.tokenRequests.last()["grant_type"]).isEqualTo("refresh_token")

        api.tokenResponse = GoogleTokenResponse(accessToken = null, error = "invalid_grant")
        manager.clearAccessToken()
        val failure = manager.accessToken() as CloudResult.Failure
        assertThat(failure.reason).isEqualTo(CloudFailure.NEEDS_RECONNECT)
        assertThat(storage.current()!!.needsReconnect).isTrue()

        // A successful refresh clears the reconnect flag.
        api.tokenResponse = GoogleTokenResponse(accessToken = "back", refreshToken = "rotated")
        assertThat((manager.accessToken(forceRefresh = true) as CloudResult.Success).value).isEqualTo("back")
        assertThat(storage.current()!!.needsReconnect).isFalse()

        storage.save(testCloudSession(configured = false).copy(refreshToken = ""))
        manager.clearAccessToken()
        assertThat(manager.accessToken())
            .isEqualTo(CloudResult.Failure(CloudFailure.NEEDS_RECONNECT))
        storage.save(testCloudSession())
        api.tokenResponse = GoogleTokenResponse(accessToken = null)
        manager.clearAccessToken()
        assertThat(manager.accessToken())
            .isEqualTo(CloudResult.Failure(CloudFailure.NEEDS_RECONNECT))

        manager.rememberAccessToken("cached")
        assertThat((manager.accessToken() as CloudResult.Success).value).isEqualTo("cached")
        manager.clearAccessToken()
        api.tokenResponse = GoogleTokenResponse(accessToken = "x")
        assertThat(manager.revoke("refresh")).isEqualTo(CloudResult.Success(Unit))
        assertThat(api.revokeCalls).isEqualTo(1)
    }

    private fun queryValue(url: String, key: String): String? =
        url.substringAfter("?", "").split('&').firstOrNull { it.startsWith("$key=") }
            ?.substringAfter("=")?.let { java.net.URLDecoder.decode(it, "UTF-8") }

    private companion object {
        const val REDIRECT = "com.alfifi.tvtracker.debug:/oauth2redirect"
    }
}
