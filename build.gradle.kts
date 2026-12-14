plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    // Deliberately no versions/doctor/dependency-analysis/sonatype plugins here:
    // they were declared `apply false` and wired into no module, which only
    // implied a vulnerability gate that never ran. Removed in Phase 1 instead of
    // being applied half-way; dependency freshness is covered by Dependabot.
}

