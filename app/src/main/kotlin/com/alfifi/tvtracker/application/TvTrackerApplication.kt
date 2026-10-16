package com.alfifi.tvtracker.application

import android.app.Application
import android.os.StrictMode
import android.os.StrictMode.ThreadPolicy
import android.os.StrictMode.VmPolicy
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.alfifi.tvtracker.BuildConfig
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.notifications.NotificationChannels
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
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
        // Everything below is deferred off the main thread: the first frame must not wait for
        // notification channels, the DI graph or the WorkManager bookkeeping.
        applicationScope.launch {
            warmUpDependencyGraph()
            NotificationChannels.ensure(this@TvTrackerApplication)
            followNotificationSettings()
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
     * Keeps the periodic check in step with the settings: enabled ⇒ (re)scheduled at the configured
     * interval, disabled ⇒ cancelled. This is the only place the schedule is owned.
     */
    private suspend fun followNotificationSettings() {
        notificationRepository.get().observeSettings()
            .distinctUntilChanged()
            .collect { settings ->
                if (settings.enabled) {
                    notificationScheduler.get().schedulePeriodic(settings.checkIntervalHours)
                } else {
                    notificationScheduler.get().cancelPeriodic()
                }
            }
    }
}
