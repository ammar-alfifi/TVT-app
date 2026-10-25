package com.alfifi.tvtracker.core.sync

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.alfifi.tvtracker.core.database.TvDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
    private val database: TvDatabase,
    private val sessions: SessionStorage,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            database.invalidationTracker
                .createFlow(*WATCHED_TABLES)
                .map { }
                .debounce(DEBOUNCE_MILLIS)
                .collect {
                    if (sessions.current() != null) {
                        enqueue()
                    }
                }
        }
        // A first upload after sign-in, without waiting for a write to happen.
        scope.launch { sessions.session.first()?.let { enqueue() } }
    }

    /** Manual «حفظ الآن» and the scheduler share one unique work name, so they cannot overlap. */
    fun enqueue() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CloudBackupWorker>().build(),
        )
    }

    private companion object {
        const val WORK_NAME = "cloud-backup"
        const val DEBOUNCE_MILLIS = 5_000L
        val WATCHED_TABLES = arrayOf(
            "custom_lists",
            "custom_list_items",
            "list_folders",
            "custom_list_exclusions",
            "user_media",
            "favorite_people",
            "notification_subscriptions",
        )
    }
}
