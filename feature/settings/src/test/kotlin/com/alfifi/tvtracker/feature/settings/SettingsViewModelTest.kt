package com.alfifi.tvtracker.feature.settings

import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryMaintenanceRepository
import com.alfifi.tvtracker.core.domain.repository.LocalDataWiper
import com.alfifi.tvtracker.core.domain.repository.TitleLocalizationRepository
import com.alfifi.tvtracker.core.domain.repository.TmdbLanguageStore
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import com.zaki.dynamic.core.controller.ThemeController
import com.zaki.dynamic.core.model.ThemeId
import com.zaki.dynamic.core.model.ThemeMode
import com.zaki.dynamic.core.model.ThemeSelection
import com.zaki.dynamic.core.persistance.ThemeStore
import com.zaki.dynamic.core.provider.SystemThemeProvider
import com.zaki.dynamic.core.registry.DefaultThemeRegistryFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The screen's write paths, against the real `AppPreferencesStore` (a DataStore on a temp dir) and
 * hand-written fakes for every remote repository.
 *
 * A DataStore-backed flow only settles once something collects it, so each assertion that reads
 * `uiState` waits for the state it is about — exactly what a real screen's collector does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val context = FakeContext()
    private val preferences = AppPreferencesStore(context)
    private val themeController = testThemeController()
    private val accounts = FakeAccounts()
    private val backups = FakeBackups()
    private val exporter = FakeExporter()
    private val importer = FakeImporter()
    private val localizer = FakeLocalizer()
    private val maintenance = FakeMaintenance()
    private val languageStore = FakeLanguageStore()
    private val localDataWiper = FakeLocalDataWiper()

    @Before
    fun shippedDefaults() {
        runBlocking { preferences.reset() }
    }

    /**
     * Every view model a test starts, closed when the test ends.
     *
     * Without this, a view model's `viewModelScope` outlived its test: its collectors resumed on
     * `Dispatchers.Main` *after* `TestDispatcherRule` had restored the real one, so the throw landed
     * in the next test (`UncaughtExceptionsBeforeTest`) — which is why this class failed under a
     * loaded, fully re-executed build and passed when the module ran alone.
     */
    private val started = mutableListOf<SettingsViewModel>()

    @After
    fun closeViewModels() {
        runTest(testDispatcher) {
            val scopes = started.map { it.viewModelScope }
            started.clear()
            scopes.forEach { it.cancel() }
            // Joining waits the scopes' own jobs out — including children suspended on DataStore's
            // real IO threads — so every completion lands here, while Main is still the test
            // dispatcher, instead of resuming after TestDispatcherRule resets it and surfacing in
            // the next test. Then drain whatever the joins queued on the scheduler.
            scopes.forEach { it.coroutineContext[Job]?.join() }
            testDispatcher.scheduler.advanceUntilIdle()
        }
    }

    private fun viewModel() = SettingsViewModel(
        preferences = preferences,
        themeController = themeController,
        accounts = accounts,
        backups = backups,
        exporter = exporter,
        importer = importer,
        localizer = localizer,
        maintenance = maintenance,
        languageStore = languageStore,
        localDataWiper = localDataWiper,
        context = context,
    ).also { started += it }

    /**
     * Polls DataStore snapshots until [predicate] holds.
     *
     * `preferences.preferences.first { … }` is NOT a safe way to await a view-model write: a
     * collector that starts while the write is in flight reads the old value first, and its
     * subscription can land after the update broadcast — missing the new value forever
     * (proven against the real DataStore: writer finished in ~100 ms, collector still suspended
     * after 60 s; a fresh snapshot collector saw the value immediately). A snapshot re-reads
     * the committed state each time, so it cannot miss.
     */
    private suspend fun awaitPreferences(predicate: (AppPreferences) -> Boolean): AppPreferences {
        var stored = preferences.preferences.first()
        while (!predicate(stored)) {
            withContext(Dispatchers.IO) { Thread.sleep(POLL_INTERVAL_MILLIS) }
            stored = preferences.preferences.first()
        }
        return stored
    }

    private suspend fun SettingsViewModel.awaitState(
        predicate: (SettingsUiState) -> Boolean,
    ): SettingsUiState = uiState.first(predicate)

    @Test
    fun `a successful backup clears busy and reports it`() = runTest(testDispatcher) {
        backups.gate = CompletableDeferred()
        backups.backupResult = CloudResult.Success(BackupReceipt(messageId = 7L, byteSize = 2048, syncedAt = 100L))
        val viewModel = viewModel()

        viewModel.backupNow()
        val inFlight = viewModel.awaitState { it.busy }
        assertThat(inFlight.message).isNull()

        backups.gate?.complete(Unit)
        val done = viewModel.awaitState { it.message == SettingsMessage.BackedUp }
        assertThat(done.busy).isFalse()
    }

    @Test
    fun `a typed backup failure reports it and clears busy`() = runTest(testDispatcher) {
        backups.backupResult = CloudResult.Failure(CloudFailure.NETWORK)
        val viewModel = viewModel()

        viewModel.backupNow()

        val state = viewModel.awaitState { it.message == SettingsMessage.Failed }
        assertThat(state.busy).isFalse()
    }

    @Test
    fun `restore reports how much came back`() = runTest(testDispatcher) {
        backups.restoreResult = CloudResult.Success(
            RestoreReceipt(lists = 3, items = 42, titles = 10, restoredAt = 1L),
        )
        val viewModel = viewModel()

        viewModel.restore()

        val state = viewModel.awaitState { it.message == SettingsMessage.Restored(lists = 3, items = 42) }
        assertThat(state.busy).isFalse()
    }

    @Test
    fun `a typed restore failure reports it and clears busy`() = runTest(testDispatcher) {
        backups.restoreResult = CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        val viewModel = viewModel()

        viewModel.restore()

        val state = viewModel.awaitState { it.message == SettingsMessage.Failed }
        assertThat(state.busy).isFalse()
    }

    @Test
    fun `export hands the exact payload to the caller and waits for the save result`() =
        runTest(testDispatcher) {
            val payload = """{"lists":[{"name":"عمار","items":[]}]}"""
            exporter.payload = payload
            val viewModel = viewModel()
            var received: String? = null

            viewModel.exportJson { received = it }

            assertThat(received).isEqualTo(payload)
            assertThat(viewModel.awaitState { it.busy }.busy).isTrue()

            viewModel.completeExport(saved = true)
            val saved = viewModel.awaitState { it.message == SettingsMessage.Exported }
            assertThat(saved.busy).isFalse()
        }

    @Test
    fun `an empty export reports it without calling the callback`() = runTest(testDispatcher) {
        exporter.payload = null
        val viewModel = viewModel()
        var received: String? = null

        viewModel.exportJson { received = it }

        val state = viewModel.awaitState { it.message == SettingsMessage.ExportEmpty }
        assertThat(state.busy).isFalse()
        assertThat(received).isNull()
    }

    @Test
    fun `an import reports its counts and refreshes the names it left raw`() = runTest(testDispatcher) {
        importer.report = WebImportReport(
            source = WebImportSource.BACKUP_FILE,
            foldersCreated = 1,
            listsCreated = 2,
            listsMerged = 1,
            itemsImported = 7,
            itemsSkipped = 0,
            ratingsImported = 4,
            imagesImported = 0,
            imagesFailed = 0,
            pendingEnrichment = 0,
        )
        val viewModel = viewModel()

        viewModel.importJson("""{"data":{}}""")

        val state = viewModel.awaitState {
            it.message == SettingsMessage.Imported(lists = 3, items = 7, ratings = 4)
        }
        assertThat(state.busy).isFalse()
        assertThat(importer.calls)
            .containsExactly("BACKUP_FILE:SKIP_EXISTING:{\"data\":{}}")
        assertThat(localizer.refreshes).isEqualTo(1)
    }

    @Test
    fun `a payload the reader rejects reports an invalid import`() = runTest(testDispatcher) {
        importer.report = null
        val viewModel = viewModel()

        viewModel.importJson("not a backup")

        val state = viewModel.awaitState { it.message == SettingsMessage.ImportInvalid }
        assertThat(state.busy).isFalse()
        assertThat(localizer.refreshes).isEqualTo(0)
    }

    @Test
    fun `a file that never reached the parser reports an unreadable import`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.importUnreadable()

        val state = viewModel.awaitState { it.message == SettingsMessage.ImportUnreadable }
        assertThat(state.busy).isFalse()
    }

    @Test
    fun `a repository that throws during backup clears busy and reports failure`() =
        runTest(testDispatcher) {
            backups.backupFailure = IllegalStateException("boom")
            val viewModel = viewModel()

            // An escaping exception would fail this test coroutine; guarded() must keep it here.
            viewModel.backupNow()

            assertThat(backups.backupCalls).isEqualTo(1)
            val state = viewModel.awaitState { it.message != null }
            assertThat(state.message).isEqualTo(SettingsMessage.Failed)
            assertThat(state.busy).isFalse()
        }

    @Test
    fun `a repository that throws during restore clears busy and reports failure`() =
        runTest(testDispatcher) {
            backups.restoreFailure = IllegalStateException("boom")
            val viewModel = viewModel()

            viewModel.restore()

            assertThat(backups.restoreCalls).isEqualTo(1)
            val state = viewModel.awaitState { it.message != null }
            assertThat(state.message).isEqualTo(SettingsMessage.Failed)
            assertThat(state.busy).isFalse()
        }

    @Test
    fun `a cancellation thrown by the action is not reported as a failure`() =
        runTest(testDispatcher) {
            backups.backupFailure = CancellationException("scope cancelled")
            val viewModel = viewModel()

            viewModel.backupNow()

            assertThat(backups.backupCalls).isEqualTo(1)
            val state = viewModel.awaitState { it.busy }
            // Cancellation stays cancellation: no failure message is invented for it.
            assertThat(state.message).isNull()
            assertThat(viewModel.uiState.value.message).isNull()
        }

    @Test
    fun `sign out calls the repository and clears the session`() = runTest(testDispatcher) {
        val viewModel = viewModel()
        assertThat(viewModel.awaitState { it.session != null }.linked).isTrue()

        viewModel.signOut()

        val state = viewModel.awaitState { it.session == null }
        assertThat(state.linked).isFalse()
        assertThat(accounts.loggedOut).isTrue()
    }

    @Test
    fun `the language setters persist and push the pair into the request layer`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()

            viewModel.setTitleLanguage("en")
            languageStore.updates.first { it.lastOrNull()?.first == "en" }
            viewModel.setPosterLanguage("ja")
            val applied = languageStore.updates.first { it.lastOrNull() == ("en" to "ja") }

            assertThat(applied.last()).isEqualTo("en" to "ja")
            val stored = preferences.preferences.first()
            assertThat(stored.titleLanguage).isEqualTo("en")
            assertThat(stored.posterLanguage).isEqualTo("ja")

            viewModel.setEpisodeRatingPrompt(false)
            assertThat(awaitPreferences { !it.episodeRatingPrompt }.episodeRatingPrompt)
                .isFalse()

            viewModel.setSpoilerProtection(true)
            assertThat(awaitPreferences { it.spoilerProtection }.spoilerProtection)
                .isTrue()
        }

    @Test
    fun `the app language is stored without touching the library stores`() = runTest(testDispatcher) {
        val viewModel = viewModel()

        viewModel.setAppLanguage("en")

        val stored = awaitPreferences { it.languageTag == "en" }
        assertThat(stored.languageTag).isEqualTo("en")
        assertThat(languageStore.updates.value).isEmpty()
    }

    @Test
    fun `the wipe confirmation is requested, cancelled and then executed`() = runTest(testDispatcher) {
        preferences.setTitleLanguage("en")
        val viewModel = viewModel()

        viewModel.requestWipe()
        assertThat(viewModel.awaitState { it.confirmingWipe }.confirmingWipe).isTrue()

        viewModel.cancelWipe()
        assertThat(viewModel.awaitState { !it.confirmingWipe }.confirmingWipe).isFalse()

        viewModel.confirmWipe()
        val wiped = viewModel.awaitState { it.message == SettingsMessage.Wiped }
        assertThat(wiped.confirmingWipe).isFalse()
        assertThat(accounts.loggedOut).isTrue()
        assertThat(maintenance.clears).isEqualTo(1)
        assertThat(localDataWiper.wipes).isEqualTo(1)
        assertThat(preferences.preferences.first().titleLanguage).isEqualTo("ar")
    }

    private fun testThemeController(): ThemeController {
        val registry = DefaultThemeRegistryFactory.createWithDefaults()
        val base = registry.families().first()
        registry.registerFamily(base.copy(id = ThemeId(TEST_THEME_ID), displayName = "Test"))
        return ThemeController(
            registry = registry,
            store = object : ThemeStore {
                override suspend fun load(): ThemeSelection = ThemeSelection(ThemeMode.SYSTEM)

                override suspend fun save(selection: ThemeSelection) = Unit
            },
            system = object : SystemThemeProvider {
                override fun isSystemDark(): Boolean = false
            },
            defaultThemeId = ThemeId(TEST_THEME_ID),
        )
    }

    private class FakeAccounts : CloudAccountRepository {

        override val session = MutableStateFlow<CloudSession?>(SESSION)
        var loggedOut = false

        override suspend fun register(username: String, password: String): CloudResult<CloudSession> =
            CloudResult.Failure(CloudFailure.SERVER)

        override suspend fun login(
            username: String,
            password: String,
            syncCode: Long?,
        ): CloudResult<CloudSession> = CloudResult.Failure(CloudFailure.SERVER)

        override suspend fun logout() {
            loggedOut = true
            session.value = null
        }

        override suspend fun updateProfileImage(imageUrl: String?) = Unit

        override suspend fun recoverSyncCode(username: String): CloudResult<Long> =
            CloudResult.Failure(CloudFailure.NOT_FOUND)

        override suspend fun isUsernameTaken(username: String): CloudResult<Boolean> =
            CloudResult.Success(false)
    }

    private class FakeBackups : CloudBackupRepository {

        override val lastBackupAt = MutableStateFlow<Long?>(null)
        var backupResult: CloudResult<BackupReceipt> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        var restoreResult: CloudResult<RestoreReceipt> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
        var gate: CompletableDeferred<Unit>? = null
        var backupFailure: Throwable? = null
        var restoreFailure: Throwable? = null
        var backupCalls = 0
        var restoreCalls = 0

        override suspend fun backupNow(): CloudResult<BackupReceipt> {
            backupCalls++
            backupFailure?.let { throw it }
            gate?.await()
            return backupResult
        }

        override suspend fun restore(): CloudResult<RestoreReceipt> {
            restoreCalls++
            restoreFailure?.let { throw it }
            return restoreResult
        }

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

    private class FakeExporter : WebExportRepository {

        var payload: String? = null

        override suspend fun exportBackup(): String? = payload

        override suspend fun exportList(listId: Long): String? = null
    }

    private class FakeImporter : WebImportRepository {

        var report: WebImportReport? = null
        val calls = mutableListOf<String>()

        override suspend fun inspect(payload: String): WebImportPreview? = null

        override suspend fun import(
            payload: String,
            source: WebImportSource,
            mode: WebImportMode,
        ): WebImportReport? {
            calls += "$source:$mode:$payload"
            return report
        }
    }

    private class FakeLocalizer : TitleLocalizationRepository {

        var refreshes = 0

        override suspend fun refreshLibrary(limit: Int): Int {
            refreshes++
            return 0
        }
    }

    private class FakeMaintenance : LibraryMaintenanceRepository {

        var clears = 0

        override suspend fun clearAll() {
            clears++
        }
    }

    private class FakeLanguageStore : TmdbLanguageStore {

        val updates = MutableStateFlow<List<Pair<String, String>>>(emptyList())

        override fun update(titleLanguage: String, posterLanguage: String) {
            updates.value += titleLanguage to posterLanguage
        }
    }

    private companion object {
        const val POLL_INTERVAL_MILLIS = 50L
        const val TEST_THEME_ID = "test-theme"
        val SESSION = CloudSession(username = "ammar", encryptionKey = "hash", syncCode = 175L)
    }
}

private class FakeLocalDataWiper : LocalDataWiper {
    var wipes = 0

    override suspend fun wipeAllLocalData() {
        wipes++
    }
}
