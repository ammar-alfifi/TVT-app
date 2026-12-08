package com.alfifi.tvtracker.feature.details

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * The ratings grid is measured hundreds of times: its cells are inside one `item`, the matrix is
 * `horizontalScroll` inside a scrolling page. Any formatting, band lookup or description built in
 * those composables runs again on every composition — the defect [com.alfifi.tvtracker.feature.details.ui.SeasonRatingsModel]
 * existed to remove. This guard keeps it out, and names the line when a new one appears.
 */
class RatingsRenderGuardTest {

    @Test
    fun `the ratings composables do not compute inside composition`() {
        val files = listOf(
            "RatingCell.kt",
            "RatingsMatrix.kt",
            "SeasonRatingsStrip.kt",
        ).map { File(repoRoot(), "feature/details/src/main/kotlin/com/alfifi/tvtracker/feature/details/ui/$it") }

        assertWithMessage("ratings sources not found").that(files.any { it.isFile }).isTrue()

        val violations = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (FORBIDDEN.containsMatchIn(line)) {
                    "${file.name}:${index + 1}: ${line.trim()}"
                } else {
                    null
                }
            }
        }
        assertWithMessage(
            "Ratings cells, the matrix and the strip must only place values built by " +
                "SeasonRatingsModel (see seasonRatingsModel.buildMatrix/buildStrip):\n" +
                violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    private companion object {
        /** Formatting, band selection and `String.format` belong to the model, not to a cell. */
        val FORBIDDEN = Regex("""\b(String\.format\(|formatScore\(|bucketFor\()""")
    }
}
