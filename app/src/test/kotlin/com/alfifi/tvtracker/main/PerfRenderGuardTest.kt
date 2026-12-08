package com.alfifi.tvtracker.main

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * The render guards of the performance plan, as source scans — the same shape as
 * [com.alfifi.tvtracker.feature.details.RatingsRenderGuardTest].
 *
 * Three rules that a reviewer cannot be trusted to remember:
 *
 * 1. A score is formatted by `RatingFormat`, never by a `String.format` inside a composable. The
 *    rule was written after four surfaces each carried their own byte-identical format call and
 *    three more carried a private helper around it.
 * 2. `TvRemoteImage` builds its `ImageRequest` inside `remember`: a request rebuilt per composition
 *    threw away Coil's identity and re-asked for artwork the cache already held.
 * 3. The library's derived shelves never read `user_media` whole — they share one narrow projection.
 *
 * Every message names the file and line, so the fix is not a search.
 */
class PerfRenderGuardTest {

    @Test
    fun `scores are formatted by the model, not inside a composable`() {
        val files = renderFiles()
        assertWithMessage("no render sources found under feature/*/src/main/**/ui")
            .that(files)
            .isNotEmpty()

        val violations = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (FORMAT.containsMatchIn(line)) "${file.relativeTo(root())}:${index + 1}: ${line.trim()}" else null
            }
        }
        assertWithMessage(
            "A score is drawn, not computed: call RatingFormat.oneDecimal/profileDecimal " +
                "(core/domain/format/RatingFormat.kt) instead of formatting in the render layer:\n" +
                violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    @Test
    fun `the remote image builds its request inside remember`() {
        val file = File(
            root(),
            "core/ui/src/main/kotlin/com/alfifi/tvtracker/core/ui/component/TvRemoteImage.kt",
        )
        assertWithMessage("TvRemoteImage.kt not found").that(file.isFile).isTrue()

        val depthAtBuilder = mutableListOf<Int>()
        val rememberDepths = mutableSetOf<Int>()
        var depth = 0
        file.readLines().forEach { line ->
            if (line.contains("remember(")) rememberDepths += depth + 1
            if (line.contains("ImageRequest.Builder(")) depthAtBuilder += depth
            depth += line.count { it == '{' } - line.count { it == '}' }
        }

        assertWithMessage("TvRemoteImage.kt builds no ImageRequest").that(depthAtBuilder).isNotEmpty()
        assertWithMessage(
            "Every ImageRequest.Builder( in TvRemoteImage.kt must sit inside remember(url) { … }, " +
                "or Coil is handed a new request on every recomposition.",
        ).that(depthAtBuilder.filterNot { it in rememberDepths }).isEmpty()
    }

    @Test
    fun `the library shelves never read the whole user_media table`() {
        val file = File(
            root(),
            "core/data/src/main/kotlin/com/alfifi/tvtracker/core/data/repository/LibraryRepositoryImpl.kt",
        )
        assertWithMessage("LibraryRepositoryImpl.kt not found").that(file.isFile).isTrue()

        val lines = file.readLines()
        // One exemption, written here rather than assumed: `observeAllEntries` answers the profile's
        // activity sections, which read twelve columns of every row (score, dates, art, series flag).
        // Narrowing it would just move this projection into another name.
        val exempt = lines.indexOfFirst { it.contains("override fun observeAllEntries()") }
        val violations = lines.mapIndexedNotNull { index, line ->
            val allowed = exempt >= 0 && index >= exempt && index <= exempt + 2
            if (line.contains("observeAllRows(") && !allowed) "${index + 1}: ${line.trim()}" else null
        }
        assertWithMessage(
            "The library's shelves read `observeShowShelf()` (one shared, narrow projection). " +
                "`observeAllRows()` is the profile dashboard's read; a shelf that needs a column " +
                "must add it to the projection instead of reading the table whole:\n" +
                violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    /** Every `.kt` under a `feature` module's `ui` package: that is the render layer. */
    private fun renderFiles(): List<File> =
        File(root(), "feature").listFiles().orEmpty()
            .filter { it.isDirectory }
            .flatMap { module -> File(module, "src/main/kotlin").walkTopDown().toList() }
            .filter { it.isFile && it.extension == "kt" && "${it.parentFile?.name}" == "ui" }

    private fun root(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    private companion object {
        /** A score's shape lives in `RatingFormat`; these two are what it replaced. */
        val FORMAT = Regex("""(?<!RatingFormat\.)\b(String\.format\(|formatScore\(|formatRating\(|oneDecimal\()""")
    }
}
