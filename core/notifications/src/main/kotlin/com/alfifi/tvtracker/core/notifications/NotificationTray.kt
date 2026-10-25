package com.alfifi.tvtracker.core.notifications

/** Dismissal of posted system notifications, kept behind an interface for the screen's tests. */
interface NotificationTray {
    fun cancel(id: Long)

    /** Used when the in-app history is cleared: the tray should not outlive it. */
    fun cancelAll()
}
