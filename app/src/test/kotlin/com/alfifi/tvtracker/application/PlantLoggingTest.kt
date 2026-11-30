package com.alfifi.tvtracker.application

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import timber.log.Timber

/**
 * BUG-08: the app planted `Timber.DebugTree()` unconditionally, so release builds wrote the app's
 * failure messages (URLs, account names) to logcat.
 *
 * Timber is a process-wide forest, so every case starts from an empty one and the test uproots it.
 */
class PlantLoggingTest {

    @After
    fun restoreForest() {
        Timber.uprootAll()
    }

    @Test
    fun `a release build plants no tree`() {
        plantLogging(debug = false)

        assertThat(Timber.treeCount).isEqualTo(0)
    }

    @Test
    fun `a debug build plants the debug tree`() {
        plantLogging(debug = true)

        assertThat(Timber.treeCount).isEqualTo(1)
    }
}
