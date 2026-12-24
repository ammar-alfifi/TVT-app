package com.alfifi.tvtracker.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber

/**
 * One silent upload, triggered by the debounced write observer.
 *
 * A missing session, an unconnected/unconfigured account, a reconnect-required state or an empty
 * library is not an error — the worker simply has nothing to do. Rate limits and network failures
 * retry with WorkManager's own backoff, which must not fight the gateway's Retry-After wait.
 */
@HiltWorker
class CloudBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val backups: CloudBackupRepository,
) : CoroutineWorker(context, parameters) {

    @Suppress("TooGenericExceptionCaught") // an escaping throw retries instead of dying unclassified
    override suspend fun doWork(): Result = try {
        when (val result = backups.backupNow()) {
            is CloudResult.Success -> Result.success()
            is CloudResult.Failure -> when (result.reason) {
                CloudFailure.NOT_AUTHENTICATED,
                CloudFailure.NOT_CONFIGURED,
                CloudFailure.EMPTY_PAYLOAD,
                CloudFailure.NEEDS_RECONNECT,
                -> Result.success()

                CloudFailure.RATE_LIMITED,
                CloudFailure.NETWORK,
                CloudFailure.SERVER,
                CloudFailure.RESTORE_IN_PROGRESS,
                -> Result.retry()

                else -> {
                    Timber.w("cloud backup failed: %s %s", result.reason, result.message)
                    Result.failure()
                }
            }
        }
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: Exception) {
        // The repository contract is typed failures; an escaping throw (corrupt DataStore)
        // is retried by WorkManager instead of dying as an unclassified failure.
        Timber.w(error, "cloud backup threw")
        Result.retry()
    }
}
