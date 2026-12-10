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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Watches the tables a web backup covers and schedules one upload after the writes go quiet.
 *
 * The five-second window is the web's own (`js/database.js:90-113`): it collapses a burst of edits
 * — dragging ten rows is ten writes — into one document, which is the difference between a working
 * account and a Telegram rate limit.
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

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            changes.watchedTablesFlow(*BackupTriggerPolicy.WATCHED_TABLES)
                .debounce(BackupTriggerPolicy.DEBOUNCE_MILLIS)
                .collect { _ -> if (BackupTriggerPolicy.shouldEnqueue(sessions.current() != null)) enqueue() }
        }
        // Poster overrides live in DataStore, not in the watched tables. Their emissions are the
        // only signal that a title's artwork changed and the cloud document needs a new upload.
        scope.launch {
            customPosters.overrides
                .drop(1)
                .debounce(BackupTriggerPolicy.DEBOUNCE_MILLIS)
                .collect { if (BackupTriggerPolicy.shouldEnqueue(sessions.current() != null)) enqueue() }
        }
        // Settings-only changes (theme, title/poster language) travel in the document too.
        scope.launch {
            settings.changes
                .drop(1)
                .debounce(BackupTriggerPolicy.DEBOUNCE_MILLIS)
                .collect { if (BackupTriggerPolicy.shouldEnqueue(sessions.current() != null)) enqueue() }
        }
        // A first upload after sign-in, without waiting for a write to happen.
        scope.launch { sessions.session.first()?.let { enqueue() } }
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
