plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.android.library.compose)
    alias(libs.plugins.app.hilt)
}

android {
    namespace = "com.alfifi.tvtracker.core.ui"

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:domain"))
    implementation(libs.coil.compose)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.google.material)

    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.animation.graphics)
    implementation(libs.androidx.compose.constraintlayout)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.ktx)

    implementation(libs.accompanist.placeholder)
    implementation(libs.lottie)
    implementation(libs.lottie.compose)
    implementation(libs.kmpalette.theme.core)

    // The compose BOM platform is added to implementation/androidTest by the convention plugin
    // only, so the unit-test configuration needs its own platform for the BOM-managed
    // ui-test-junit4 version to resolve. Robolectric runs the Compose tests on the JVM.
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    // Declares ComponentActivity in the merged debug manifest Robolectric launches from;
    // without it createComposeRule cannot resolve the activity (Robolectric PR 4736).
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
