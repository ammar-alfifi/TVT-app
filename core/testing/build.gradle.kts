plugins {
    alias(libs.plugins.app.android.library)
}

android {
    namespace = "com.alfifi.tvtracker.core.testing"
}

dependencies {
    implementation(project(":core:domain"))

    api(libs.junit)
    api(libs.truth)
    api(libs.turbine)
    api(libs.kotlinx.coroutines.test)
    api(libs.kotlin.test)

    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
