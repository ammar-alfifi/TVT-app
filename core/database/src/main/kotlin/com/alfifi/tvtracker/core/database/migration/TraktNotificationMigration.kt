package com.alfifi.tvtracker.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 30 → 31 replaces the notification centre with Trakt's release-only model.
 *
 * Deleted with the concept they served: the inbox state table (read/snooze/delete), the badge
 * outbox, the search column, and the legacy copy snapshot used only by the removed feed. What
 * survives is the semantic key of every event that was **already delivered**, so an upgraded
 * device never receives a historical batch again. Never-delivered events and their ledger rows are
 * dropped: the new detector re-detects only what is still ahead of the user.
 */
val MIGRATION_30_31 = object : Migration(30, 31) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `notification_inbox_state`")
        db.execSQL("DROP TABLE IF EXISTS `notification_outbox`")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_events_new` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `eventKey` TEXT NOT NULL,
              `kind` TEXT NOT NULL,
              `mediaId` INTEGER NOT NULL,
              `mediaType` TEXT NOT NULL,
              `payloadVersion` INTEGER NOT NULL,
              `payload` TEXT NOT NULL,
              `occurredAt` INTEGER NOT NULL,
              `detectedAt` INTEGER NOT NULL,
              `status` TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `notification_events_new`
              (`id`, `eventKey`, `kind`, `mediaId`, `mediaType`, `payloadVersion`, `payload`,
               `occurredAt`, `detectedAt`, `status`)
            SELECT e.`id`, e.`eventKey`, e.`kind`, COALESCE(CAST(e.`targetId` AS INTEGER), 0),
                   COALESCE(e.`mediaType`, 'tv'), e.`payloadVersion`, e.`payload`,
                   e.`occurredAt`, e.`detectedAt`, e.`status`
            FROM `notification_events` e
            INNER JOIN `notification_deliveries` d
              ON d.`eventId` = e.`id` AND d.`status` = 'POSTED'
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `notification_events`")
        db.execSQL("ALTER TABLE `notification_events_new` RENAME TO `notification_events`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_events_eventKey` " +
                "ON `notification_events` (`eventKey`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_events_occurredAt` " +
                "ON `notification_events` (`occurredAt`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_events_status` " +
                "ON `notification_events` (`status`)",
        )
        db.execSQL(
            "DELETE FROM `notification_deliveries` " +
                "WHERE `eventId` NOT IN (SELECT `id` FROM `notification_events`)",
        )
    }
}
