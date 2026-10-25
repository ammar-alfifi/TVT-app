plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
    id("kotlin-parcelize")
}

android {
    namespace = "com.alfifi.tvtracker.core.data"

    sourceSets {
        // The golden payloads live in `core/testing/fixtures` so every module can reuse them; the
        // codec tests here read the same files off the unit-test classpath.
        getByName("test").resources.srcDir(rootProject.file("core/testing/fixtures"))
    }
}

dependencies {
    api(project(":core:database"))
    implementation(project(":core:domain"))
    implementation(project(":core:network"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.dataStore.preferences)
    implementation(libs.androidx.paging.runtime.ktx)
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization)
    implementation(libs.java.inject)

    implementation(libs.retrofit)

    implementation(libs.timber)

    testImplementation(project(":core:testing"))
}
