import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport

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
    implementation(project(":core:notifications"))
    implementation(project(":core:network"))
    implementation(project(":core:common"))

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

    // The snapshot's freshness contract needs the real database and the real repository: a JVM
    // test cannot prove that a raw SQL write is visible to the next read.
    androidTestImplementation(project(":core:testing"))
    androidTestImplementation(libs.test.ext.junit)
    androidTestImplementation(libs.test.core)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.room.testing)
}

// ---- JaCoCo: coverage report + verification for :core:data (webimport package only) ----
// Wired lazily with plain file trees; the Android variant API is off-limits on this toolchain
// (see build-logic/convention/src/main/kotlin/config/Jacoco.kt).

val coverageExecutionData = fileTree(layout.buildDirectory) {
    include("outputs/unit_test_code_coverage/**/*.exec")
    include("jacoco/*.exec")
}

val coverageExcludedClasses = listOf(
    "**/R.class",
    "**/R\$*.class",
    "**/BuildConfig.*",
    "**/*_Factory*.*",
    "**/*_MembersInjector*.*",
    "**/Manifest*.*",
    "**/*Test*.*",
    "**/di/**",
    "**/Hilt_*",
    "**/*_HiltModules*",
    "**/Dagger*",
)

val coverageClassDirs = listOf(
    "intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes",
    "intermediates/javac/debug/compileDebugJavaWithJavac/classes",
).map { classesDir ->
    fileTree(layout.buildDirectory.dir(classesDir)) {
        include("com/alfifi/tvtracker/core/data/webimport/**")
        exclude(coverageExcludedClasses)
    }
}

val coverageSourceDirs = files("src/main/java", "src/main/kotlin")

tasks.register<JacocoReport>("coverageReport") {
    group = "verification"
    description = "Generates the JaCoCo XML/HTML coverage report for :core:data (webimport package only)."
    dependsOn("testDebugUnitTest")
    doFirst {
        check(classDirectories.files.any { dir -> dir.walkTopDown().any { it.extension == "class" } }) {
            "No classes matched the :core:data coverage filter — the class directories are stale."
        }
    }

    executionData(coverageExecutionData)
    classDirectories.setFrom(coverageClassDirs)
    sourceDirectories.setFrom(coverageSourceDirs)

    reports {
        xml.required.set(true)
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/coverageReport/coverageReport.xml"))
        html.required.set(true)
        html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/coverageReport/html"))
    }
}

// عتبة التغطية — مقاسة 93.9% على webimport؛ العتبة دونه بهامش أمان.
val minLineCoverage = "0.90".toBigDecimal()

tasks.register<JacocoCoverageVerification>("verifyCoverage") {
    group = "verification"
    description = "Verifies :core:data (webimport package only) LINE coverage is at least $minLineCoverage."
    dependsOn("testDebugUnitTest")
    doFirst {
        check(classDirectories.files.any { dir -> dir.walkTopDown().any { it.extension == "class" } }) {
            "No classes matched the :core:data coverage filter — the class directories are stale."
        }
    }

    executionData(coverageExecutionData)
    classDirectories.setFrom(coverageClassDirs)
    sourceDirectories.setFrom(coverageSourceDirs)

    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = minLineCoverage
            }
        }
    }
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn("verifyCoverage")
}
