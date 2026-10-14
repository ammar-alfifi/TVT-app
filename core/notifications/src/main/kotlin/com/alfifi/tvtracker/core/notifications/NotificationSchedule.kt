package com.alfifi.tvtracker.core.notifications

/**
 * What the rest of the app needs from the notification schedule, so the notification screen (and
 * its tests) do not have to know about WorkManager.
 */
interface NotificationSchedule {

    /** (Re)schedules the periodic check at [intervalHours]. Safe to call on every app start. */
    fun schedulePeriodic(intervalHours: Int)

    fun cancelPeriodic()

    /**
     * Enqueues a forced check and suspends until it finishes, returning how many notifications were
     * newly posted — or [CHECK_FAILED] when the run did not succeed.
     */
    suspend fun runCheckNow(): Int

    companion object {
        /** Returned by [runCheckNow] when the run could not finish. */
        const val CHECK_FAILED = -1
    }
}
