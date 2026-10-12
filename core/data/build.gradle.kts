plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
    id("kotlin-parcelize")
}

android {
    namespace = "com.alfifi.tvtracker.core.data"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:network"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.java.inject)

    implementation(libs.retrofit)

    implementation(libs.timber)

    testImplementation(project(":core:testing"))
}
