package com.alfifi.tvtracker.core.sync

/**
 * When a write should become an upload.
 *
 * The five-second window is the web's own (`js/database.js:90-113`): dragging ten rows is ten
 * writes, and every one of them would be a Telegram request without it. The watched tables are
 * exactly the ones the payload is built from — a table that is read but not watched would leave a
 * change unsaved until some other edit happened.
 */
object BackupTriggerPolicy {

    const val DEBOUNCE_MILLIS: Long = 5_000L

    val WATCHED_TABLES: Array<String> = arrayOf(
        "custom_lists",
        "custom_list_items",
        "list_folders",
        "custom_list_exclusions",
        "user_media",
        "favorite_people",
        "notification_subscriptions",
    )

    /** A signed-in account is the only reason to upload; local-only users never touch the network. */
    fun shouldEnqueue(hasSession: Boolean): Boolean = hasSession
}
