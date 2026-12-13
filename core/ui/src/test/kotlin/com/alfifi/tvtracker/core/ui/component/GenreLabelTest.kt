package com.alfifi.tvtracker.core.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The name path (`genreLabel(name)`) is what imported rows without ids fall back to, so every
 * source name must resolve to an id that has a localized label — a name that maps nowhere
 * silently renders the payload's own wording instead of the app's language.
 */
class GenreLabelTest {

    @Test
    fun `every source name resolves to an id with a label`() {
        val unlabelled = GENRE_SOURCE_IDS.values.toSet() - GENRE_LABELS.keys
        assertTrue("ids without labels: $unlabelled", unlabelled.isEmpty())
    }

    @Test
    fun `series genres resolve from both source languages`() {
        assertEquals(10759, GENRE_SOURCE_IDS["Action & Adventure"])
        assertEquals(10765, GENRE_SOURCE_IDS["Sci-Fi & Fantasy"])
        assertEquals(10767, GENRE_SOURCE_IDS["برامج حوارية"])
        assertEquals(10768, GENRE_SOURCE_IDS["War & Politics"])
    }

    @Test
    fun `movie genres still resolve`() {
        assertEquals(28, GENRE_SOURCE_IDS["أكشن"])
        assertEquals(18, GENRE_SOURCE_IDS["Drama"])
        assertEquals(10751, GENRE_SOURCE_IDS["عائلي"])
    }
}
