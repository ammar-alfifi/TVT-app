package com.alfifi.tvtracker.feature.details.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The rich IMDb chip renders the vote count with US thousands separators (MODIFICATIONS §1). */
class ImdbChipFormattingTest {

    @Test
    fun `vote counts use US thousands separators`() {
        assertThat(formatVoteCount(509_822)).isEqualTo("509,822")
        assertThat(formatVoteCount(1_234_567)).isEqualTo("1,234,567")
        assertThat(formatVoteCount(42)).isEqualTo("42")
    }
}
