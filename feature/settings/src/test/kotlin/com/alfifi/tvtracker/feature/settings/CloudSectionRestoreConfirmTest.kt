package com.alfifi.tvtracker.feature.settings

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.alfifi.tvtracker.core.domain.model.CloudSession
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Restore from Settings must ask first: the tap only opens the confirmation dialog, and the
 * restore action runs exactly once when the dialog is confirmed (never on cancel/dismiss).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp")
class CloudSectionRestoreConfirmTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val restoreLabel: String
        get() = context.getString(R.string.settings_restore)

    private val confirmTitleLabel: String
        get() = context.getString(R.string.settings_restore_confirm_title)

    private val cancelLabel: String
        get() = context.getString(R.string.settings_cancel)

    private val confirmWarningLabel: String
        get() = context.getString(R.string.settings_restore_confirm_body)

    private class RecordingActions {
        var restoreCalls = 0
        var backupCalls = 0

        val actions = SettingsActions(
            onBack = {},
            onOpenNotifications = {},
            onOpenCloudAccount = {},
            onOpenTour = {},
            onOpenThemePicker = {},
            onAppLanguage = {},
            onTitleLanguage = {},
            onPosterLanguage = {},
            onEpisodeRatingPrompt = {},
            onSpoilerProtection = {},
            onBackup = { backupCalls++ },
            onRestore = { restoreCalls++ },
            onSignOut = {},
            onDeleteDriveBackups = {},
            onExport = {},
            onImport = {},
            onDismissMessage = {},
        )
    }

    private fun setCloudSection(recording: RecordingActions) {
        composeRule.setContent {
            CloudSection(
                state = SettingsUiState(
                    session = CloudSession(
                        accountLabel = "tester@example.com",
                        accountBinding = "binding-tester",
                        displayName = "tester",
                        encryptionKey = "key",
                        keySalt = "salt",
                        iterations = 1_000,
                        backupId = "backup-1",
                        refreshToken = "refresh-1",
                    ),
                    busy = false,
                ),
                actions = recording.actions,
            )
        }
    }

    @Test
    fun `tap restore opens confirmation without calling restore`() {
        val recording = RecordingActions()
        setCloudSection(recording)

        composeRule.onNodeWithText(restoreLabel).performClick()

        composeRule.onNodeWithText(confirmTitleLabel).assertIsDisplayed()
        assertEquals(0, recording.restoreCalls)
    }

    @Test
    fun `confirming the dialog calls restore exactly once`() {
        val recording = RecordingActions()
        setCloudSection(recording)

        composeRule.onNodeWithText(restoreLabel).performClick()
        composeRule.onNodeWithText(confirmTitleLabel).assertIsDisplayed()
        // The section button and the dialog confirm share the restore label; the dialog is last.
        composeRule.onAllNodesWithText(restoreLabel).onLast().performClick()

        assertEquals(1, recording.restoreCalls)
        composeRule.onNodeWithText(confirmTitleLabel).assertDoesNotExist()
    }

    @Test
    fun `cancelling the dialog never calls restore`() {
        val recording = RecordingActions()
        setCloudSection(recording)

        composeRule.onNodeWithText(restoreLabel).performClick()
        composeRule.onNodeWithText(confirmTitleLabel).assertIsDisplayed()
        composeRule.onNodeWithText(cancelLabel).performClick()

        assertEquals(0, recording.restoreCalls)
        composeRule.onNodeWithText(confirmTitleLabel).assertDoesNotExist()
    }

    // Regression (Phase 7a omission): if a refactor drops the warning text but keeps the
    // dialog, the other tests still pass — pin the warning body itself inside the dialog.
    @Test
    fun `confirmation dialog shows the local-changes warning text`() {
        val recording = RecordingActions()
        setCloudSection(recording)

        composeRule.onNodeWithText(restoreLabel).performClick()

        composeRule.onNodeWithText(confirmTitleLabel).assertIsDisplayed()
        composeRule.onNodeWithText(confirmWarningLabel, substring = true).assertIsDisplayed()
        assertEquals(0, recording.restoreCalls)
    }

    @Test
    fun `confirmed restore matches the previous single onRestore invocation`() {
        val recording = RecordingActions()
        setCloudSection(recording)

        composeRule.onNodeWithText(restoreLabel).performClick()
        composeRule.onAllNodesWithText(restoreLabel).onLast().performClick()

        // Same single invocation the button used to make immediately, and no other action fired.
        assertEquals(1, recording.restoreCalls)
        assertEquals(0, recording.backupCalls)
        composeRule.onNodeWithText(confirmTitleLabel).assertDoesNotExist()
    }
}
