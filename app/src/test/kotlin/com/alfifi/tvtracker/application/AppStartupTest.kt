package com.alfifi.tvtracker.application

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** BUG-04: the startup gate the UI waits on instead of a main-thread preferences read. */
class AppStartupTest {

    @Test
    fun `the gate starts closed`() {
        assertThat(AppStartup().ready.value).isFalse()
    }

    @Test
    fun `marking ready opens the gate`() {
        val startup = AppStartup()

        startup.markReady()

        assertThat(startup.ready.value).isTrue()
    }

    @Test
    fun `marking ready twice is harmless`() {
        val startup = AppStartup()

        startup.markReady()
        startup.markReady()

        assertThat(startup.ready.value).isTrue()
    }

    @Test
    fun `the startup snapshot is published before the gate opens`() {
        val startup = AppStartup()
        val stored = AppPreferences(languageTag = "ar", spoilerProtection = true)

        startup.markReady(stored)

        assertThat(startup.ready.value).isTrue()
        assertThat(startup.preferences.value).isEqualTo(stored)
    }

    @Test
    fun `a preference read that never returns still opens the gate`() = runTest {
        // The gate is the only thing between process start and the first frame: a hung DataStore
        // read used to mean a blank screen forever. The deadline is the floor.
        val applied: Unit? = withStartupTimeout { awaitCancellation() }

        assertThat(applied).isNull()
    }

    @Test
    fun `a preference read inside the deadline is applied`() = runTest {
        val applied = withStartupTimeout { "applied" }

        assertThat(applied).isEqualTo("applied")
    }
}
