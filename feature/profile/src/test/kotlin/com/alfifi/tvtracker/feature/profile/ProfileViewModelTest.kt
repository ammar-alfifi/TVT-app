package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val profiles = FakeProfileRepository()
    private val accounts = FakeCloudAccountRepository()
    private val backups = FakeCloudBackupRepository()

    private fun viewModel() = ProfileViewModel(profiles = profiles, accounts = accounts, backups = backups)

    @Test
    fun `loads the header, counters, badges and dashboard`() = runTest(testDispatcher) {
        profiles.profile.value = UserProfile(imageUrl = "https://i")
        profiles.stats.value = ProfileStats(watched = 5, rated = 3, badges = 2)
        profiles.badges.value = listOf(unlockedBadge("watch_first_movie"))
        profiles.dashboard.value = ProfileDashboard(watchMinutes = 150)

        val state = viewModel().uiState.value

        assertThat(state.profile.imageUrl).isEqualTo("https://i")
        assertThat(state.displayName).isEqualTo("زائر")
        assertThat(state.stats.watched).isEqualTo(5)
        assertThat(state.unlockedIds).containsExactly("watch_first_movie")
        assertThat(state.dashboard.watchHours).isEqualTo(2.5)
        assertThat(state.dashboardLoaded).isTrue()
    }

    @Test
    fun `the display name follows the cloud session`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.displayName).isEqualTo("زائر")

        accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)

        assertThat(viewModel.uiState.value.displayName).isEqualTo("أمّار")
    }

    @Test
    fun `the cloud avatar source follows the session`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        accounts.session.value = CloudSession(
            username = "أمّار",
            encryptionKey = "hash",
            syncCode = 1L,
            profileImage = "data:image/png;base64,AA",
        )

        assertThat(viewModel.uiState.value.cloudProfileImage).isEqualTo("data:image/png;base64,AA")
    }

    @Test
    fun `points and level derive from the unlocked badges`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_first_movie"),
            unlockedBadge("cloud_sync"),
        )

        val state = viewModel().uiState.value

        assertThat(state.points).isEqualTo(60)
        assertThat(state.level.id).isEqualTo("amateur")
    }

    @Test
    fun `duplicate and unknown unlocks score and count once`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_first_movie"),
            unlockedBadge("watch_first_movie"),
            unlockedBadge("badge_from_a_newer_catalog"),
            unlockedBadge("cloud_sync"),
        )

        val state = viewModel().uiState.value

        assertThat(state.points).isEqualTo(60)
        assertThat(state.level.id).isEqualTo("amateur")
        assertThat(state.unlockedCount).isEqualTo(2)
        assertThat(state.unlockedIds).containsExactly("watch_first_movie", "cloud_sync")
    }

    @Test
    fun `recent badges are newest first and capped`() = runTest(testDispatcher) {
        profiles.badges.value = listOf(
            unlockedBadge("watch_first_movie", unlockedAt = 10L),
            unlockedBadge("cloud_sync", unlockedAt = 40L),
            unlockedBadge("first_rating", unlockedAt = 30L),
            unlockedBadge("rating_25", unlockedAt = 20L),
            unlockedBadge("first_list", unlockedAt = 50L),
        )

        val recent = viewModel().uiState.value.recentBadges

        assertThat(recent.map { it.badgeId })
            .containsExactly("first_list", "cloud_sync", "first_rating", "rating_25").inOrder()
    }

    @Test
    fun `saving the profile delegates locally and to the cloud avatar slot`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.onSaveProfile(imageUrl = "file:///avatar.jpg", cloudImage = "data:image/jpeg;base64,AA")

        assertThat(profiles.saved).containsExactly("file:///avatar.jpg")
        assertThat(accounts.savedImages).containsExactly("data:image/jpeg;base64,AA")
        assertThat(backups.calls).isEqualTo(0)
        assertThat(viewModel.uiState.value.profileSaveCompleted).isEqualTo(1)
    }

    @Test
    fun `a second save tap while the first is running is ignored`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        profiles.saveGate = gate
        val viewModel = viewModel()

        viewModel.onSaveProfile(imageUrl = "https://first")
        viewModel.onSaveProfile(imageUrl = "https://second")
        gate.complete(Unit)

        assertThat(profiles.saved).containsExactly("https://first")
        assertThat(accounts.savedImages).containsExactly("https://first")
        assertThat(viewModel.uiState.value.profileSaveCompleted).isEqualTo(1)
    }

    @Test
    fun `a signed-in save uploads the updated avatar immediately`() = runTest(testDispatcher) {
        accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
        val viewModel = viewModel()

        viewModel.onSaveProfile(imageUrl = "https://i")

        assertThat(accounts.savedImages).containsExactly("https://i")
        assertThat(backups.calls).isEqualTo(1)
        assertThat(viewModel.uiState.value.profileCloudSyncFailed).isFalse()
    }

    @Test
    fun `a cloud upload failure leaves the local save successful and visible`() = runTest(testDispatcher) {
        accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
        backups.result = CloudResult.Failure(CloudFailure.NETWORK)
        val viewModel = viewModel()

        viewModel.onSaveProfile(imageUrl = "https://i")

        assertThat(profiles.saved).containsExactly("https://i")
        assertThat(viewModel.uiState.value.profileSaveFailed).isFalse()
        assertThat(viewModel.uiState.value.profileCloudSyncFailed).isTrue()
        assertThat(viewModel.uiState.value.profileSaveCompleted).isEqualTo(1)
    }

    @Test
    fun `a local save failure does not overwrite the cloud avatar`() = runTest(testDispatcher) {
        accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
        profiles.saveFailure = IllegalStateException("disk full")
        val viewModel = viewModel()

        viewModel.onSaveProfile(imageUrl = "https://i")

        assertThat(accounts.savedImages).isEmpty()
        assertThat(backups.calls).isEqualTo(0)
        assertThat(viewModel.uiState.value.profileSaveFailed).isTrue()
        assertThat(viewModel.uiState.value.profileSaveCompleted).isEqualTo(0)
    }

    @Test
    fun `a session read failure during save clears the spinner and marks the cloud sync`() =
        runTest(testDispatcher) {
            accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
            val viewModel = viewModel()
            accounts.sessionFailure = IllegalStateException("session read failed")

            viewModel.onSaveProfile(imageUrl = "https://i")

            assertThat(profiles.saved).containsExactly("https://i")
            assertThat(viewModel.uiState.value.profileSaving).isFalse()
            assertThat(viewModel.uiState.value.profileSaveFailed).isFalse()
            assertThat(viewModel.uiState.value.profileCloudSyncFailed).isTrue()
            assertThat(viewModel.uiState.value.profileSaveCompleted).isEqualTo(1)
        }

    @Test
    fun `a backup that throws is reported as a cloud sync failure`() = runTest(testDispatcher) {
        accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
        backups.failure = IllegalStateException("upload crashed")
        val viewModel = viewModel()

        viewModel.onSaveProfile(imageUrl = "https://i")

        assertThat(profiles.saved).containsExactly("https://i")
        assertThat(viewModel.uiState.value.profileSaving).isFalse()
        assertThat(viewModel.uiState.value.profileSaveFailed).isFalse()
        assertThat(viewModel.uiState.value.profileCloudSyncFailed).isTrue()
        assertThat(viewModel.uiState.value.profileSaveCompleted).isEqualTo(1)
    }

    @Test
    fun `prepareShare delegates with the account name and the asked scope`() = runTest(testDispatcher) {
        profiles.link = "https://shownow.pages.dev/profile?data=xyz"
        accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
        val viewModel = viewModel()

        val prepared = viewModel.prepareShare(ProfileShareScope.NO_LISTS)

        assertThat(prepared.link).isEqualTo("https://shownow.pages.dev/profile?data=xyz")
        assertThat(prepared.scope).isEqualTo(ProfileShareScope.NO_LISTS)
        assertThat(prepared.isCloud).isFalse()
        assertThat(profiles.sharedName).isEqualTo("أمّار")
        assertThat(profiles.sharedScope).isEqualTo(ProfileShareScope.NO_LISTS)
    }

    @Test
    fun `revokeShare delegates with the scope`() = runTest(testDispatcher) {
        viewModel().revokeShare(ProfileShareScope.FULL)

        assertThat(profiles.revokedScope).isEqualTo(ProfileShareScope.FULL)
    }

    @Test
    fun `a broken dashboard stream is reported as a failure instead of silent zeroes`() =
        runTest(testDispatcher) {
            profiles.dashboardFailure = IllegalStateException("dashboard read failed")

            val state = viewModel().uiState.value

            assertThat(state.failed).isTrue()
        }

    @Test
    fun `a stats stream failing after emitting keeps the loaded profile and other sections`() =
        runTest(testDispatcher) {
            accounts.session.value = CloudSession(username = "أمّار", encryptionKey = "hash", syncCode = 1L)
            profiles.profile.value = UserProfile(imageUrl = "https://i")
            profiles.stats.value = ProfileStats(watched = 5, rated = 3, badges = 2)
            profiles.badges.value = listOf(unlockedBadge("watch_first_movie"))
            profiles.dashboard.value = ProfileDashboard(watchMinutes = 150)
            profiles.statsFailureAfterEmit = IllegalStateException("stats read failed mid-stream")
            val viewModel = viewModel()

            val state = viewModel.uiState.value
            // The loaded tab is retained: only the dead stats section freezes at its last value.
            assertThat(state.profile.imageUrl).isEqualTo("https://i")
            assertThat(state.stats.watched).isEqualTo(5)
            assertThat(state.unlockedIds).containsExactly("watch_first_movie")
            assertThat(state.dashboard.watchHours).isEqualTo(2.5)
            assertThat(state.displayName).isEqualTo("أمّار")
            assertThat(state.hasLoadedData).isTrue()
            assertThat(state.failed).isTrue()
            // The screen's full-wipe condition is `failed && !hasLoadedData`; it must not hold here.
            assertThat(state.failed && !state.hasLoadedData).isFalse()

            // Retry re-subscribes the dead stream and picks the value it now emits.
            profiles.statsFailureAfterEmit = null
            profiles.stats.value = ProfileStats(watched = 7, rated = 3, badges = 2)
            viewModel.onRetry()

            val retried = viewModel.uiState.value
            assertThat(retried.failed).isFalse()
            assertThat(retried.stats.watched).isEqualTo(7)
            assertThat(retried.profile.imageUrl).isEqualTo("https://i")
        }

    @Test
    fun `a failure before any stream emits still reports the full-screen failure`() =
        runTest(testDispatcher) {
            profiles.profileFailure = IllegalStateException("profile read failed")
            profiles.statsFailure = IllegalStateException("stats read failed")
            profiles.badgesFailure = IllegalStateException("badges read failed")
            profiles.dashboardFailure = IllegalStateException("dashboard read failed")
            accounts.sessionFailure = IllegalStateException("session read failed")

            val state = viewModel().uiState.value

            assertThat(state.failed).isTrue()
            assertThat(state.hasLoadedData).isFalse()
        }

    @Test
    fun `retry after fixing the stream restores values and clears the failure`() =
        runTest(testDispatcher) {
            profiles.dashboardFailure = IllegalStateException("dashboard read failed")
            profiles.dashboard.value = ProfileDashboard(watchMinutes = 150)
            val viewModel = viewModel()
            assertThat(viewModel.uiState.value.failed).isTrue()

            profiles.dashboardFailure = null
            viewModel.onRetry()

            val state = viewModel.uiState.value
            assertThat(state.failed).isFalse()
            assertThat(state.dashboard.watchHours).isEqualTo(2.5)
            assertThat(state.dashboardLoaded).isTrue()
        }
}

private class FakeCloudBackupRepository : CloudBackupRepository {
    override val lastBackupAt: Flow<Long?> = MutableStateFlow(null)
    var calls = 0
    var result: CloudResult<BackupReceipt> = CloudResult.Success(BackupReceipt(1, 1, 1))

    /** Set to make [backupNow] throw instead of answering, the way a repository bug would. */
    var failure: Exception? = null

    override suspend fun backupNow(): CloudResult<BackupReceipt> {
        calls++
        failure?.let { throw it }
        return result
    }

    override suspend fun restore(): CloudResult<RestoreReceipt> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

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
    ): CloudResult<String> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun revokeListShare(listName: String, listId: String?): CloudResult<Unit> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun fetchPublicDocument(
        username: String,
        token: String,
    ): CloudResult<PublicProfileDocument> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
}
