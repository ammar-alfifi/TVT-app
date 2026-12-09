package com.alfifi.tvtracker.feature.details

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Spoiler protection by absence, not by transparency.
 *
 * A restricted episode row must not compose its still, its overview or its community score at
 * all — a hidden-but-composed subtree still leaks through semantics and image loads. This guard
 * keeps the still and the overview inside the `rich` branch of the row, keeps the episode title
 * (ruled safe) unconditional, keeps the title-level series finish away from episode writes, and
 * keeps the preference out of every sync payload source.
 */
class SpoilerProtectionGuardTest {

    @Test
    fun `the still is composed only on the rich branch`() {
        val header = bodyOf(uiFile("SeasonSection.kt"), "EpisodeHeader")

        val richBranch = header.indexOf("if (rich)")
        val still = header.indexOf("TmdbImages.still")
        assertWithMessage("EpisodeHeader lost its rich branch or its still").that(richBranch).isAtLeast(0)
        assertWithMessage(
            "The still must be requested inside `if (rich)` only — a restricted row issues no " +
                "image request for an unwatched episode",
        ).that(still).isGreaterThan(richBranch)
        assertWithMessage("The episode title stays visible by ruling; EpisodeInfo must keep it")
            .that(bodyOf(uiFile("SeasonSection.kt"), "EpisodeInfo"))
            .contains("episode.name")
    }

    @Test
    fun `the overview is composed only on the rich branch`() {
        val row = bodyOf(uiFile("SeasonSection.kt"), "EpisodeRow")

        val richBranch = row.indexOf("if (rich)")
        val overview = row.indexOf("episode.overview")
        assertWithMessage("EpisodeRow lost its rich branch or its overview").that(richBranch).isAtLeast(0)
        assertWithMessage(
            "The overview must sit inside `if (rich)` — restricted rows do not compose the " +
                "synopsis at all",
        ).that(overview).isGreaterThan(richBranch)
    }

    @Test
    fun `the title-level finish never writes episodes`() {
        val finish = bodyOf(
            File(sourceRoot(), "DetailsViewModel.kt"),
            "onFinishSeriesTitle",
        )

        assertWithMessage(
            "onFinishSeriesTitle must write the title flag only; stamping episodes belongs to " +
                "the explicit opt-in in onCompleteSeries",
        ).that(finish).doesNotContain("setEpisodesWatched")
    }

    @Test
    fun `no sync source mentions spoiler protection`() {
        val syncMain = File(repoRoot(), "core/sync/src/main")
        val violations = syncMain.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (line.contains("spoiler", ignoreCase = true)) {
                        "${file.name}:${index + 1}: ${line.trim()}"
                    } else {
                        null
                    }
                }
            }
            .toList()

        assertWithMessage(
            "Spoiler protection is a local-only preference and must never enter a sync payload:\n" +
                violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    private fun uiFile(name: String): File =
        File(repoRoot(), "feature/details/src/main/kotlin/com/alfifi/tvtracker/feature/details/ui/$name")

    private fun sourceRoot(): File =
        File(repoRoot(), "feature/details/src/main/kotlin/com/alfifi/tvtracker/feature/details")

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    /** The braced body of `fun [name](`, so a violation is reported against its owner. */
    private fun bodyOf(file: File, name: String): String {
        val source = file.readText()
        val signature = Regex("""fun\s+$name\s*\(""").find(source)
            ?: error("${file.name}: `fun $name(` not found — update the guard")
        // Skip the parameter list first: defaults like `onReveal: () -> Unit = {}` carry braces
        // that are not the body's opening brace.
        var parens = 0
        var index = signature.range.last
        while (index < source.length) {
            when (source[index]) {
                '(' -> parens++
                ')' -> {
                    parens--
                    if (parens == 0) break
                }
            }
            index++
        }
        val start = source.indexOf('{', index)
        var depth = 0
        index = start
        while (index < source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, index + 1)
                }
            }
            index++
        }
        error("${file.name}: unbalanced braces after `fun $name(`")
    }
}
