package com.alfifi.tvtracker.core.domain.extension

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReorderTest {

    @Test
    fun `moves an element down`() {
        assertThat(listOf(1, 2, 3).moved(from = 0, to = 2)).containsExactly(2, 3, 1).inOrder()
    }

    @Test
    fun `moves an element up`() {
        assertThat(listOf(1, 2, 3).moved(from = 2, to = 0)).containsExactly(3, 1, 2).inOrder()
    }

    @Test
    fun `keeps the list when the source index is out of range`() {
        assertThat(listOf(1, 2, 3).moved(from = 9, to = 0)).containsExactly(1, 2, 3).inOrder()
    }

    @Test
    fun `clamps a drop that overshoots the end`() {
        assertThat(listOf(1, 2, 3).moved(from = 0, to = 99)).containsExactly(2, 3, 1).inOrder()
    }

    @Test
    fun `clamps a drop that overshoots the start`() {
        assertThat(listOf(1, 2, 3).moved(from = 2, to = -5)).containsExactly(3, 1, 2).inOrder()
    }

    @Test
    fun `is a no-op when the target equals the source`() {
        assertThat(listOf(1, 2, 3).moved(from = 1, to = 1)).containsExactly(1, 2, 3).inOrder()
    }

    @Test
    fun `returns a new list without mutating the source`() {
        val source = listOf(1, 2, 3)

        val moved = source.moved(from = 0, to = 1)

        assertThat(source).containsExactly(1, 2, 3).inOrder()
        assertThat(moved).containsExactly(2, 1, 3).inOrder()
    }

    @Test
    fun `handles a single element list`() {
        assertThat(listOf(1).moved(from = 0, to = 5)).containsExactly(1).inOrder()
    }
}
