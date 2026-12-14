package com.alfifi.tvtracker.core.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Smoke tests proving real `core:ui` composables render under Robolectric on the plain JVM
 * unit-test task (`:core:ui:testDebugUnitTest`) — no emulator, device or androidTest source set.
 *
 * Native graphics mode is required for Compose rendering; SDK 35 stays below the app's
 * `targetSdk` and inside the range Robolectric 4.16 shadows.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp")
class ComposeSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `tvStatCard displays its value and label`() {
        composeRule.setContent {
            TvStatCard(
                icon = Icons.Filled.Star,
                value = 42,
                label = "Ratings",
            )
        }

        composeRule.onNodeWithText("42").assertIsDisplayed()
        composeRule.onNodeWithText("Ratings").assertIsDisplayed()
    }

    @Test
    fun `ratingStars exposes the caller's content description`() {
        composeRule.setContent {
            RatingStars(
                rating = 8.0,
                onSelect = {},
                showClear = false,
                clearContentDescription = "Clear rating",
                contentDescription = "Your rating",
            )
        }

        composeRule.onNodeWithContentDescription("Your rating").assertIsDisplayed()
    }
}
