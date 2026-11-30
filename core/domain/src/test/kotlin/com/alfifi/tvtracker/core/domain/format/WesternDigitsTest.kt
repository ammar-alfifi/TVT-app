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

    // ---- typed text ----

    @Test
    fun `arabic-indic digits typed in a field become western`() {
        // An Arabic keyboard types ٠١٢…; the smart-list number boxes read them with toIntOrNull().
        assertThat("٢٠٠٠".withWesternDigits()).isEqualTo("2000")
        assertThat("٠١٢٣٤٥٦٧٨٩".withWesternDigits()).isEqualTo("0123456789")
    }

    @Test
    fun `persian digits typed in a field become western`() {
        assertThat("۱۳۹۶".withWesternDigits()).isEqualTo("1396")
    }

    @Test
    fun `the arabic decimal separator becomes a dot`() {
        assertThat("٨٫٥".withWesternDigits()).isEqualTo("8.5")
    }

    @Test
    fun `other text is untouched`() {
        // Applied to whole field contents, not to a digits-only string: letters and quoting marks
        // must survive, and a Western number must not be touched twice.
        assertThat("الموسم 2 “x”".withWesternDigits()).isEqualTo("الموسم 2 “x”")
        assertThat("".withWesternDigits()).isEmpty()
    }
}
