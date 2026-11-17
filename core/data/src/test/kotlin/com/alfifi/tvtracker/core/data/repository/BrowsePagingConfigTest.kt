package com.alfifi.tvtracker.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BrowsePagingConfigTest {

    @Test
    fun `initial load fetches three TMDB pages and prefetch covers a seven-column row`() {
        val config = browsePagingConfig()

        assertEquals(20, config.pageSize)
        assertEquals(60, config.initialLoadSize)
        assertEquals(8, config.prefetchDistance)
        assertFalse(config.enablePlaceholders)
    }
}
