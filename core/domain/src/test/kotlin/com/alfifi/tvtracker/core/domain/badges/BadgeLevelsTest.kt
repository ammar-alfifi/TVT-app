package com.alfifi.tvtracker.core.domain.badges

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The points → level curve. The display name is a resource resolved from [ProfileLevel.id] by the
 * UI (BUG-03); the id is the stable identity this test pins.
 */
class BadgeLevelsTest {

    @Test
    fun `starts at beginner`() {
        val level = BadgeLevels.levelFor(0)

        assertThat(level.id).isEqualTo("beginner")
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
        assertThat(atThreshold.id).isEqualTo("amateur")
        assertThat(atThreshold.next).isEqualTo(75)
        assertThat(atThreshold.progress).isWithin(TOLERANCE).of(0f)

        assertThat(BadgeLevels.levelFor(60).progress).isWithin(TOLERANCE).of(66.666f)
    }

    @Test
    fun `expert band spans 75 to 150`() {
        val atThreshold = BadgeLevels.levelFor(75)
        assertThat(atThreshold.id).isEqualTo("expert")
        assertThat(atThreshold.next).isEqualTo(150)
        assertThat(atThreshold.progress).isWithin(TOLERANCE).of(0f)
    }

    @Test
    fun `pro band spans 150 to 300`() {
        val atThreshold = BadgeLevels.levelFor(150)
        assertThat(atThreshold.id).isEqualTo("pro")
        assertThat(atThreshold.next).isEqualTo(300)
        assertThat(atThreshold.progress).isWithin(TOLERANCE).of(0f)

        assertThat(BadgeLevels.levelFor(225).progress).isWithin(TOLERANCE).of(50f)
    }

    @Test
    fun `legend caps at the top`() {
        val level = BadgeLevels.levelFor(300)

        assertThat(level.id).isEqualTo("legend")
        assertThat(level.next).isNull()
        assertThat(level.progress).isWithin(TOLERANCE).of(100f)
        assertThat(BadgeLevels.levelFor(9999).id).isEqualTo("legend")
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
