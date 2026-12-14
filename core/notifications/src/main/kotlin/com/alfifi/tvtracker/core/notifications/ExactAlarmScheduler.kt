package com.alfifi.tvtracker.core.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Which arm will carry a delivery: the exact alarm, or WorkManager alone. */
enum class DeliveryTiming {
    EXACT,
    WORKMANAGER,
}

/** Pure decision behind the dual-arm: an exact alarm is armed only when it is permitted. */
fun deliveryTiming(exactPermitted: Boolean): DeliveryTiming =
    if (exactPermitted) DeliveryTiming.EXACT else DeliveryTiming.WORKMANAGER

/**
 * Opt-in exact-alarm backstop over the unchanged WorkManager schedule. WorkManager's
 * initial delay is best-effort and can slip hours under Doze/OEM restrictions; when
 * [canSchedule] permits, this arms `setExactAndAllowWhileIdle` for the same moment so
 * the delivery worker still runs on the minute the user chose. The worker's atomic
 * claim makes the duplicate run (exact arm vs delayed WorkManager arm) harmless.
 */
@Singleton
class ExactAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun canSchedule(): Boolean {
        // Exact alarms need no permission before Android 12 (API 31).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
            return alarmManager.canScheduleExactAlarms()
        }
        return true
    }

    fun schedule(at: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent())
    }

    fun cancel() {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent())
    }

    /**
     * One stable identity (request code + action + component) for every arm: re-scheduling
     * replaces the previous alarm instead of stacking, and [cancel] targets the same
     * PendingIntent by equality, never by reference.
     */
    private fun pendingIntent(): PendingIntent {
        val intent = Intent(context, DeliveryAlarmReceiver::class.java).apply {
            action = ACTION_DELIVER
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val REQUEST_CODE = 3101
        const val ACTION_DELIVER = "com.alfifi.tvtracker.core.notifications.DELIVER"
    }
}
