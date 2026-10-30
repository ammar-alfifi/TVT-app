import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    alias(libs.plugins.app.android.library)
    alias(libs.plugins.app.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.app.kotlin.serialization)
}

android {
    namespace = "com.alfifi.tvtracker.core.sync"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:database"))
    implementation(project(":core:domain"))
    implementation(project(":core:network"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.dataStore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization)
    implementation(libs.java.inject)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.retrofit)
    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.work.testing)
}

// ---- JaCoCo: coverage report + verification for :core:sync (whole module) ----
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
        include("com/alfifi/tvtracker/core/sync/**")
        exclude(coverageExcludedClasses)
    }
}

val coverageSourceDirs = files("src/main/java", "src/main/kotlin")

tasks.register<JacocoReport>("coverageReport") {
    group = "verification"
    description = "Generates the JaCoCo XML/HTML coverage report for :core:sync (whole module)."
    dependsOn("testDebugUnitTest")
    doFirst {
        check(classDirectories.files.any { dir -> dir.walkTopDown().any { it.extension == "class" } }) {
            "No classes matched the :core:sync coverage filter — the class directories are stale."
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

// عتبة التغطية — مقاسة 84.5% على الوحدة؛ العتبة دونه بهامش أمان.
val minLineCoverage = "0.80".toBigDecimal()

tasks.register<JacocoCoverageVerification>("verifyCoverage") {
    group = "verification"
    description = "Verifies :core:sync (whole module) LINE coverage is at least $minLineCoverage."
    dependsOn("testDebugUnitTest")
    doFirst {
        check(classDirectories.files.any { dir -> dir.walkTopDown().any { it.extension == "class" } }) {
            "No classes matched the :core:sync coverage filter — the class directories are stale."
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
