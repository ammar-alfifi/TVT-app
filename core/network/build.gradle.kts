plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
}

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
        }
        release {
            buildConfigField(
                "String",
                "BASE_URL",
                "\"" + "https://shownow.pages.dev/api/" + "\""
            )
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
