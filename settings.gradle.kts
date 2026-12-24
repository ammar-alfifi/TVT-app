pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        // JitPack is restricted to the three groups this build actually consumes
        // (grep of gradle/libs.versions.toml): chucker, KMPalette and the showcase
        // layout. Anything else must come from google()/mavenCentral() above.
        maven("https://jitpack.io") {
            content {
                includeGroupByRegex("com\\.github\\.chuckerteam\\.chucker")
                includeGroupByRegex("io\\.github\\.iammohdzaki\\.kmpalette")
                includeGroupByRegex("ly\\.com\\.tahaben")
            }
        }
    }
}

rootProject.name = "WatchTracker"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":core:domain")
include(":core:data")
include(":core:common")
include(":core:network")
include(":core:ui")
include(":core:testing")
include(":core:database")
include(":core:notifications")
include(":core:sync")
include(":feature:auth")
include(":feature:browse")
include(":feature:settings")
include(":feature:explore")
include(":feature:details")
include(":feature:library")
include(":feature:profile")
include(":feature:notifications")
