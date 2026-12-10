package com.alfifi.tvtracker.feature.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryMaintenanceRepository
import com.alfifi.tvtracker.core.domain.repository.LocalDataWiper
import com.alfifi.tvtracker.core.domain.repository.TitleLocalizationRepository
import com.alfifi.tvtracker.core.domain.repository.TmdbLanguageStore
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import com.zaki.dynamic.core.controller.ThemeController
import com.zaki.dynamic.core.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.logging.Level
import java.util.logging.Logger
import javax.inject.Inject

/**
 * The settings screen's state holder.
 *
 * Every language choice is written to disk immediately; appearance is owned by KMPalette.
 * The cloud and data actions reuse the same repositories the rest of the app uses, so a button
 * here cannot behave differently from the same button elsewhere.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one screen, one verb per control.
class SettingsViewModel @Inject constructor(
    private val preferences: AppPreferencesStore,
    private val themeController: ThemeController,
    private val accounts: CloudAccountRepository,
    private val backups: CloudBackupRepository,
    private val exporter: WebExportRepository,
    private val importer: WebImportRepository,
    private val localizer: TitleLocalizationRepository,
    private val maintenance: LibraryMaintenanceRepository,
    private val languageStore: TmdbLanguageStore,
    private val localDataWiper: LocalDataWiper,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val local = MutableStateFlow(LocalState(appVersion = installedVersion()))

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.preferences,
        accounts.session,
        backups.lastBackupAt,
        local,
    ) { appPreferences, session, lastBackupAt, state ->
        SettingsUiState(
            preferences = appPreferences,
            session = session,
            lastBackupAt = lastBackupAt,
            appVersion = state.appVersion,
            busy = state.busy,
            message = state.message,
            confirmingWipe = state.confirmingWipe,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = SettingsUiState(appVersion = installedVersion()),
    )

    fun setTitleLanguage(tag: String) = launch {
        preferences.setTitleLanguage(tag)
        applyTmdbLanguages()
    }

    fun setPosterLanguage(tag: String) = launch {
        preferences.setPosterLanguage(tag)
        applyTmdbLanguages()
    }

    /** The post-watch rating prompt: one global switch, re-enabled from this screen. */
    fun setEpisodeRatingPrompt(enabled: Boolean) = launch {
        preferences.setPromptEnabled(enabled)
    }

    /** «تضمين الدونغهوا في الأنمي»: local only (D6), reclassifies anime instantly (D1). */
    fun setDonghuaIncluded(enabled: Boolean) = launch {
        preferences.setDonghuaIncluded(enabled)
    }

    /** The spoiler-protection default for started series; a per-series choice still wins. */
    fun setSpoilerProtection(enabled: Boolean) = launch {
        preferences.setSpoilerProtection(enabled)
    }

    /**
     * Stores the choice and applies it at once. AppCompat keeps the value for the next launch
     * (`autoStoreLocales`), so the two never disagree.
     */
    fun setAppLanguage(tag: String) = launch {
        preferences.setLanguageTag(tag)
        val locales = if (tag == AppPreferences.SYSTEM_LANGUAGE) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun backupNow() = perform {
        when (val result = backups.backupNow()) {
            is CloudResult.Success -> finish(SettingsMessage.BackedUp)
            is CloudResult.Failure -> finish(SettingsMessage.Failed)
        }
    }

    fun restore() = perform {
        when (val result = backups.restore()) {
            is CloudResult.Success -> finish(
                SettingsMessage.Restored(result.value.lists, result.value.items),
            )

            is CloudResult.Failure -> finish(SettingsMessage.Failed)
        }
    }

    fun signOut() = launch {
        accounts.logout()
        finish(null)
    }

    fun exportJson(onPayload: (String) -> Unit) = perform {
        val payload = exporter.exportBackup()
        if (payload == null) {
            finish(SettingsMessage.ExportEmpty)
            return@perform
        }
        onPayload(payload)
    }

    fun completeExport(saved: Boolean) = finish(if (saved) SettingsMessage.Exported else SettingsMessage.Failed)

    fun cancelExport() = finish(null)

    /**
     * "استيراد نسخة": applies a backup file the user picked, the counterpart of [exportJson].
     *
     * `SKIP_EXISTING` is deliberate: an import may add and fill in, never delete what the device
     * already holds. It does not preserve the device's arrangement of a list it also carries: the
     * payload's item order is applied and rows the file never mentions follow them, so an imported
     * list always matches the file it came from (the user-visible copy says so). Episode ratings
     * and the personal library ride in the payload, so a backup taken on another install lands in
     * the ratings screens without disturbing anything here.
     */
    fun importJson(payload: String) = perform {
        val report = importer.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
        if (report == null) {
            finish(SettingsMessage.ImportInvalid)
            return@perform
        }
        // The import names what it can reach; a rate-limited or interrupted pass leaves rows still
        // holding their raw web key («tv:1396»), which the cards would draw as-is. One bounded
        // sweep finishes the naming now, inside this same session.
        // Cancellation is not a naming failure: runCatchingCancellable rethrows it instead
        // of announcing «imported» over a cancelled import.
        runCatchingCancellable { localizer.refreshLibrary() }
        finish(
            SettingsMessage.Imported(
                lists = report.listsCreated + report.listsMerged,
                items = report.itemsImported,
                ratings = report.ratingsImported,
            ),
        )
    }

    /** The picked file never reached the parser: missing, unreadable, or over the size cap. */
    fun importUnreadable() = finish(SettingsMessage.ImportUnreadable)

    fun clearImageCache() = launch {
        clearImageCaches()
        finish(SettingsMessage.CacheCleared)
    }

    /** Coil's memory + disk caches (the posters of whatever data is being wiped). */
    private suspend fun clearImageCaches() {
        Coil.imageLoader(context).apply {
            memoryCache?.clear()
            diskCache?.clear()
        }
    }

    fun requestWipe() = local.update { it.copy(confirmingWipe = true) }

    fun cancelWipe() = local.update { it.copy(confirmingWipe = false) }

    fun confirmWipe() = perform {
        maintenance.clearAll()
        accounts.logout()
        themeController.setMode(ThemeMode.SYSTEM)
        themeController.setExplicitTheme(null)
        preferences.reset()
        // Everything else local: the remaining stores, the image files on disk and the Coil
        // caches (in the wiper). «مسح كل البيانات» leaves nothing.
        localDataWiper.wipeAllLocalData()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
        local.update { it.copy(confirmingWipe = false) }
        finish(SettingsMessage.Wiped)
    }

    fun dismissMessage() = local.update { it.copy(message = null) }

    /**
     * Pushes the stored languages into the request layer before the next fetch, rather than waiting
     * for the preference stream the application collects — the screen is already leaving this
     * frame, and a browse page must not be fetched under the old language.
     */
    private suspend fun applyTmdbLanguages() {
        val current = preferences.preferences.first()
        languageStore.update(current.titleLanguage, current.posterLanguage)
    }

    /**
     * Marks work in flight, runs [block], and leaves the result as the visible message.
     *
     * Failure is part of the contract: a repository that throws must not leave the screen spinning
     * with no answer, so every action runs through [guarded] and ends in a message either way.
     */
    private fun perform(block: suspend () -> Unit) {
        if (local.value.busy) return
        local.update { it.copy(busy = true, message = null) }
        viewModelScope.launch { guarded(block) }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { guarded(block) }
    }

    /**
     * The one failure policy for every action: log the throw, clear `busy`, and tell the user.
     *
     * `CancellationException` is rethrown untouched — it means the scope is going away, not that the
     * action failed, and a bare `runCatching` here would flash a spurious failure message.
     * There is no Timber on this module's classpath and the card forbids a new dependency, so the
     * logger is the JDK's, which is also the only one that works in these JVM tests.
     */
    @Suppress("TooGenericExceptionCaught") // any repository throwable must stop here.
    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            LOGGER.log(Level.WARNING, "Settings action failed", error)
            finish(SettingsMessage.Failed)
        }
    }

    private fun finish(message: SettingsMessage?) {
        local.update { it.copy(busy = false, message = message) }
    }

    private fun installedVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    private data class LocalState(
        val appVersion: String,
        val busy: Boolean = false,
        val message: SettingsMessage? = null,
        val confirmingWipe: Boolean = false,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Screen-scoped logger: the JDK's, because this module carries no Timber dependency. */
        val LOGGER: Logger = Logger.getLogger("SettingsViewModel")
    }
}
