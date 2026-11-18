package com.alfifi.tvtracker.feature.details

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Compose's `Modifier.padding` rejects negative values at composition time, so one negative optical
 * inset takes the whole details screen down before anything is rendered. Use `Modifier.offset` for
 * optical shifts and keep touch targets inside a correctly sized slot instead.
 */
class DetailsPaddingGuardTest {

    @Test
    fun `details composables never pass a negative padding`() {
        val sources = File(repoRoot(), "feature/details/src/main/kotlin")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertWithMessage("details sources not found").that(sources).isNotEmpty()

        val violations = sources.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (NEGATIVE_PADDING.containsMatchIn(line)) {
                    "${file.relativeTo(repoRoot())}:${index + 1}: ${line.trim()}"
                } else {
                    null
                }
            }
        }
        assertWithMessage(violations.joinToString("\n"))
            .that(violations)
            .isEmpty()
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
        val NEGATIVE_PADDING = Regex("padding\\((?:[^()]*?[=,]\\s*)?-\\s*[A-Za-z0-9]")
    }
}
