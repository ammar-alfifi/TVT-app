import java.util.Properties

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    // dependency-analysis must be applied at the root; it is report-only here (all
    // severities warn, nothing wired into `check`). See docs/PLAN.md §3 for the
    // open debt/promotion path to a blocking gate.
    alias(libs.plugins.dependencyAnalysis)
}


// Public Google OAuth config, injected from untracked `google-oauth.properties` or TVT_GOOGLE_* env.
// No client secret or secret value is committed. Installed Android clients use the reverse client-id
// custom scheme (`com.googleusercontent.apps.<id>:/oauth2redirect`).
val googleOAuthProperties = Properties().apply {
    val file = rootProject.file("google-oauth.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun googleOAuthValue(property: String, environment: String): String =
    googleOAuthProperties.getProperty(property)
        ?: System.getenv(environment)
        ?: ""

fun googleOAuthRedirect(clientId: String, applicationId: String): String {
    val suffix = ".apps.googleusercontent.com"
    val prefix = clientId.removeSuffix(suffix)
    return if (clientId.endsWith(suffix) && prefix.isNotBlank()) {
        "com.googleusercontent.apps.$prefix:/oauth2redirect"
    } else {
        "$applicationId:/oauth2redirect"
    }
}

val googleOAuthClientIdDebug = googleOAuthValue("clientIdDebug", "TVT_GOOGLE_CLIENT_ID_DEBUG")
    .ifBlank { googleOAuthValue("clientId", "TVT_GOOGLE_CLIENT_ID") }
val googleOAuthClientIdRelease = googleOAuthValue("clientIdRelease", "TVT_GOOGLE_CLIENT_ID_RELEASE")
    .ifBlank { googleOAuthValue("clientId", "TVT_GOOGLE_CLIENT_ID") }
val googleOAuthRedirectDebug = googleOAuthValue("redirectUriDebug", "TVT_GOOGLE_REDIRECT_URI_DEBUG")
    .ifBlank { googleOAuthRedirect(googleOAuthClientIdDebug, "com.alfifi.tvtracker.debug") }
val googleOAuthRedirectRelease = googleOAuthValue("redirectUriRelease", "TVT_GOOGLE_REDIRECT_URI_RELEASE")
    .ifBlank { googleOAuthRedirect(googleOAuthClientIdRelease, "com.alfifi.tvtracker") }

extra["googleOAuthClientIdDebug"] = googleOAuthClientIdDebug
extra["googleOAuthClientIdRelease"] = googleOAuthClientIdRelease
extra["googleOAuthRedirectDebug"] = googleOAuthRedirectDebug
extra["googleOAuthRedirectRelease"] = googleOAuthRedirectRelease
extra["googleOAuthSchemeDebug"] = googleOAuthRedirectDebug.substringBefore(':')
extra["googleOAuthSchemeRelease"] = googleOAuthRedirectRelease.substringBefore(':')

dependencyAnalysis {
    issues {
        all {
            onUnusedDependencies { severity("warn") }
            onUsedTransitiveDependencies { severity("warn") }
            onIncorrectConfiguration { severity("warn") }
        }
    }
}

