package com.alfifi.tvtracker.core.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryChangeTracker
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Watches the tables a web backup covers and schedules one upload after the writes go quiet.
 *
 * The five-second window collapses a burst of edits — dragging ten rows is ten writes — into one
 * backup upload, keeping the Drive API well below its rate limits.
 */
@Singleton
class CloudBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val changes: LibraryChangeTracker,
    private val sessions: SessionStorage,
    private val customPosters: CustomPosterRepository,
    private val settings: SyncSettingsSource,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    fun start() {
        if (started) return
        started = true
        launchDebouncedEnqueue { changes.watchedTablesFlow(*BackupTriggerPolicy.WATCHED_TABLES) }
        // Poster overrides live in DataStore, not in the watched tables. Their emissions are the
        // only signal that a title's artwork changed and the cloud document needs a new upload.
        launchDebouncedEnqueue { customPosters.overrides.drop(1) }
        // Settings-only changes (theme, title/poster language) travel in the document too.
        launchDebouncedEnqueue { settings.changes.drop(1) }
        // A first upload after sign-in, without waiting for a write to happen.
        scope.launch {
            sessions.session.first()?.let { session ->
                if (session.isConfigured && session.isConnected && !session.needsReconnect) enqueue()
            }
        }
    }

    /**
     * Debounces [flow] by the backup window, then enqueues one upload per quiet burst — but only
     * for a signed-in account. The flow is built inside the launch, as each collector built its
     * own before this helper existed.
     */
    @OptIn(FlowPreview::class)
    private fun <T> launchDebouncedEnqueue(flow: () -> Flow<T>) {
        scope.launch {
            flow()
                .debounce(BackupTriggerPolicy.DEBOUNCE_MILLIS)
                .collect {
                    val session = sessions.current()
                    val eligible = session != null &&
                        session.isConfigured &&
                        session.isConnected &&
                        !session.needsReconnect
                    if (BackupTriggerPolicy.shouldEnqueue(eligible)) enqueue()
                }
        }
    }

    /** Manual «حفظ الآن» and the scheduler share one unique work name, so they cannot overlap. */
    fun enqueue() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            // APPEND_OR_REPLACE, not REPLACE: replacing a *running* upload cancels it between the
            // document upload and the index write, leaving the document unreferenced and the
            // user's latest edits lost with no error. A new request simply runs after it.
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<CloudBackupWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build(),
        )
    }

    private companion object {
        const val WORK_NAME = "cloud-backup"
    }
}
