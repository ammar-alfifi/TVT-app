package com.alfifi.tvtracker.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * Fired by [ExactAlarmScheduler]'s exact alarm. Deliberately DI-free: it only enqueues
 * the same [DeliveryWorker] WorkManager arm that [WorkManagerNotificationSchedule]
 * already queued (unique name, REPLACE, no delay, no network constraint — delivery is
 * local). If the delayed arm also runs, the worker's atomic claim makes the duplicate
 * harmless, and the tag keeps [WorkManagerNotificationSchedule.cancel] effective over
 * this enqueue as well.
 */
class DeliveryAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            DeliveryWorker.DELIVERY_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DeliveryWorker>()
                .addTag(DeliveryWorker.DELIVERY_TAG)
                .build(),
        )
    }
}
