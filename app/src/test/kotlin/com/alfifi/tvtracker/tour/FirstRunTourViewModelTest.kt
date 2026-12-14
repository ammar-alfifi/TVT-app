package com.alfifi.tvtracker.tour

import com.alfifi.tvtracker.core.common.preference.FirstRunTourSettings
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** The shell holds its first frame while the tour flag is null, so a read must always publish. */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstRunTourViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val settings = FakeFirstRunTourSettings()

    // Regression: the flag stays null until the stored read lands, then publishes the stored value.
    @Test
    fun `the stored value publishes once the read lands`() = runTest(testDispatcher) {
        settings.stored = true

        val viewModel = FirstRunTourViewModel(settings)
        assertThat(viewModel.tourSeen.value).isNull()

        runCurrent()

        assertThat(viewModel.tourSeen.value).isTrue()
    }

    // Regression: a failed DataStore read publishes false instead of holding the shell blank.
    @Test
    fun `a failing read publishes false`() = runTest(testDispatcher) {
        settings.failing = true

        val viewModel = FirstRunTourViewModel(settings)
        runCurrent()

        assertThat(viewModel.tourSeen.value).isFalse()
    }

    // Regression: a hung read hits the 2s timeout and publishes false instead of never publishing.
    @Test
    fun `a read that never answers publishes false after the timeout`() = runTest(testDispatcher) {
        settings.hangRead = true
        val viewModel = FirstRunTourViewModel(settings)
        runCurrent()
        assertThat(viewModel.tourSeen.value).isNull()

        advanceTimeBy(2_000)
        runCurrent()

        assertThat(viewModel.tourSeen.value).isFalse()
    }

    // Regression: markSeen publishes true at once and persists the flag for the next launch.
    @Test
    fun `markSeen publishes true immediately and persists`() = runTest(testDispatcher) {
        val viewModel = FirstRunTourViewModel(settings)
        runCurrent()
        assertThat(viewModel.tourSeen.value).isFalse()

        viewModel.markSeen()
        assertThat(viewModel.tourSeen.value).isTrue()

        runCurrent()
        assertThat(settings.setCalls).isEqualTo(1)
        assertThat(settings.stored).isTrue()
    }

    /** The read can be gated or broken; writes always land in [stored]. */
    private class FakeFirstRunTourSettings : FirstRunTourSettings {

        var stored = false
        var failing = false
        var hangRead = false
        var setCalls = 0
        private val readGate = CompletableDeferred<Unit>()

        override suspend fun isFirstRunTourSeen(): Boolean {
            if (failing) throw IOException("corrupt DataStore")
            if (hangRead) readGate.await()
            return stored
        }

        override suspend fun setFirstRunTourSeen() {
            setCalls++
            stored = true
        }
    }
}
