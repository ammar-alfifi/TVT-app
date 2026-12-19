package com.alfifi.tvtracker.feature.auth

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
import org.junit.Rule
import org.junit.Test

/**
 * The form's local contract: what the user types is validated before any request, and every
 * repository answer lands as a typed state the screen can phrase without inspecting a message.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CloudAccountViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val accounts = FakeAccounts()
    private val backups = FakeBackups()

    private fun viewModel() = CloudAccountViewModel(accounts = accounts, backups = backups)

    /**
     * `stateIn(WhileSubscribed)` only emits once something collects, which is exactly what a real
     * screen does through `collectAsStateWithLifecycle`; the test has to play that role.
     */
    private fun kotlinx.coroutines.test.TestScope.tracked(): CloudAccountViewModel {
        val viewModel = viewModel()
        backgroundScope.launch(testDispatcher) { viewModel.uiState.collect { } }
        return viewModel
    }

    @Test
    fun `a blank username is refused without a call`() = runTest(testDispatcher) {
        val viewModel = tracked()

        viewModel.submit()

        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.USERNAME_REQUIRED)
        assertThat(accounts.calls).isEmpty()
    }

    @Test
    fun `the web password rules are enforced locally`() = runTest(testDispatcher) {
        val viewModel = tracked()

        viewModel.onUsernameChange("ammar")
        viewModel.onPasswordChange("short")
        viewModel.submit()
        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.PASSWORD_TOO_SHORT)

        viewModel.onPasswordChange("shortpass")
        viewModel.submit()
        assertThat(viewModel.uiState.value.validation).isEqualTo(CloudValidation.PASSWORD_NEEDS_DIGIT)
        assertThat(accounts.calls).isEmpty()
    }

    @Test
    fun `a successful registration reports the notice and clears the password`() = runTest(testDispatcher) {
        accounts.registerResult = CloudResult.Success(SESSION)
        val viewModel = tracked()
        viewModel.onModeChange(CloudFormMode.REGISTER)

        viewModel.onUsernameChange("ammar")
        viewModel.onPasswordChange("Secret123")
        viewModel.submit()

        assertThat(accounts.calls).containsExactly("register:ammar")
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.Registered)
        assertThat(viewModel.uiState.value.password).isEmpty()
        assertThat(viewModel.uiState.value.busy).isFalse()
    }

    @Test
    fun `a taken username surfaces the typed failure`() = runTest(testDispatcher) {
        accounts.registerResult = CloudResult.Failure(CloudFailure.USERNAME_TAKEN)
        val viewModel = tracked()
        viewModel.onModeChange(CloudFormMode.REGISTER)

        viewModel.onUsernameChange("ammar")
        viewModel.onPasswordChange("Secret123")
        viewModel.submit()

        assertThat(viewModel.uiState.value.error).isEqualTo(CloudFailure.USERNAME_TAKEN)
        assertThat(viewModel.uiState.value.password).isEqualTo("Secret123")
    }

    @Test
    fun `signing in passes the optional sync code`() = runTest(testDispatcher) {
        accounts.loginResult = CloudResult.Success(SESSION)
        val viewModel = tracked()

        viewModel.onModeChange(CloudFormMode.SIGN_IN)
        viewModel.onUsernameChange(" ammar ")
        viewModel.onPasswordChange("Secret123")
        viewModel.onSyncCodeChange("17a5")
        viewModel.submit()

        assertThat(accounts.calls).containsExactly("login:ammar:175")
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.SignedIn)
    }

    @Test
    fun `restore reports how much came back`() = runTest(testDispatcher) {
        backups.restoreResult = CloudResult.Success(
            RestoreReceipt(lists = 3, items = 42, titles = 10, restoredAt = 1L),
        )
        val viewModel = tracked()

        viewModel.restore()

        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.Restored(lists = 3, items = 42))
    }

    @Test
    fun `backup and logout report their notices`() = runTest(testDispatcher) {
        backups.backupResult = CloudResult.Success(BackupReceipt(1L, 10, 1L))
        val viewModel = tracked()

        viewModel.backupNow()
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.BackedUp)

        viewModel.logout()
        assertThat(accounts.loggedOut).isTrue()
        assertThat(viewModel.uiState.value.notice).isEqualTo(CloudNotice.SignedOut)
    }

    private class FakeAccounts : CloudAccountRepository {

        override val session = MutableStateFlow<CloudSession?>(null)
        val calls = mutableListOf<String>()
        var loggedOut = false
        var registerResult: CloudResult<CloudSession> = CloudResult.Success(SESSION)
        var loginResult: CloudResult<CloudSession> = CloudResult.Success(SESSION)

        override suspend fun register(username: String, password: String): CloudResult<CloudSession> {
            calls += "register:$username"
            return registerResult
        }

        override suspend fun login(
            username: String,
            password: String,
            syncCode: Long?,
        ): CloudResult<CloudSession> {
            calls += "login:$username:$syncCode"
            return loginResult
        }

        override suspend fun updateProfileImage(imageUrl: String?) = Unit

        override suspend fun logout() {
            loggedOut = true
        }

        override suspend fun recoverSyncCode(username: String): CloudResult<Long> =
            CloudResult.Failure(CloudFailure.NOT_FOUND)

        override suspend fun isUsernameTaken(username: String): CloudResult<Boolean> =
            CloudResult.Success(false)
    }

    private class FakeBackups : CloudBackupRepository {

        override val lastBackupAt = MutableStateFlow<Long?>(null)
        var backupResult: CloudResult<BackupReceipt> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        var restoreResult: CloudResult<RestoreReceipt> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun backupNow(): CloudResult<BackupReceipt> = backupResult

        override suspend fun restore(): CloudResult<RestoreReceipt> = restoreResult

        override suspend fun publishProfileShare(
            scope: ProfileShareScope,
            rotate: Boolean,
        ): CloudResult<String> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun publishListShare(
            listName: String,
            listId: String?,
            rotate: Boolean,
        ): CloudResult<String> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun revokeListShare(
            listName: String,
            listId: String?,
        ): CloudResult<Unit> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

        override suspend fun fetchPublicDocument(
            username: String,
            token: String,
        ): CloudResult<PublicProfileDocument> =
            CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
    }

    private companion object {
        val SESSION = CloudSession(username = "ammar", encryptionKey = "hash", syncCode = 175L)
    }
}
