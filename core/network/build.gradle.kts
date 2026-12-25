plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
}

val googleClientIdDebug = rootProject.extra["googleOAuthClientIdDebug"] as String
val googleClientIdRelease = rootProject.extra["googleOAuthClientIdRelease"] as String
val googleRedirectDebug = rootProject.extra["googleOAuthRedirectDebug"] as String
val googleRedirectRelease = rootProject.extra["googleOAuthRedirectRelease"] as String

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
