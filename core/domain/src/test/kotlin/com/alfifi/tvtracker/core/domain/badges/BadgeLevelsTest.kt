package com.alfifi.tvtracker.core.domain.badges

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BadgeLevelsTest {

    @Test
    fun `starts at beginner`() {
        val level = BadgeLevels.levelFor(0)

        assertThat(level.name).isEqualTo("مبتدئ")
        assertThat(level.next).isEqualTo(30)
        assertThat(level.progress).isWithin(TOLERANCE).of(0f)
    }

    @Test
    fun `beginner progress is measured against the first threshold`() {
        assertThat(BadgeLevels.levelFor(15).progress).isWithin(TOLERANCE).of(50f)
        assertThat(BadgeLevels.levelFor(29).progress).isWithin(TOLERANCE).of(96.666f)
    }

    @Test
    fun `amateur band spans 30 to 75`() {
        val atThreshold = BadgeLevels.levelFor(30)
        assertThat(atThreshold.name).isEqualTo("هاوي")
        assertThat(atThreshold.next).isEqualTo(75)
        assertThat(atThreshold.progress).isWithin(TOLERANCE).of(0f)

        assertThat(BadgeLevels.levelFor(60).progress).isWithin(TOLERANCE).of(66.666f)
    }

    @Test
    fun `expert band spans 75 to 150`() {
        val atThreshold = BadgeLevels.levelFor(75)
        assertThat(atThreshold.name).isEqualTo("خبير")
        assertThat(atThreshold.next).isEqualTo(150)
        assertThat(atThreshold.progress).isWithin(TOLERANCE).of(0f)
    }

    @Test
    fun `pro band spans 150 to 300`() {
        val atThreshold = BadgeLevels.levelFor(150)
        assertThat(atThreshold.name).isEqualTo("محترف")
        assertThat(atThreshold.next).isEqualTo(300)
        assertThat(atThreshold.progress).isWithin(TOLERANCE).of(0f)

        assertThat(BadgeLevels.levelFor(225).progress).isWithin(TOLERANCE).of(50f)
    }

    @Test
    fun `legend caps at the top`() {
        val level = BadgeLevels.levelFor(300)

        assertThat(level.name).isEqualTo("أسطوري")
        assertThat(level.next).isNull()
        assertThat(level.progress).isWithin(TOLERANCE).of(100f)
        assertThat(BadgeLevels.levelFor(9999).name).isEqualTo("أسطوري")
    }

    @Test
    fun `progress never exceeds a hundred within a band`() {
        assertThat(BadgeLevels.levelFor(74).progress).isAtMost(100f)
        assertThat(BadgeLevels.levelFor(149).progress).isAtMost(100f)
        assertThat(BadgeLevels.levelFor(299).progress).isAtMost(100f)
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
