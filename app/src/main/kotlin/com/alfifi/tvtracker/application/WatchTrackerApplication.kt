package com.alfifi.tvtracker.application

import android.app.Application
import android.os.StrictMode
import android.os.StrictMode.ThreadPolicy
import android.os.StrictMode.VmPolicy
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.alfifi.tvtracker.BuildConfig
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.data.repository.EpisodeArtworkRepair
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class WatchTrackerApplication : Application(), Configuration.Provider, ImageLoaderFactory {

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
    lateinit var appStartup: AppStartup

    @Inject
    lateinit var titleLocalization: Lazy<TitleLocalizationRepository>

    @Inject
    lateinit var episodeArtwork: Lazy<EpisodeArtworkRepair>

    /** App-scoped work (the notification schedule follows the settings for the process lifetime). */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    /**
     * One app-wide image cache: a quarter of the available memory and a bounded 128 MB disk
     * cache, so posters stay available across restarts and scrolling does not re-download them.
     * Cache headers are ignored on purpose: TMDB artwork URLs are content-addressed paths, and a
     * short CDN header must not evict art the app already holds. RGB565 stays off so quality is
     * not traded for size.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(IMAGE_MEMORY_CACHE_FRACTION)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(cacheDir, IMAGE_CACHE_DIR))
                .maxSizeBytes(IMAGE_DISK_CACHE_BYTES)
                .build()
        }
        .respectCacheHeaders(false)
        .allowRgb565(false)
        .build()

    @Suppress("TooGenericExceptionCaught") // any failure must still open the startup gate.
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
        // Release builds log nothing: the tree is the verbose one and the app's failure messages
        // carry URLs and account names that must not sit in a shipping build's logcat.
        plantLogging(BuildConfig.DEBUG)
        // The stored language is read here, off the main thread; `AppStartup.ready` is what the UI
        // waits on, so the first frame is empty for a disk read instead of blocked by one (BUG-04).
        // The deadline is the floor under that gate: a read that never returns must not leave the
        // app on a blank screen, so the UI opens with the defaults instead.
        applicationScope.launch {
            var applied: com.alfifi.tvtracker.core.common.preference.AppPreferences? = null
            try {
                applied = withStartupTimeout { applyStoredPreferences() }
                if (applied == null) {
                    Timber.w("تجاوزت قراءة التفضيلات المهلة؛ فُتحت الواجهة بالإعدادات الافتراضية")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "تعذّر تطبيق التفضيلات المخزَّنة")
            } finally {
                appStartup.markReady(applied)
            }
        }
        // Everything below is deferred off the main thread: the first frame must not wait for
        // notification channels, the DI graph or the WorkManager bookkeeping.
        applicationScope.launch {
            // Isolated steps: one failing startup task must never skip the rest (the cloud
            // scheduler used to die silently behind a failed notification reconcile).
            guardedStartup("dependency warm-up") { warmUpDependencyGraph() }
            guardedStartup("notification channels") {
                NotificationChannels.ensure(this@WatchTrackerApplication)
            }
            guardedStartup("notification reconcile") { reconcileNotifications() }
            guardedStartup("cloud backup scheduler") { cloudBackupScheduler.get().start() }
        }
        // Each follower is its own job: both end in a terminal `collect`, so starting the second one
        // after the first would leave it unreachable for the life of the process (the notification
        // schedule would then only converge when the scan worker happened to run).
        applicationScope.launch { followLanguageSettings() }
        applicationScope.launch { followNotificationSettings() }
    }

    /** One reconciliation per process: stale work is cancelled and pending delivery resumes. */
    private suspend fun reconcileNotifications() {
        val repository = notificationRepository.get()
        repository.reconcile()
        val preferences = repository.observePreferences().first()
        val schedule = notificationScheduler.get()
        schedule.sync(preferences)
        if (!preferences.enabled) return
        // No future-only filter: overdue events (permission re-granted, delivery time moved
        // earlier) are due now — the scheduler clamps the delay to zero. One run per launch.
        repository.pendingForDelivery()
            .map { preferences.dueAt(it.event.occurredAt) }
            .minOrNull()
            ?.let(schedule::scheduleDelivery)
    }

    /** Runs one startup step; a failure is logged and the remaining steps still run. */
    @Suppress("TooGenericExceptionCaught") // startup isolation: log and continue with the rest
    private suspend fun guardedStartup(step: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.w(error, "startup step failed: %s", step)
        }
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
    private suspend fun applyStoredPreferences(): AppPreferences {
        val stored = appPreferences.preferences.first()
        TmdbLanguage.update(stored.titleLanguage, stored.posterLanguage)
        if (stored.languageTag != AppPreferences.SYSTEM_LANGUAGE) {
            applyAppCompatLocale(stored.languageTag)
        }
        return stored
    }

    // AppCompat's locale holder is main-thread state (and a change may recreate the activity,
    // which is what the startup gate covers).
    private suspend fun applyAppCompatLocale(languageTag: String) {
        withContext(Dispatchers.Main) {
            if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != languageTag) {
                AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(languageTag),
                )
            }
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
    @Suppress("TooGenericExceptionCaught", "ThrowsCount") // restart loop: log and resubscribe
    private suspend fun followLanguageSettings() {
        var lastLanguage: String? = null
        var ranOnce = false
        // Restart-on-error: a `.catch` that completes the flow used to kill this follower
        // for the life of the process after one transient DataStore failure.
        while (true) {
            try {
                appPreferences.preferences
                    .catch { throwable ->
                        if (throwable is CancellationException) throw throwable
                        Timber.w(throwable, "تعذّر مراقبة تفضيلات اللغة")
                    }
                    .collect { preferences ->
                        TmdbLanguage.update(preferences.titleLanguage, preferences.posterLanguage)
                        // The startup gate may have timed out before applyStoredPreferences read
                        // the stored tag; this follower is the second chance to apply the AppCompat
                        // locale, or the UI language and the TMDB language diverge for the session.
                        if (preferences.languageTag != AppPreferences.SYSTEM_LANGUAGE) {
                            applyAppCompatLocale(preferences.languageTag)
                        }
                        val changed = lastLanguage != null && lastLanguage != preferences.titleLanguage
                        lastLanguage = preferences.titleLanguage
                        if (ranOnce && !changed) return@collect
                        val limit = if (changed) {
                            TitleLocalizationRepository.DEFAULT_BATCH
                        } else {
                            TitleLocalizationRepository.STARTUP_BATCH
                        }
                        ranOnce = true
                        try {
                            titleLocalization.get().refreshLibrary(limit)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            Timber.w(error, "library localization refresh failed")
                        }
                        // A restore that ended early leaves episode rows without their name or still; the
                        // ratings and watch-log cards draw a placeholder until this pass fills them.
                        runCatchingCancellable { episodeArtwork.get().repair() }
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "language follower restarting")
            }
            kotlinx.coroutines.delay(FOLLOWER_RESTART_DELAY_MILLIS)
        }
    }

    /**
     * Keeps scheduled work in step with both halves of the input: preferences (interval, master
     * switch) and subscriptions (the earliest `nextAirAt`). The worker runs the same reconciliation
     * after every scan, so a process that dies mid-flight still converges on the next launch.
     */
    @Suppress("TooGenericExceptionCaught") // restart loop: log and resubscribe
    private suspend fun followNotificationSettings() {
        val repository = notificationRepository.get()
        while (true) {
            try {
                repository.observePreferences()
                    .distinctUntilChanged()
                    .catch { throwable ->
                        if (throwable is CancellationException) throw throwable
                        Timber.w(throwable, "تعذّر مراقبة إعدادات الإشعارات")
                    }
                    .collect { preferences ->
                        val schedule = notificationScheduler.get()
                        schedule.sync(preferences)
                        if (preferences.enabled) {
                            // Re-enabling (or moving the delivery time earlier) must also
                            // re-arm an already-overdue delivery, not just the periodic scan.
                            val next = repository.pendingForDelivery()
                                .map { preferences.dueAt(it.event.occurredAt) }
                                .minOrNull()
                            next?.let(schedule::scheduleDelivery)
                        }
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "notification follower restarting")
            }
            kotlinx.coroutines.delay(FOLLOWER_RESTART_DELAY_MILLIS)
        }
    }
}

/**
 * Plants the log tree for debug variants only.
 *
 * A top-level function rather than an inline `if` so the release behaviour (no tree at all) is
 * pinned by a unit test; a build-variant constant on its own is not observable from a JVM test.
 */
private const val FOLLOWER_RESTART_DELAY_MILLIS = 5_000L
private const val IMAGE_MEMORY_CACHE_FRACTION = 0.25
private const val IMAGE_DISK_CACHE_BYTES = 128L * 1024 * 1024
private const val IMAGE_CACHE_DIR = "image_cache"

internal fun plantLogging(debug: Boolean) {
    if (debug) Timber.plant(Timber.DebugTree())
}
