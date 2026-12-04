package com.alfifi.tvtracker.core.notifications

/** Withdrawal of a system notification, keyed by the stable Android id from the delivery ledger. */
interface NotificationTray {
    fun cancel(androidId: Int?)

    fun cancelAll()
}
