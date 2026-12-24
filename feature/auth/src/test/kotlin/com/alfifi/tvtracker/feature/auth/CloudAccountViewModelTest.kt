@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.feature.auth

import com.alfifi.tvtracker.core.common.oauth.OAuthCallbackStore
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudAccountViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val accounts = FakeAccounts()
    private val backups = FakeBackups()

    @Before
    fun clearPendingOAuth() {
        OAuthCallbackStore.consume()
    }

    private fun viewModel() = CloudAccountViewModel(accounts = accounts, backups = backups)

    private fun kotlinx.coroutines.test.TestScope.tracked(): CloudAccountViewModel {
        val viewModel = viewModel()
        backgroundScope.launch(testDispatcher) { viewModel.uiState.collect { } }
        return viewModel
    }

    @Test
    fun `connect hands an authorization URL to the screen and browser failures are typed`() = runTest(testDispatcher) {
        accounts.authUrlResult = CloudResult.Success("https://accounts.google.com/auth")
        val viewModel = tracked()

        viewModel.startConnect()
        assertThat(viewModel.uiState.value.launchUrl).isEqualTo("https://accounts.google.com/auth")
        assertThat(accounts.calls).containsExactly("start")

        viewModel.onAuthorizationLaunched()
        assertThat(viewModel.uiState.value.launchUrl).isNull()

        viewModel.onBrowserUnavailable()
        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.OAUTH_UNAVAILABLE)

        accounts.authUrlResult = CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE)
        viewModel.startConnect()
        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.OAUTH_UNAVAILABLE)
    }

    @Test
    fun `an oauth callback completes the connection and reports it`() = runTest(testDispatcher) {
        accounts.completeResult = CloudResult.Success(SESSION_UNCONFIGURED)
        val viewModel = tracked()
        accounts.session.value = SESSION_UNCONFIGURED

        OAuthCallbackStore.deliver("com.alfifi.tvtracker:/oauth2redirect?code=1&state=2")
        testDispatcher.scheduler.runCurrent()

        assertThat(accounts.calls).contains("complete")
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.Connected)
        assertThat(viewModel.uiState.value.awaitingSetup).isTrue()
        assertThat(OAuthCallbackStore.callback.value).isNull()

        accounts.session.value = null
        accounts.completeResult = CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)
        OAuthCallbackStore.deliver("com.alfifi.tvtracker:/oauth2redirect?error=access_denied")
        testDispatcher.scheduler.runCurrent()
        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.OAUTH_CANCELLED)

        OAuthCallbackStore.consume()
    }

    @Test
    fun `setup validates passphrase, confirmation and display name before calling the account`() = runTest(testDispatcher) {
        accounts.session.value = SESSION_UNCONFIGURED
        val viewModel = tracked()

        viewModel.onPassphraseChange("short")
        viewModel.onConfirmPassphraseChange("short")
        viewModel.onDisplayNameChange("أمّار")
        viewModel.submitPassphrase()
        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.PASSPHRASE_TOO_SHORT)

        viewModel.onPassphraseChange("shortpass")
        viewModel.submitPassphrase()
        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.PASSPHRASE_NEEDS_DIGIT)

        viewModel.onPassphraseChange("Secret123")
        viewModel.onConfirmPassphraseChange("Secret124")
        viewModel.submitPassphrase()
        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.PASSPHRASE_MISMATCH)

        viewModel.onConfirmPassphraseChange("Secret123")
        viewModel.onDisplayNameChange("   ")
        viewModel.submitPassphrase()
        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.DISPLAY_NAME_REQUIRED)
        assertThat(accounts.calls).isEmpty()

        accounts.setupResult = CloudResult.Success(SESSION)
        viewModel.onDisplayNameChange(" أمّار ")
        viewModel.submitPassphrase()
        assertThat(accounts.calls).containsExactly("setup:Secret123:أمّار")
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.Configured)
        assertThat(viewModel.uiState.value.passphrase).isEmpty()
    }

    @Test
    fun `restoring an existing backup requires a passphrase and reports failures`() = runTest(testDispatcher) {
        accounts.session.value = SESSION_UNCONFIGURED.copy(latestFileId = "file-1")
        val viewModel = tracked()
        assertThat(viewModel.uiState.value.awaitingRestore).isTrue()

        viewModel.submitPassphrase()
        assertThat(accounts.calls).isEmpty()

        accounts.restorePassResult = CloudResult.Failure(CloudFailure.INVALID_PASSWORD)
        viewModel.onPassphraseChange("Wrong123")
        viewModel.submitPassphrase()
        assertThat(accounts.calls).containsExactly("restorePass:Wrong123")
        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.INVALID_PASSWORD)

        accounts.restorePassResult = CloudResult.Success(SESSION)
        viewModel.onPassphraseChange("Secret123")
        viewModel.submitPassphrase()
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.RestoredSession)
        assertThat(viewModel.uiState.value.passphrase).isEmpty()
    }

    @Test
    fun `connected account actions report notices and failures`() = runTest(testDispatcher) {
        accounts.session.value = SESSION
        val viewModel = tracked()

        backups.backupResult = CloudResult.Success(BackupReceipt("file-1", 10, 1L))
        viewModel.backupNow()
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.BackedUp)

        backups.restoreResult = CloudResult.Success(RestoreReceipt(3, 42, 10, 1L))
        viewModel.restore()
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.Restored(3, 42))

        backups.backupResult = CloudResult.Failure(CloudFailure.QUOTA_EXCEEDED)
        viewModel.backupNow()
        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.QUOTA_EXCEEDED)

        accounts.deleteResult = CloudResult.Success(Unit)
        viewModel.deleteDriveBackups()
        assertThat(accounts.calls).contains("delete")
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.Deleted)

        viewModel.logout()
        assertThat(accounts.loggedOut).isTrue()
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.SignedOut)
    }

    @Test
    fun `a throwing repository never strands busy`() = runTest(testDispatcher) {
        accounts.session.value = SESSION
        accounts.deleteResult = null
        val viewModel = tracked()

        viewModel.deleteDriveBackups()

        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.SERVER)
        assertThat(viewModel.uiState.value.busy).isFalse()
    }

    private class FakeAccounts : CloudAccountRepository {
        override val session = MutableStateFlow<CloudSession?>(null)
        val calls = mutableListOf<String>()
        var loggedOut = false
        var authUrlResult: CloudResult<String> = CloudResult.Success("https://accounts.google.com/auth")
        var completeResult: CloudResult<CloudSession> = CloudResult.Success(SESSION_UNCONFIGURED)
        var setupResult: CloudResult<CloudSession> = CloudResult.Success(SESSION)
        var restorePassResult: CloudResult<CloudSession> = CloudResult.Success(SESSION)
        var deleteResult: CloudResult<Unit>? = CloudResult.Success(Unit)

        override suspend fun startGoogleAuthorization(): CloudResult<String> {
            calls += "start"
            return authUrlResult
        }

        override suspend fun completeGoogleAuthorization(callbackUri: String): CloudResult<CloudSession> {
            calls += "complete"
            return completeResult
        }

        override suspend fun setupPassphrase(passphrase: String, displayName: String): CloudResult<CloudSession> {
            calls += "setup:$passphrase:$displayName"
            return setupResult
        }

        override suspend fun restoreWithPassphrase(passphrase: String): CloudResult<CloudSession> {
            calls += "restorePass:$passphrase"
            return restorePassResult
        }

        override suspend fun logout() {
            loggedOut = true
        }

        override suspend fun deleteDriveBackups(): CloudResult<Unit> {
            calls += "delete"
            return deleteResult ?: error("boom")
        }

        override suspend fun updateProfileImage(imageUrl: String?) = Unit
    }

    private class FakeBackups : CloudBackupRepository {
        override val lastBackupAt = MutableStateFlow<Long?>(null)
        var backupResult: CloudResult<BackupReceipt> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        var restoreResult: CloudResult<RestoreReceipt> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun backupNow(): CloudResult<BackupReceipt> = backupResult
        override suspend fun restore(): CloudResult<RestoreReceipt> = restoreResult
        override suspend fun publishProfileShare(scope: ProfileShareScope, rotate: Boolean): CloudResult<String> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        override suspend fun publishListShare(listName: String, listId: String?, rotate: Boolean): CloudResult<String> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        override suspend fun revokeListShare(listName: String, listId: String?): CloudResult<Unit> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        override suspend fun fetchPublicDocument(fileId: String, token: String): CloudResult<PublicProfileDocument> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
    }

    private companion object {
        val SESSION_UNCONFIGURED = CloudSession(
            accountLabel = "ammar@example.com",
            accountBinding = "binding-1",
            encryptionKey = "",
            refreshToken = "refresh-1",
        )
        val SESSION = SESSION_UNCONFIGURED.copy(
            encryptionKey = "key",
            keySalt = "salt",
            iterations = 1_000,
            backupId = "backup-1",
        )
    }
}
