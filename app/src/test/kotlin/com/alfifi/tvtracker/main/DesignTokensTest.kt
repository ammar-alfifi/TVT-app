package com.alfifi.tvtracker.main

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Enforces `docs/DESIGN_SYSTEM.md` on the code that draws the app.
 *
 * Two rules, both of which regressed silently before this test existed:
 *
 * 1. **Spacing goes through `TvSpacing`.** A 4/8/12/16/24/32dp gap written as a literal inside
 *    `padding`, `PaddingValues`, `Arrangement.spacedBy` or a `Spacer` is the same distance spelled
 *    a second way, and the two spellings drift.
 * 2. **Colours come from the theme or from `MediaPalette`.** A `Color(0x…)` in a screen ignores the
 *    active palette, which is the one thing the dynamic theme must never allow. The three files
 *    listed below are the documented exceptions: the shared media palette, and the two share-card
 *    painters whose export must look the same for everyone.
 * 3. **Cards go through `TvCard`.** §2 fixes the card surface as `surfaceContainerHigh` *plus* a 1dp
 *    `outlineVariant` edge whenever the fill is closer than 1.5:1 to the page — and the palette puts
 *    that pair at 1.22:1. Material's own `Card` draws the fill without the edge, so a screen that
 *    composes one gets a rectangle the eye cannot find. That is not a preference to restate in a
 *    comment; it is a rule with one implementation and a failing build for the second.
 */
class DesignTokensTest {

    @Test
    fun `spacing positions use the spacing scale`() {
        val violations = sources().flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (!spacingViolation(line)) null else "${relative(file)}:${index + 1}: ${line.trim()}"
            }
        }
        assertWithMessage(
            "Spacing literals (docs/DESIGN_SYSTEM.md §1 — use TvSpacing.xxs/xs/sm/md/lg/xl):\n" +
                violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    @Test
    fun `colours come from the theme or the media palette`() {
        val violations = sources().flatMap { file ->
            val path = relative(file)
            if (path in COLOUR_EXCEPTIONS) return@flatMap emptyList()
            file.readLines().mapIndexedNotNull { index, line ->
                if (!COLOUR.containsMatchIn(line)) null else "$path:${index + 1}: ${line.trim()}"
            }
        }
        assertWithMessage(
            "Hardcoded colours (docs/DESIGN_SYSTEM.md §1 — use MaterialTheme.colorScheme or " +
                "MediaPalette):\n" + violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    @Test
    fun `cards are composed through TvCard`() {
        val violations = sources().flatMap { file ->
            if (relative(file) in CARD_EXCEPTIONS) return@flatMap emptyList()
            file.readLines().mapIndexedNotNull { index, line ->
                if (!BARE_CARD.containsMatchIn(line)) {
                    null
                } else {
                    "${relative(file)}:${index + 1}: ${line.trim()}"
                }
            }
        }
        assertWithMessage(
            "Bare Material cards (docs/DESIGN_SYSTEM.md §2 — use TvCard, which owns the " +
                "surfaceContainerHigh + 1dp outlineVariant pair):\n" + violations.joinToString("\n"),
        ).that(violations).isEmpty()
    }

    // ---- rules -------------------------------------------------------------------------------

    private fun spacingViolation(line: String): Boolean =
        SPACER.containsMatchIn(line) ||
            (SPACING_CALL.containsMatchIn(line) && SPACING_LITERAL.containsMatchIn(line)) ||
            PADDING_ARGUMENT.matches(line)

    // ---- reading -----------------------------------------------------------------------------

    /** Every Kotlin file the app ships, i.e. under `src/main` of any module. */
    private fun sources(): List<File> = listOf("core", "feature", "app").flatMap { module ->
        File(repoRoot(), module).walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.path.contains("/src/main/") }
            .toList()
    }

    private fun relative(file: File): String =
        file.path.removePrefix(repoRoot().path).trimStart('/')

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    private companion object {
        /** The spacing scale of `TvSpacing`: any of these six values is a token, not a number. */
        const val SCALE = "4|8|12|16|24|32"

        val SPACING_CALL = Regex("\\b(padding|absolutePadding|spacedBy|PaddingValues)\\(")
        val SPACING_LITERAL = Regex("(?<![\\w.])($SCALE)\\.dp(?![\\w])")
        val PADDING_ARGUMENT = Regex(
            "^\\s*(?:start|end|top|bottom|horizontal|vertical|all)" +
                "\\s*=\\s*(?:$SCALE)\\.dp,?\\s*$",
        )
        val SPACER = Regex("Spacer\\(\\s*modifier\\s*=\\s*Modifier\\.(?:height|width)\\((?:$SCALE)\\.dp\\)")

        val COLOUR = Regex("Color\\(0x")

        /**
         * A card composed by hand: `Card(`, `OutlinedCard(`, `ElevatedCard(`, and the same names
         * reached through a receiver. `TvCard(` and `CardDefaults.` are deliberately not matched:
         * the first is the one implementation, the second is not a card.
         */
        val BARE_CARD = Regex("(?<![\\w.])(?:Outlined|Elevated|Sliced)?Card\\s*\\(")

        /** The design system's own card is where the rule is implemented, not violated. */
        val CARD_EXCEPTIONS = setOf(
            "core/ui/src/main/kotlin/com/alfifi/tvtracker/core/ui/component/TvCard.kt",
        )

        /** The documented exceptions: the product palette, and the two shared-image painters. */
        val COLOUR_EXCEPTIONS = setOf(
            "core/ui/src/main/kotlin/com/alfifi/tvtracker/core/ui/theme/MediaPalette.kt",
            "feature/details/src/main/kotlin/com/alfifi/tvtracker/feature/details/ui/MediaShareChart.kt",
            "feature/details/src/main/kotlin/com/alfifi/tvtracker/feature/details/ui/MediaShareDialog.kt",
        )
    }
}
