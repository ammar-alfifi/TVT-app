package com.alfifi.tvtracker.core.network

/**
 * Public Google OAuth client configuration injected at build time from an untracked
 * `google-oauth.properties` or environment variables. Neither the client id nor the redirect URI
 * is a secret (an installed-app client has no client secret), and no default value lives in Git.
 */
object GoogleOAuthConfig {

    val clientId: String get() = BuildConfig.GOOGLE_CLIENT_ID
    val redirectUri: String get() = BuildConfig.GOOGLE_REDIRECT_URI

    val scope: String
        get() = "openid email https://www.googleapis.com/auth/drive.file"

    val isConfigured: Boolean get() = clientId.isNotBlank() && redirectUri.isNotBlank()

    /** True when an incoming redirect URI belongs to this build's OAuth client scheme. */
    fun isRedirect(candidate: String?): Boolean {
        if (candidate.isNullOrBlank()) return false
        val expected = redirectUri.substringBefore('?')
        return candidate.substringBefore('?').equals(expected, ignoreCase = true)
    }
}
