package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Regression guard for the zero-points defect: `BadgeWatcherViewModel` existed, its unit tests
 * passed, and nothing in the app ever created it — so `checkBadges()` never ran, the unlock
 * ledger stayed empty, and every user's points read zero however much they watched or rated.
 * A ViewModel that constructs correctly in isolation proves nothing about the host; this guard
 * pins the wiring itself, the way the details render guard pins its composables.
 */
class BadgeWatcherWiringGuardTest {

    @Test
    fun `the shell creates the badge watcher and announces its unlocks`() {
        val root = repoRoot()
        val navigation = File(
            root,
            "app/src/main/kotlin/com/alfifi/tvtracker/navigation/AppNavigation.kt",
        )
        val announcements = File(
            root,
            "app/src/main/kotlin/com/alfifi/tvtracker/navigation/BadgeAnnouncements.kt",
        )
        val watcher = File(
            root,
            "feature/profile/src/main/kotlin/com/alfifi/tvtracker/feature/profile/" +
                "BadgeWatcherViewModel.kt",
        )

        assertWithMessage("navigation sources not found").that(navigation.isFile).isTrue()
        assertWithMessage("badge announcement source not found")
            .that(announcements.isFile).isTrue()
        assertWithMessage("badge watcher source not found").that(watcher.isFile).isTrue()

        val navigationText = navigation.readText()
        assertWithMessage(
            "AppNavigation must create BadgeWatcherViewModel (hiltViewModel) above the tabs " +
                "and collect its unlocks via announceUnlocked; an orphaned watcher leaves " +
                "every user's points at zero",
        ).that(navigationText).contains("BadgeWatcherViewModel")
        assertWithMessage("AppNavigation must start the badge announcements")
            .that(navigationText).contains("announceUnlocked")

        assertWithMessage("announcements must collect the watcher's unlocked flow")
            .that(announcements.readText()).contains("unlocked")

        assertWithMessage("the watcher must keep triggering the badge check on stats changes")
            .that(watcher.readText()).contains("checkBadges()")
    }

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }
}
