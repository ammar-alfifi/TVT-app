package com.alfifi.tvtracker.core.ui.component

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 6 accessibility (groups O-R): merged card semantics, adjustable rating stars,
 * >=48dp touch targets and reduced-motion shimmer. Ripple clipping itself is not
 * observable through the semantics tree, so it is documented in the card sources
 * instead of asserted here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp")
class AccessibilityPhase6Test {

    @get:Rule
    val composeRule = createComposeRule()

    // -- O: card semantics -----------------------------------------------------

    @Test
    fun `tvMediaPosterCard merges poster title and year into one clickable node`() {
        var longClicked = false
        composeRule.setContent {
            TvMediaPosterCard(
                media = MediaSummary(
                    mediaId = 1,
                    mediaType = "movie",
                    title = "Test Title",
                    originalTitle = null,
                    posterPath = null,
                    backdropPath = null,
                    overview = null,
                    releaseDate = "2026-07-31",
                ),
                onClick = {},
                onLongClick = { longClicked = true },
            )
        }

        // Exactly one unmerged text node carries the title (the poster art is cleared, so the
        // placeholder/poster title does not repeat it).
        // In the unmerged tree the poster's placeholder title is still structurally present but
        // sits under a ClearAndSetSemantics node, so it is excluded from the merged TalkBack
        // tree: exactly one uncleared text node carries the title.
        val unmergedTitleNodes = countUnclearedTexts(
            composeRule.onRoot(useUnmergedTree = true).fetchSemanticsNode(),
            "Test Title",
        )
        assertEquals(1, unmergedTitleNodes)

        val merged = composeRule.onNode(hasClickAction()).fetchSemanticsNode()
        val texts = merged.config[SemanticsProperties.Text].map { it.text }
        assertTrue("merged texts: $texts", texts.contains("Test Title"))
        assertTrue("merged texts: $texts", texts.contains("2026"))

        val longClick = merged.config[SemanticsActions.OnLongClick]
        assertEquals(
            appContext().getString(R.string.card_long_press_actions),
            longClick.label,
        )
        composeRule.onNode(hasClickAction()).performSemanticsAction(SemanticsActions.OnLongClick)
        assertTrue(longClicked)
    }

    @Test
    fun `tvLibraryCard merges title and rating badge into one clickable node`() {
        composeRule.setContent {
            TvLibraryCard(
                entry = LibraryEntry(
                    mediaId = 1,
                    mediaType = "movie",
                    title = "Library Title",
                    posterPath = null,
                    backdropPath = null,
                    userRating = 4.5,
                    review = null,
                    isLiked = true,
                    isInWatchlist = false,
                    isWatched = true,
                    watchedAt = 0L,
                    updatedAt = 0L,
                ),
                onClick = {},
            )
        }

        val merged = composeRule.onNode(hasClickAction()).fetchSemanticsNode()
        val texts = merged.config[SemanticsProperties.Text].map { it.text }
        assertTrue("merged texts: $texts", texts.contains("Library Title"))
        val descriptions = merged.config[SemanticsProperties.ContentDescription]
        val expectedRating = appContext().getString(R.string.card_rating_desc, "4.5")
        assertTrue("merged descriptions: $descriptions", descriptions.contains(expectedRating))
        // The badge description lives on the merged clickable node, not on a separate stop.
        composeRule.onNodeWithContentDescription(expectedRating).assertIsDisplayed()
    }

    @Test
    fun `likeToggle exposes localized liked state through the sheet`() {
        composeRule.setContent {
            RatingFeedbackSheet(
                initialRating = 4.0,
                initialLiked = true,
                initialReview = null,
                stateKey = "like-test",
                onDismiss = {},
                onSave = { _, _, _ -> },
            )
        }

        val toggleDesc = appContext().getString(R.string.rating_sheet_like_toggle)
        val node = composeRule.onNodeWithContentDescription(toggleDesc).fetchSemanticsNode()
        assertEquals(
            appContext().getString(R.string.rating_sheet_like_state_on),
            node.config[SemanticsProperties.StateDescription],
        )
        assertEquals(true, node.config[SemanticsProperties.Selected])
    }

    // Regression: the sheet must not re-add custom increase/decrease actions on top of
    // RatingStars' native range semantics — adjustment there goes through SetProgress only
    // (the custom actions duplicated the TalkBack range path and drifted from its grid).
    @Test
    fun `sheet stars adjust via SetProgress with no custom actions`() {
        composeRule.setContent {
            RatingFeedbackSheet(
                initialRating = 4.0,
                initialLiked = false,
                initialReview = null,
                stateKey = "stars-test",
                onDismiss = {},
                onSave = { _, _, _ -> },
            )
        }
        val valueAtFour = appContext().getString(R.string.rating_sheet_value, "4.0")
        // Stars and the sheet's slider share the value description; the stars node is the
        // one whose range has 100 steps (the slider's is 99 by its own steps computation).
        val all = composeRule.onAllNodesWithContentDescription(valueAtFour).fetchSemanticsNodes()
        val starsIndex = all.indexOfFirst { semanticsNode ->
            semanticsNode.config[SemanticsProperties.ProgressBarRangeInfo].steps == 100
        }
        assertTrue("stars node among $all", starsIndex >= 0)
        val node = composeRule.onAllNodesWithContentDescription(valueAtFour)[starsIndex]
        node.assertIsDisplayed()
        val config = node.fetchSemanticsNode().config
        val info = config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(4.0f, info.current)
        assertEquals(0f..10f, info.range)
        // The sheet's old custom increase/decrease actions are gone from the stars node
        // (the stepper buttons keep the same strings as plain content descriptions).
        val customActions = try {
            config[SemanticsActions.CustomActions]
        } catch (_: Exception) {
            null
        }
        assertEquals(null, customActions)

        node.performSemanticsAction(SemanticsActions.SetProgress) { action -> action(4.1f) }

        val valueAtFourPointOne = appContext().getString(R.string.rating_sheet_value, "4.1")
        assertTrue(
            composeRule.onAllNodesWithContentDescription(valueAtFourPointOne)
                .fetchSemanticsNodes().isNotEmpty(),
        )
    }

