import java.util.Properties

plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
}

// Public OAuth client id/redirect come from an untracked `google-oauth.properties` at the repo
// root or environment variables (TVT_GOOGLE_CLIENT_ID / TVT_GOOGLE_REDIRECT_URI). No secret and
// no real default value is committed; an installed Android client has no client secret.
val googleOAuthProperties = Properties().apply {
    val file = rootProject.file("google-oauth.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun googleOAuthValue(property: String, environment: String): String =
    googleOAuthProperties.getProperty(property)
        ?: System.getenv(environment)
        ?: ""

val googleClientIdDebug = googleOAuthValue("clientIdDebug", "TVT_GOOGLE_CLIENT_ID_DEBUG")
    .ifBlank { googleOAuthValue("clientId", "TVT_GOOGLE_CLIENT_ID") }
val googleClientIdRelease = googleOAuthValue("clientIdRelease", "TVT_GOOGLE_CLIENT_ID_RELEASE")
    .ifBlank { googleOAuthValue("clientId", "TVT_GOOGLE_CLIENT_ID") }
val googleRedirectDebug = googleOAuthValue("redirectUriDebug", "TVT_GOOGLE_REDIRECT_URI_DEBUG")
    .ifBlank { "com.alfifi.tvtracker.debug:/oauth2redirect" }
val googleRedirectRelease = googleOAuthValue("redirectUriRelease", "TVT_GOOGLE_REDIRECT_URI_RELEASE")
    .ifBlank { "com.alfifi.tvtracker:/oauth2redirect" }

fun quoted(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.alfifi.tvtracker.core.network"

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            buildConfigField(
                "String",
                "BASE_URL",
                "\"" + "https://shownow.pages.dev/api/" + "\""
            )
            buildConfigField("String", "GOOGLE_CLIENT_ID", quoted(googleClientIdDebug))
            buildConfigField("String", "GOOGLE_REDIRECT_URI", quoted(googleRedirectDebug))
        }
        release {
            buildConfigField(
                "String",
                "BASE_URL",
                "\"" + "https://shownow.pages.dev/api/" + "\""
            )
            buildConfigField("String", "GOOGLE_CLIENT_ID", quoted(googleClientIdRelease))
            buildConfigField("String", "GOOGLE_REDIRECT_URI", quoted(googleRedirectRelease))
            consumerProguardFiles("consumer-rules.pro")
        }
    }
}

dependencies {
    api(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.retrofit)
    // Debug source set only (see src/debug DebugHttpLogging.kt); release uses a pass-through.
    debugImplementation(libs.okhttp.logging.interceptor)
    debugImplementation(libs.chucker)
    releaseImplementation(libs.chucker.no.op)

    implementation(libs.timber)

    testImplementation(project(":core:testing"))
}
