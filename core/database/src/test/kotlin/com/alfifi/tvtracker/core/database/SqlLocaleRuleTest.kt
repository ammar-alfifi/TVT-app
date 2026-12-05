package com.alfifi.tvtracker.core.database

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Enforces «no Arabic inside SQL» on `core:database`.
 *
 * A query that builds a user-visible word (`'الحلقة ' || e.episode`) puts Arabic on the screen of
 * any locale, and SQL is the one layer with no `stringResource` to reach for: the fix belongs where
 * the row is drawn. This test reads every string literal that looks like SQL and refuses a single
 * character of U+0600..U+06FF in it — a comment may still explain the rule in Arabic.
 */
class SqlLocaleRuleTest {

    @Test
    fun `no SQL literal carries Arabic text`() {
        val violations = sqlLiterals()
            .filter { (_, literal) -> literal.any { it in ARABIC } }
            .map { (where, literal) -> "$where: ${literal.take(120)}" }

        assertWithMessage(violations.joinToString("\n"))
            .that(violations)
            .isEmpty()
    }

    @Test
    fun `the scan actually sees the queries it is supposed to guard`() {
        // A regex that stopped matching would make the rule above pass on nothing.
        val literals = sqlLiterals()
        assertWithMessage("the SQL scan found no literals").that(literals).isNotEmpty()
        assertWithMessage("the episode query was not scanned")
            .that(literals.any { (_, literal) -> literal.contains("FROM episodes") })
            .isTrue()
    }

    /** Every SQL-looking string literal in `core/database/src/main`, with its file and line. */
    private fun sqlLiterals(): List<Pair<String, String>> = sources().flatMap { file ->
        val text = file.readText()
        LITERAL.findAll(stripComments(text)).mapNotNull { match ->
            val literal = match.groupValues[1]
            if (SQL_MARKERS.any { marker -> literal.contains(marker, ignoreCase = true) }) {
                val line = text.take(match.range.first).count { it == '\n' } + 1
                "${file.name}:$line" to literal
            } else {
                null
            }
        }.toList()
    }

    /**
     * Removes comments so an Arabic doc line is not mistaken for a query. Only the block and line
     * comment forms are used in this module, and no comment contains a quote.
     */
    private fun stripComments(source: String): String {
        val noBlock = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL).replace(source, " ")
        return noBlock.lineSequence().joinToString("\n") { line ->
            line.substringBefore("//")
        }
    }

    private fun sources(): List<File> =
        File(repoRoot(), "core/database/src/main").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    private companion object {
        val ARABIC = '\u0600'..'\u06FF'

        /** The SQL verbs whose presence makes a literal a query rather than prose. */
        val SQL_MARKERS = listOf("SELECT ", "INSERT ", "UPDATE ", "DELETE ", "FROM ")

        /** A Kotlin string literal, including a raw one. */
        val LITERAL = Regex("\"([^\"]*)\"", RegexOption.DOT_MATCHES_ALL)
    }
}
