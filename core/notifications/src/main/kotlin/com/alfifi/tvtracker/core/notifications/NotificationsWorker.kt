package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber

/**
 * Runs the notification engine and posts whatever it newly logged.
 *
 * Used both by the periodic schedule (default every 6 h, configurable 1–24) and by the "check now"
 * button, which passes [KEY_FORCE] to bypass the configured interval.
 */
@HiltWorker
class NotificationsWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: NotificationRepository,
    private val poster: NotificationPoster,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        NotificationChannels.ensure(applicationContext)
        val posted = repository.checkNow(force = inputData.getBoolean(KEY_FORCE, false))
        posted.forEach { notification -> poster.post(notification) }
        Result.success(workDataOf(KEY_POSTED to posted.size))
    }.getOrElse { error ->
        Timber.w(error, "Notification check failed")
        Result.retry()
    }

    companion object {
        const val KEY_FORCE = "force"
        const val KEY_POSTED = "posted"
    }
}
