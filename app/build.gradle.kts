import java.util.Properties

plugins {
    alias(libs.plugins.app.android.application)
    alias(libs.plugins.app.android.application.compose)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
    id("org.jetbrains.kotlin.plugin.parcelize")
}

/**
 * Versioning policy: `MAJOR.MINOR.PATCH` → `MAJOR * 10_000 + MINOR * 100 + PATCH`, so a Play
 * upload only needs the name bumped and the code always moves forward. 1.0.0 → 10000.
 */
val appVersionName = "1.0.94"
// The version *code* must keep rising or Android refuses the update; the published *name* is
// what the user asked for, so it moves with the name and always past builds already out.
// 10019 shipped as 1.0.7, 10020 as 1.0.8, 10021 as 1.0.9, 10022 as 1.0.10, 10023 as 1.0.11,
// 10024 as 1.0.12, 10025 as 1.0.13, 10026 as 1.0.14, 10027 as 1.0.15, 10028 as 1.0.16,
// 10029 as 1.0.17, 10030 as 1.0.18, 10031 as 1.0.19, 10032 as 1.0.20, 10033 as 1.0.21,
// 10034 as 1.0.22, 10035 as 1.0.23, 10036 as 1.0.24, 10037 as 1.0.25, 10038 as 1.0.26,
// 10039 as 1.0.27, 10040 as 1.0.28, 10041 as 1.0.29, 10042 as 1.0.30, 10043 as 1.0.31,
// 10044 as 1.0.32, 10045 as 1.0.33, 10046 as 1.0.34, 10047 as 1.0.35, 10048 as 1.0.36,
// 10049 as 1.0.37, 10050 as 1.0.38, 10051 as 1.0.39, 10052 as 1.0.40, 10053 as 1.0.41,
// 10054 as 1.0.42, 10055 as 1.0.43, 10056 as 1.0.44, 10057 as 1.0.45, 10058 as 1.0.46,
// 10059 as 1.0.47, 10060 as 1.0.48, 10061 as 1.0.49, 10062 as 1.0.50, 10063 as 1.0.51,
// 10064 as 1.0.52, 10065 as 1.0.53, 10066 as 1.0.54, 10067 as 1.0.55, 10068 as 1.0.56,
// 10069 as 1.0.57, 10070 as 1.0.58, 10071 as 1.0.59, 10072 as 1.0.60, 10073 as 1.0.61,
// 10074 as 1.0.62, 10075 as 1.0.63, 10076 as 1.0.64, 10077 as 1.0.65, 10078 as 1.0.66,
// 10079 as 1.0.67, 10080 as 1.0.68, 10081 as 1.0.69, 10084 as 1.0.72, 10085 as 1.0.73,
// 10086 as 1.0.74, 10087 as 1.0.75, 10088 as 1.0.76, 10089 as 1.0.77, 10090 as 1.0.78,
// 10091 as 1.0.79, 10092 as 1.0.80, 10093 as 1.0.81, 10094 as 1.0.82, 10095 as 1.0.83,
// 10096 as 1.0.84, 10097 as 1.0.85, 10098 as 1.0.86, 10099 as 1.0.87, 10100 as 1.0.88,
// 10101 as 1.0.89, 10102 as 1.0.90, 10103 as 1.0.91, 10104 as 1.0.92, 10105 as 1.0.93;
// this release moves both the name and the code forward, so the signed APK installs over
// 1.0.93 and a store upload is accepted.
val appVersionCode = 10106

/**
 * Release signing never lives in the repository: the keystore sits outside it and is referenced
 * through `keystore.properties` (git-ignored) or `TVT_*` environment variables for CI.
 */
val signingProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun signingValue(property: String, environment: String): String? =
    signingProperties.getProperty(property) ?: System.getenv(environment)

val releaseStorePath = signingValue("storeFile", "TVT_KEYSTORE")
val releaseStorePassword = signingValue("storePassword", "TVT_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "TVT_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "TVT_KEY_PASSWORD")
val hasReleaseSigning = listOf(
    releaseStorePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }

android {
    namespace = "com.alfifi.tvtracker"

    defaultConfig {
        applicationId = "com.alfifi.tvtracker"
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
            signingConfig = signingConfigs.getByName("debug")
            manifestPlaceholders["oauthScheme"] =
                rootProject.extra["googleOAuthSchemeDebug"] as String
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            manifestPlaceholders["oauthScheme"] =
                rootProject.extra["googleOAuthSchemeRelease"] as String
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    /**
     * Language resources ship whole. MainActivity applies the chosen locale at runtime (AppCompat
     * per-app language), so a Play install that split `ar` out would switch to missing strings.
     */
    bundle {
        language {
            enableSplit = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/ui-tooling_release.kotlin_module",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.data)
    implementation(projects.core.common)
    implementation(projects.core.network)
    implementation(projects.core.ui)
    implementation(projects.feature.auth)
    implementation(projects.feature.browse)
    implementation(projects.feature.settings)
    implementation(projects.feature.explore)
    implementation(projects.feature.details)
    implementation(projects.feature.library)
    implementation(projects.feature.profile)
    implementation(projects.feature.notifications)
    implementation(projects.core.notifications)
    implementation(projects.core.sync)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.java.inject)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)

    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.animation.graphics)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.coil.compose)
    implementation(libs.kmpalette.theme.core)
    implementation(libs.showcase.layout.compose)
    // The showcase library ships Kotlin 2.4 metadata; Hilt's javac processor reads the same
    // classes and refuses metadata newer than its bundled kotlin-metadata-jvm (2.3), so the
    // annotation-processing classpath carries the matching reader. Compile/runtime stay on 2.3.
    annotationProcessor(libs.kotlin.metadata.jvm)

    implementation(libs.retrofit)
    // No okhttp-logging-interceptor here: BaseHttpClient (core:network) owns it as a
    // debugImplementation; the app module never referenced the class directly.

    implementation(libs.timber)
    implementation(libs.google.material)
    debugImplementation(libs.leakcanary)
    debugImplementation(libs.chucker)
    releaseImplementation(libs.chucker.no.op)

    testImplementation(project(":core:testing"))
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.test.ext.junit)
    androidTestImplementation(libs.test.core)
}

/**
 * `assembleRelease` / `bundleRelease` must fail loudly instead of producing an unsigned artifact
 * that only Play would reject.
 */
val ensureReleaseSigning = tasks.register("ensureReleaseSigning") {
    // Plain values only: capturing the build script here breaks the configuration cache.
    val configured = hasReleaseSigning
    val message = "Release signing is not configured. Add keystore.properties (storeFile, " +
        "storePassword, keyAlias, keyPassword) or set TVT_KEYSTORE / TVT_KEYSTORE_PASSWORD / " +
        "TVT_KEY_ALIAS / TVT_KEY_PASSWORD."
    doFirst {
        check(configured) { message }
    }
}

tasks.matching { it.name == "bundleRelease" || it.name == "assembleRelease" }.configureEach {
    dependsOn(ensureReleaseSigning)
}
