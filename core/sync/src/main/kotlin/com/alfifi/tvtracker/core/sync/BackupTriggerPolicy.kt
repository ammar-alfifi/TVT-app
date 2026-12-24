package com.alfifi.tvtracker.core.sync

/**
 * When a write should become an upload.
 *
 * The five-second window is the web's own (`js/database.js:90-113`): dragging ten rows is ten
 * writes, and every one of them would trigger a cloud upload without it. The watched tables are
 * exactly the ones the payload is built from — a table that is read but not watched would leave a
 * change unsaved until some other edit happened.
 */
object BackupTriggerPolicy {

    const val DEBOUNCE_MILLIS: Long = 5_000L

    val WATCHED_TABLES: Array<String> = arrayOf(
        "custom_lists",
        "custom_list_items",
        "list_folders",
        "smart_list_definitions",
        "smart_list_exclusions",
        "user_media",
        // WebExportRepositoryImpl.exportBackup reads every marked episode into `episodeProgress`.
        // Marking or rating one writes only this table, so without it the round trip to the cloud
        // silently drops all episode history until some other table happens to change.
        "episodes",
        "favorite_people",
        "notification_follows",
        // The export reads each episode's season total from the numbering seal
        // (season_numbering.count), so a re-seal that renumbers a season changes the payload
        // without touching any user table above.
        "season_numbering",
    )

    /** A signed-in account is the only reason to upload; local-only users never touch the network. */
    fun shouldEnqueue(hasSession: Boolean): Boolean = hasSession
}
