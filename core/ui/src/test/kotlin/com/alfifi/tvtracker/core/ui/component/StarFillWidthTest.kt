package com.alfifi.tvtracker.core.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarFillWidthTest {

    @Test
    fun `empty and full stars keep their whole width`() {
        assertEquals(0f, starFillWidth(0f), 1e-6f)
        assertEquals(1f, starFillWidth(1f), 1e-6f)
    }

    @Test
    fun `a half star is never moved`() {
        assertEquals(0.5f, starFillWidth(0.5f), 1e-6f)
    }

    @Test
    fun `the quarter and three-quarter steps stay legible`() {
        assertEquals(0.35f, starFillWidth(0.25f), 1e-6f)
        assertEquals(0.65f, starFillWidth(0.75f), 1e-6f)
    }

    @Test
    fun `the fill grows monotonically and mirrors around the half`() {
        val samples = listOf(0f, 0.1f, 0.25f, 0.4f, 0.5f, 0.6f, 0.75f, 0.9f, 1f)
        samples.zipWithNext().forEach { (low, high) ->
            assertTrue(low == high || starFillWidth(low) <= starFillWidth(high))
        }
        assertEquals(1f - starFillWidth(0.25f), starFillWidth(0.75f), 1e-6f)
    }
}
