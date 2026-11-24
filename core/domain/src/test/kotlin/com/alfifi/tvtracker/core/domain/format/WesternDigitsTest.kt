package com.alfifi.tvtracker.core.domain.format

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every number the app draws is Western, including inside an Arabic sentence. */
class WesternDigitsTest {

    @Test
    fun `forcing latin digits keeps the arabic language`() {
        val arabic = Locale.forLanguageTag("ar")
        val western = arabic.withWesternDigits()

        assertThat(western.language).isEqualTo(arabic.language)
        assertThat(western.toLanguageTag()).contains("nu-latn")
        val rendered = DateTimeFormatter.ofPattern("d MMMM yyyy", western).format(LocalDate.of(2026, 7, 9))
        assertThat(rendered.hasArabicIndicDigits()).isFalse()
    }

    @Test
    fun `every app date formatter emits western digits`() {
        val arabic = Locale.forLanguageTag("ar")
        val date = LocalDate.of(1956, 7, 9)

        assertThat(formatShortDate(date).hasArabicIndicDigits()).isFalse()
        assertThat(formatLongDate(date, arabic).hasArabicIndicDigits()).isFalse()
        assertThat(formatIsoDate("1956-07-09", arabic)!!.hasArabicIndicDigits()).isFalse()
    }

    private fun String.hasArabicIndicDigits() = any { it in '\u0660'..'\u0669' }
}
