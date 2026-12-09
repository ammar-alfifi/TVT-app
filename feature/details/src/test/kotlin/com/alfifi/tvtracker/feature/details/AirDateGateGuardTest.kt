package com.alfifi.tvtracker.feature.details

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * An air date is a display fact, never a gate on what the user can record.
 *
 * It used to sit in three write paths (the season mark, «علّم ما حتى هنا» and the next-up card)
 * and to hide a hole from the next-up card, so the same announced episode could be recorded from
 * its row and refused from the card. This guard keeps the gate out of the write paths and out of
 * the resume answer, and keeps the deleted `aired()` helper and its `NotAired` event from coming
 * back. The one surviving use is the minutes a season still owes, inside
 * [DetailsInsights.seasonProgress].
 */
class AirDateGateGuardTest {

    @Test
    fun `no write path gates on an air date`() {
        val viewModel = File(sourceRoot(), "DetailsViewModel.kt")
        assertWithMessage("the details view model is missing").that(viewModel.isFile).isTrue()

        val violations = WRITE_PATHS.mapNotNull { name ->
            val body = bodyOf(viewModel, name)
            GATE.find(body)?.let { "$name: ${it.value.trim()}" }
        }

        assertWithMessage(
            "An air date must never gate a write — every episode row is recordable, and the row " +
                "itself warns «لم تُعرض بعد»:\n" + violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    @Test
    fun `the next-up answer does not read air dates`() {
        val resume = File(sourceRoot(), "EpisodeResume.kt")
        assertWithMessage("the resume source is missing").that(resume.isFile).isTrue()

        val violations = resume.readLines().mapIndexedNotNull { index, line ->
            if (GATE.containsMatchIn(line)) "EpisodeResume.kt:${index + 1}: ${line.trim()}" else null
        }

        assertWithMessage(
            "EpisodeResume.nextUp answers from the marks alone; an announced episode is a hole " +
                "the user can still fill:\n" + violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    @Test
    fun `the aired helper and the not-aired event are gone`() {
        val violations = mainSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (DELETED.containsMatchIn(line)) "${file.name}:${index + 1}: ${line.trim()}" else null
            }
        }

        assertWithMessage(
            "`aired()` and `EpisodeEvent.NotAired` were deleted with the gate; a second " +
                "implementation of the same rule is not allowed:\n" + violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    @Test
    fun `air dates stay inside the minutes a season owes`() {
        val insights = File(sourceRoot(), "DetailsInsights.kt")
        assertWithMessage("the insights source is missing").that(insights.isFile).isTrue()
        val allowed = bodyOf(insights, "seasonProgress")

        val violations = mainSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (HAS_AIRED.containsMatchIn(line) && !allowed.contains(line.trim())) {
                    "${file.name}:${index + 1}: ${line.trim()}"
                } else {
                    null
                }
            }
        }

        assertWithMessage(
            "`hasAired` belongs to DetailsInsights.seasonProgress only, where it keeps an " +
                "unwatched future episode out of minutesLeft:\n" + violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    private fun mainSources(): List<File> = sourceRoot().walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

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

    /**
     * The braced body of `fun [name](`, so a gate is reported against the function that owns it.
     * A rename fails loudly instead of passing silently.
     */
    private fun bodyOf(file: File, name: String): String {
        val source = file.readText()
        val signature = Regex("""fun\s+$name\s*\(""").find(source)
            ?: error("${file.name}: `fun $name(` not found — update the guard")
        val start = source.indexOf('{', signature.range.last)
        var depth = 0
        var index = start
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

    private companion object {
        /** The episode write paths of the details screen; a new one belongs in this list. */
        val WRITE_PATHS = listOf(
            "onMarkNextEpisode",
            "onToggleEpisodeWatch",
            "onMarkSeasonWatched",
            "markSeason",
            "onWatchUntil",
            "onCompleteSeries",
            "writeEpisodes",
        )

        /** A gate on an air date, in any of its spellings. */
        val GATE = Regex("""\bhasAired\b|\baired\s*\(\)""")

        /** The two symbols the gate owned; both were deleted. */
        val DELETED = Regex("""\bNotAired\b|\baired\s*\(\)""")

        val HAS_AIRED = Regex("""\bhasAired\b""")
    }
}