    // -- P: RatingStars adjustable ---------------------------------------------

    @Test
    fun `ratingStars adjustable increases by one tenth step`() {
        var captured: Double? = null
        composeRule.setContent {
            RatingStars(
                rating = 4.0,
                onSelect = { captured = it },
                showClear = false,
                contentDescription = "Your rating",
            )
        }

        val node = composeRule.onNodeWithContentDescription("Your rating")
        node.assertIsDisplayed()
        // TalkBack's increment on a range node arrives as ACTION_SET_PROGRESS, exposed here as
        // SemanticsActions.SetProgress with the absolute target value (this Compose version has
        // no SemanticsActions.Increase). One 0.1 step up from 4.0 is 4.1.
        node.performSemanticsAction(SemanticsActions.SetProgress) { action -> action(4.1f) }
        assertEquals(4.1, captured)

        val info = node.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(4.0f, info.current)
        assertEquals(0f..10f, info.range)
    }

    @Test
    fun `ratingStars adjustable setProgress below zero clamps to zero`() {
        var captured: Double? = null
        composeRule.setContent {
            RatingStars(
                rating = 0.0,
                onSelect = { captured = it },
                showClear = false,
                contentDescription = "Zero rating",
            )
        }

        composeRule.onNodeWithContentDescription("Zero rating")
            .performSemanticsAction(SemanticsActions.SetProgress) { action -> action(-0.5f) }
        // The scale normalize clamps to the floor: 0.0, never negative and never the null clear.
        assertEquals(0.0, captured)
    }

    @Test
    fun `ratingStars adjustable is disabled when rating stars are disabled`() {
        composeRule.setContent {
            RatingStars(
                rating = 4.0,
                onSelect = {},
                enabled = false,
                showClear = false,
                contentDescription = "Disabled rating",
            )
        }

        composeRule.onNodeWithContentDescription("Disabled rating").assertIsNotEnabled()
    }

    // -- Q: touch targets -------------------------------------------------------

    @Test
    fun `tvSegmentedControl segment is at least 48dp high`() {
        composeRule.setContent {
            TvSegmentedControl(
                labels = listOf("أفلام", "مسلسلات"),
                selectedIndex = 0,
                onSelect = {},
            )
        }

        composeRule.onNodeWithText("أفلام").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `ratingStars clear button is at least 48dp even with small stars`() {
        composeRule.setContent {
            RatingStars(
                rating = 5.0,
                onSelect = {},
                starSize = 24.dp,
                showClear = true,
                clearContentDescription = "مسح التقييم",
            )
        }

        composeRule.onNodeWithContentDescription("مسح التقييم")
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
    }

    // -- R: reduced motion -------------------------------------------------------

    @Test
    fun `shimmer sweep is frozen when motion scale is zero`() {
        // The brief's LocalMotionDurationScale does not exist in the resolved Compose BOM; the
        // successor MotionDurationScale element is backed by the system animator duration
        // scale, so the test drives that setting (read when the window recomposer is created).
        Settings.Global.putFloat(
            appContext().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        val samples = mutableListOf<Float>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val sweep = rememberShimmerSweepState().value
            SideEffect { samples.add(sweep) }
        }

        repeat(5) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue("samples: $samples", samples.isNotEmpty())
        assertTrue("samples: $samples", samples.all { it == samples.first() })
    }

    @Test
    fun `shimmer sweep advances when motion scale is one`() {
        Settings.Global.putFloat(
            appContext().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        val samples = mutableListOf<Float>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val sweep = rememberShimmerSweepState().value
            SideEffect { samples.add(sweep) }
        }

        repeat(5) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue("samples: $samples", samples.distinct().size > 1)
    }

    @Test
    fun `a running shimmer does not recompose its container every frame`() {
        Settings.Global.putFloat(
            appContext().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        var recompositions = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val sweep = rememberShimmerSweepState()
            SideEffect { recompositions++ }
            ShimmerBox(progress = sweep, modifier = Modifier.size(120.dp))
        }
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        val baseline = recompositions
        repeat(10) { composeRule.mainClock.advanceTimeByFrame() }
        assertEquals(baseline, recompositions)
    }

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    private fun countUnclearedTexts(
        node: androidx.compose.ui.semantics.SemanticsNode,
        target: String,
    ): Int {
        if (node.config.isClearingSemantics) return 0
        val own = if (node.config.contains(SemanticsProperties.Text)) {
            node.config[SemanticsProperties.Text].count { it.text == target }
        } else {
            0
        }
        return own + node.children.sumOf { countUnclearedTexts(it, target) }
    }
}
