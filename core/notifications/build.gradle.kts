plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
}

android {
    namespace = "com.alfifi.tvtracker.core.notifications"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:domain"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.java.inject)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    // Robolectric so the blocked-channel delivery path can run against a real (shadowed)
    // NotificationManager instead of only the pure isChannelDeliverable decision.
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
}
