package com.alfifi.tvtracker.application

import android.app.Application
import android.os.StrictMode
import android.os.StrictMode.ThreadPolicy
import android.os.StrictMode.VmPolicy
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.alfifi.tvtracker.BuildConfig
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.data.repository.EpisodeArtworkRepair
import com.alfifi.tvtracker.core.data.repository.SmartCatalogSeeder
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.domain.repository.TitleLocalizationRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.notifications.NotificationChannels
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.sync.CloudBackupScheduler
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class TvTrackerApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    /**
     * Lazily injected on purpose: resolving the repository eagerly would build the whole network
     * and Room graph on the main thread during `Application.onCreate` (SSL context, HTTP cache dir,
     * Retrofit…), which froze the first frames. The graph is first materialised on the background
     * scope below — the warm-up wins the race against the first ViewModel comfortably.
     */
    @Inject
    lateinit var notificationRepository: Lazy<NotificationRepository>

    @Inject
    lateinit var notificationScheduler: Lazy<NotificationSchedule>

    @Inject
    lateinit var cloudBackupScheduler: Lazy<CloudBackupScheduler>

    @Inject
    lateinit var appPreferences: AppPreferencesStore

    @Inject
    lateinit var titleLocalization: Lazy<TitleLocalizationRepository>

    @Inject
    lateinit var episodeArtwork: Lazy<EpisodeArtworkRepair>

    @Inject
    lateinit var smartCatalogSeeder: Lazy<SmartCatalogSeeder>

    /** App-scoped work (the notification schedule follows the settings for the process lifetime). */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                VmPolicy.Builder()
                    .detectLeakedSqlLiteObjects()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build()
            )
        }
        super.onCreate()
        Timber.plant(Timber.DebugTree())
        applyStoredPreferences()
        // Everything below is deferred off the main thread: the first frame must not wait for
        // notification channels, the DI graph or the WorkManager bookkeeping.
        applicationScope.launch {
            warmUpDependencyGraph()
            NotificationChannels.ensure(this@TvTrackerApplication)
            cloudBackupScheduler.get().start()
            // Offline catalog for the smart-list rules: no network, one small Room write, and only
            // on the first launch that has no seed rows yet.
            runCatching { smartCatalogSeeder.get().seedOnce() }
        }
        // Each follower is its own job: both end in a terminal `collect`, so starting the second one
        // after the first would leave it unreachable for the life of the process (the notification
        // schedule would then only converge when the scan worker happened to run).
        applicationScope.launch { followLanguageSettings() }
        applicationScope.launch { followNotificationSettings() }
    }

    /**
     * Materialises the heavy singletons (OkHttp/TLS, Retrofit, Room) on this background dispatcher,
     * so the main thread later reads ready instances instead of building them mid-composition.
     */
    private fun warmUpDependencyGraph() {
        notificationRepository.get()
        notificationScheduler.get()
    }

    /**
     * Re-applies the stored language choices before the first request leaves the app.
     *
     * AppCompat persists the locale it was last given, but a fresh install has none, and the stored
     * preference is the source of truth this app writes — so the two are reconciled once per process.
     * The TMDB languages are read here too: the first screen starts fetching while the preference
     * stream is still warming up, and a request that went out with the previous language would be
     * cached under the new language's key.
     */
    private fun applyStoredPreferences() {
        val stored = runCatching {
            runBlocking { appPreferences.preferences.first() }
        }.getOrNull() ?: return
        TmdbLanguage.update(stored.titleLanguage, stored.posterLanguage)
        if (stored.languageTag == AppPreferences.SYSTEM_LANGUAGE) return
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != stored.languageTag) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(stored.languageTag),
            )
        }
    }

    /**
     * TMDB's language defaults are compile-time, so the interceptor's values follow the store.
     *
     * The same stream drives the library's stored snapshots: a stored title is frozen in the
     * language it was captured in, so a change — and the first run after an upgrade — has to
     * rewrite the stale rows. A change refreshes the whole library; the first run only a slice,
     * so the launch does not turn into hundreds of requests.
     */
    private suspend fun followLanguageSettings() {
        var lastLanguage: String? = null
        var ranOnce = false
        appPreferences.preferences
            .catch { throwable ->
                if (throwable is CancellationException) throw throwable
                Timber.w(throwable, "تعذّر مراقبة تفضيلات اللغة")
            }
            .collect { preferences ->
                TmdbLanguage.update(preferences.titleLanguage, preferences.posterLanguage)
                val changed = lastLanguage != null && lastLanguage != preferences.titleLanguage
                lastLanguage = preferences.titleLanguage
                if (ranOnce && !changed) return@collect
                val limit = if (changed) {
                    TitleLocalizationRepository.DEFAULT_BATCH
                } else {
                    TitleLocalizationRepository.STARTUP_BATCH
                }
                ranOnce = true
                titleLocalization.get().refreshLibrary(limit)
                // A restore that ended early leaves episode rows without their name or still; the
                // ratings and watch-log cards draw a placeholder until this pass fills them.
                runCatching { episodeArtwork.get().repair() }
            }
    }

    /**
     * Keeps scheduled work in step with both halves of the input: preferences (interval, master
     * switch) and subscriptions (the earliest `nextAirAt`). The worker runs the same reconciliation
     * after every scan, so a process that dies mid-flight still converges on the next launch.
     */
    private suspend fun followNotificationSettings() {
        val repository = notificationRepository.get()
        combine(
            repository.observePreferences(),
            repository.observeSubscriptions(),
        ) { preferences, subscriptions -> preferences to subscriptions }
            .distinctUntilChanged()
            .catch { throwable ->
                if (throwable is CancellationException) throw throwable
                Timber.w(throwable, "تعذّر مراقبة إعدادات الإشعارات")
            }
            .collect { (preferences, subscriptions) ->
                notificationScheduler.get().sync(preferences, subscriptions)
            }
    }
}
