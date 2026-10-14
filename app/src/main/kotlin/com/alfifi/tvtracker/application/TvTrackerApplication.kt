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

    @Inject
    lateinit var notificationRepository: NotificationRepository

    @Inject
    lateinit var notificationScheduler: NotificationSchedule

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
        NotificationChannels.ensure(this)
        followNotificationSettings()
    }

    /**
     * Keeps the periodic check in step with the settings: enabled ⇒ (re)scheduled at the configured
     * interval, disabled ⇒ cancelled. This is the only place the schedule is owned.
     */
    private fun followNotificationSettings() {
        applicationScope.launch {
            notificationRepository.observeSettings()
                .distinctUntilChanged()
                .collect { settings ->
                    if (settings.enabled) {
                        notificationScheduler.schedulePeriodic(settings.checkIntervalHours)
                    } else {
                        notificationScheduler.cancelPeriodic()
                    }
                }
        }
    }
}
