plugins {
    alias(libs.plugins.app.android.library)
}

android {
    namespace = "com.alfifi.tvtracker.core.testing"
}

dependencies {
    // api: the shared fakes expose these modules' types in their signatures, so consumers
    // compiling against a fake need them on the compile classpath (same project graph as
    // the pre-existing testing -> domain edge that domain/common test classpaths already
    // close; the main jar tasks stay acyclic).
    api(project(":core:domain"))
    api(project(":core:common"))

    api(libs.junit)
    api(libs.truth)
    api(libs.turbine)
    api(libs.kotlinx.coroutines.test)
    api(libs.kotlin.test)

    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
