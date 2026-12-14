package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Guards the stable-instance contract of [LocalPosterOverrides]: it is ONE
 * `SnapshotStateMap` mutated in place, so changing key A's override recomposes only probe A.
 *
 * With the previous plain-`Map` local, the root provided a new map on every store write and
 * EVERY reader recomposed (same harness, same probes, measured against the pre-fix code:
 * baseline 1 composition each, then deltaA=1 AND deltaB=1 for a write to A alone).
 *
 * Probe counters increment on every composition of the probe, so deltas are exact
 * recomposition counts, asserted here rather than inferred from timing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp")
class LocalPosterOverridesRecompositionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var countA = 0
    private var countB = 0
    private var countC = 0

    @Composable
    private fun ProbeA() {
        countA++
        val url = currentCustomPosterUrl("movie", 1)
        Text(text = url ?: "none-a", modifier = Modifier.testTag("probe-a"))
    }

    @Composable
    private fun ProbeB() {
        countB++
        val url = currentCustomPosterUrl("movie", 2)
        Text(text = url ?: "none-b", modifier = Modifier.testTag("probe-b"))
    }

    @Composable
    private fun ProbeC() {
        countC++
        val url = rememberPosterUrl("movie", 3, "/tmdb3.jpg")
        Text(text = url ?: "none-c", modifier = Modifier.testTag("probe-c"))
    }

    @Test
    fun `changing one override recomposes only that title's probe`() {
        // The same stable instance the root provider hands out, mutated in place per write.
        val overrides = mutableStateMapOf<String, String>()
        composeRule.setContent {
            CompositionLocalProvider(LocalPosterOverrides provides overrides) {
                Column {
                    ProbeA()
                    ProbeB()
                    ProbeC()
                }
            }
        }
        composeRule.waitForIdle()
        val baseA = countA
        val baseB = countB
        val baseC = countC
        composeRule.onNodeWithTag("probe-c")
            .assertTextEquals(TmdbImages.poster("/tmdb3.jpg") ?: "none-c")

        // Write A's override only: A recomposes once and shows it; B and C must not recompose.
        val keyA = customPosterKey("movie", 1)
        composeRule.runOnIdle { overrides[keyA] = "file:///a.jpg" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("probe-a").assertTextEquals("file:///a.jpg")
        assertEquals("A recomposes once for its own write", 1, countA - baseA)
        assertEquals("B must not recompose when only A's override changes", 0, countB - baseB)
        assertEquals("C must not recompose when only A's override changes", 0, countC - baseC)

        var markA = countA
        var markB = countB
        var markC = countC

        // Write C's override only: the rememberPosterUrl probe recomposes once, A and B stay put.
        val keyC = customPosterKey("movie", 3)
        composeRule.runOnIdle { overrides[keyC] = "file:///c.jpg" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("probe-c").assertTextEquals("file:///c.jpg")
        assertEquals("C recomposes once for its own write", 1, countC - markC)
        assertEquals("A must not recompose when only C's override changes", 0, countA - markA)
        assertEquals("B must not recompose when only C's override changes", 0, countB - markB)

        markA = countA
        markB = countB
        markC = countC

        // Remove A's override (stale-key removal at the provider): A falls back, others stay put.
        composeRule.runOnIdle { overrides.remove(keyA) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("probe-a").assertTextEquals("none-a")
        assertEquals("A recomposes once when its override is removed", 1, countA - markA)
        assertEquals("B must not recompose when A's override is removed", 0, countB - markB)
        assertEquals("C must not recompose when A's override is removed", 0, countC - markC)
    }
}
