plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    // dependency-analysis must be applied at the root; it is report-only here (all
    // severities warn, nothing wired into `check`). See docs/reviews/2026-12/
    // under dependency-analysis for the promotion path to a blocking gate.
    alias(libs.plugins.dependencyAnalysis)
}

dependencyAnalysis {
    issues {
        all {
            onUnusedDependencies { severity("warn") }
            onUsedTransitiveDependencies { severity("warn") }
            onIncorrectConfiguration { severity("warn") }
        }
    }
}

