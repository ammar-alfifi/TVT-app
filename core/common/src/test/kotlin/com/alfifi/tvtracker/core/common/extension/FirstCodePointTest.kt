package com.alfifi.tvtracker.core.common.extension

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstCodePointTest {

    @Test
    fun `an emoji name returns the whole emoji, not one UTF-16 unit`() {
        val initial = "🎬 أفلام".firstCodePointOrPlaceholder()

        assertEquals("🎬", initial)
        assertEquals(1, initial.codePointCount(0, initial.length))
    }

    @Test
    fun `an ordinary name returns its first letter`() {
        assertEquals("ق", "قائمة".firstCodePointOrPlaceholder())
    }

    @Test
    fun `an empty name falls back to a question mark`() {
        assertEquals("?", "".firstCodePointOrPlaceholder())
    }
}
