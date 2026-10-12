plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    id("kotlin-parcelize")
}

android {
    namespace = "com.alfifi.tvtracker.core.domain"
}

dependencies {
    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.java.inject)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.runtime)


    testImplementation(project(":core:testing"))
}
