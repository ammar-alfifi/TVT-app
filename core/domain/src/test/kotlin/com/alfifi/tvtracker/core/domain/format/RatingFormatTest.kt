package com.alfifi.tvtracker.core.domain.format

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

/**
 * The formatting model is a **pure move**: every surface that used to call `String.format` inline
 * now calls this, and the strings must be byte-identical or a screenshot changes.
 *
 * `Locale.US` pins the dot separator and Western digits; the profile's variant keeps the device
 * language but forces Western digits (that is what `withWesternDigits()` is for, and unifying the
 * two would change what the profile draws on a non-Arabic device).
 */
class RatingFormatTest {

    @Test
    fun `one decimal is the same string the render layer used to build inline`() {
        listOf(0.0, 1.0, 7.25, 8.5, 9.04, 10.0).forEach { value ->
            assertThat(RatingFormat.oneDecimal(value))
                .isEqualTo(String.format(Locale.US, "%.1f", value))
        }
        assertThat(RatingFormat.oneDecimal(8.25)).isEqualTo("8.3")
        assertThat(RatingFormat.oneDecimal(9.0)).isEqualTo("9.0")
    }

    @Test
    fun `the profile variant keeps the device language and Western digits`() {
        listOf(0.0, 6.5, 12.25).forEach { value ->
            assertThat(RatingFormat.profileDecimal(value))
                .isEqualTo(String.format(Locale.getDefault().withWesternDigits(), "%.1f", value))
        }
        // The digits are always 0-9, whatever the device language formats with.
        assertThat(Regex("""^[0-9]+\.[0-9]$""").matches(RatingFormat.profileDecimal(6.5))).isTrue()
    }
}
