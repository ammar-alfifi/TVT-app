package com.alfifi.tvtracker.feature.notifications

import com.alfifi.tvtracker.core.domain.notification.DeliveryTime

/** The two switches of the notifications tab plus what the screen needs to explain itself. */
data class NotificationsUiState(
    val loading: Boolean = true,
    val enabled: Boolean = true,
    val deliveryTime: DeliveryTime = DeliveryTime.ON_RELEASE,
    val permissionGranted: Boolean = true,
    val busy: Boolean = false,
    val follows: Int = 0,
    /** False only when the system refuses exact alarms; delivery falls back to WorkManager. */
    val exactAlarmsPermitted: Boolean = true,
)

/** One-shot outcome of a button; the screen shows it and clears it. */
sealed interface NotificationsMessage {
    data object TestPosted : NotificationsMessage

    data object TestDenied : NotificationsMessage

    data object TestFailed : NotificationsMessage

    data object CheckDone : NotificationsMessage

    data object CheckFailed : NotificationsMessage

    /** A preference write was refused; the controls snap back to the stored values. */
    data object PrefsFailed : NotificationsMessage
}
