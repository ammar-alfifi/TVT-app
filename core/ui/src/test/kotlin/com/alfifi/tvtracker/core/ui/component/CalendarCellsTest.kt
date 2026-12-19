package com.alfifi.tvtracker.core.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** The month grid includes the partial opening week instead of starting at the first full one. */
class CalendarCellsTest {

    @Test
    fun `december 2026 starts with its first day even when the week starts on saturday`() {
        val cells = calendarCells(YearMonth.of(2026, 12), DayOfWeek.SATURDAY)

        assertFalse(cells.take(3).any { it != null })
        assertEquals(LocalDate.of(2026, 12, 1), cells[3])
        assertEquals(
            (1..31).map { LocalDate.of(2026, 12, it) },
            cells.filterNotNull(),
        )
    }

    @Test
    fun `a month whose first is the week start needs no leading empty cells`() {
        val cells = calendarCells(YearMonth.of(2026, 11), DayOfWeek.SUNDAY)

        // November 2026 starts on Sunday, the first day of this grid.
        assertEquals(LocalDate.of(2026, 11, 1), cells.first())
        assertEquals(30, cells.count { it != null })
    }
}
