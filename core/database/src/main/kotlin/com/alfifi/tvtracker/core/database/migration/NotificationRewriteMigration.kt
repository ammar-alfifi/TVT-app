package com.alfifi.tvtracker.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 26 → 27 replaces the notification history with the four separate concepts: semantic events,
 * inbox state, this device's delivery ledger, and local cursors.
 *
 * Old keys survive verbatim as dedupe aliases, old read/snooze/delivery times survive, and old copy
 * is kept **for display only** in a legacy payload. No migrated row is re-posted: the delivery
 * ledger says it was already posted, and the new poster never invents a second Android id.
 */
val MIGRATION_26_27 = object : Migration(26, 27) {
    @Suppress("LongMethod") // one atomic schema swap; splitting it would allow a half-migrated file.
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_events` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `eventKey` TEXT NOT NULL,
              `kind` TEXT NOT NULL,
              `targetType` TEXT NOT NULL,
              `targetId` TEXT,
              `mediaType` TEXT,
              `payloadVersion` INTEGER NOT NULL,
              `payload` TEXT NOT NULL,
              `searchText` TEXT NOT NULL,
              `legacyTitle` TEXT,
              `legacyBody` TEXT,
              `occurredAt` INTEGER NOT NULL,
              `detectedAt` INTEGER NOT NULL,
              `status` TEXT NOT NULL
            )
            """.trimIndent(),
        )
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
            "CREATE INDEX IF NOT EXISTS `index_notification_events_searchText` " +
                "ON `notification_events` (`searchText`)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_inbox_state` (
              `eventId` INTEGER NOT NULL,
              `readAt` INTEGER,
              `snoozedUntil` INTEGER,
              `deletedAt` INTEGER,
              PRIMARY KEY(`eventId`)
            )
            """.trimIndent(),
        )
        listOf("readAt", "snoozedUntil", "deletedAt").forEach { column ->
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_notification_inbox_state_$column` " +
                    "ON `notification_inbox_state` (`$column`)",
            )
        }
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_deliveries` (
              `eventId` INTEGER NOT NULL,
              `status` TEXT NOT NULL,
              `androidId` INTEGER,
              `channel` TEXT,
              `postedAt` INTEGER,
              `lastAttemptAt` INTEGER,
              `error` TEXT,
              PRIMARY KEY(`eventId`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_deliveries_androidId` " +
                "ON `notification_deliveries` (`androidId`)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_follows` (
              `mediaId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `title` TEXT NOT NULL,
              `posterPath` TEXT, `createdAt` INTEGER NOT NULL,
              `notifyEpisodes` INTEGER NOT NULL, `notifyPremieres` INTEGER NOT NULL,
              `notifyUpcoming` INTEGER NOT NULL, `primed` INTEGER NOT NULL,
              `lastSeenSeason` INTEGER, `lastSeenEpisode` INTEGER, `nextAirAt` INTEGER,
              PRIMARY KEY(`mediaId`, `mediaType`)
            )
            """.trimIndent(),
        )
        listOf("mediaType", "nextAirAt").forEach { column ->
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_notification_follows_$column` " +
                    "ON `notification_follows` (`$column`)",
            )
        }
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_cursors` (
              `key` TEXT NOT NULL, `value` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL,
              `primed` INTEGER NOT NULL, PRIMARY KEY(`key`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notification_outbox` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL,
              `kind` TEXT NOT NULL, `payload` TEXT NOT NULL, `createdAt` INTEGER NOT NULL,
              `processedAt` INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_outbox_key` " +
                "ON `notification_outbox` (`key`)",
        )

        db.execSQL(
            """
            INSERT INTO `notification_events`
              (`eventKey`, `kind`, `targetType`, `targetId`, `mediaType`, `payloadVersion`,
               `payload`, `searchText`, `legacyTitle`, `legacyBody`,
               `occurredAt`, `detectedAt`, `status`)
            SELECT `eventKey`, `kind`,
              CASE WHEN `mediaId` IS NULL THEN 'NONE' ELSE 'MEDIA' END,
              CASE WHEN `mediaId` IS NULL THEN NULL ELSE CAST(`mediaId` AS TEXT) END,
              `mediaType`, 1, '{}',
              COALESCE(`title`, '') || ' ' || COALESCE(`body`, ''),
              `title`, `body`, `createdAt`, `createdAt`, 'ACTIVE'
            FROM `notification_inbox`
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `notification_inbox_state` (`eventId`, `readAt`, `snoozedUntil`, `deletedAt`)
            SELECT e.`id`, h.`readAt`, h.`snoozedUntil`, NULL
            FROM `notification_inbox` h JOIN `notification_events` e ON e.`eventKey` = h.`eventKey`
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `notification_deliveries`
              (`eventId`, `status`, `androidId`, `channel`, `postedAt`, `lastAttemptAt`, `error`)
            SELECT e.`id`, CASE WHEN h.`deliveredAt` IS NULL THEN 'PENDING' ELSE 'POSTED' END,
              CAST(h.`id` AS INTEGER),
              CASE
                WHEN h.`kind` IN ('season_premiere','new_episode','upcoming_episode','season_announced')
                  THEN 'tvt_episode_updates_v1'
                WHEN h.`kind` IN ('backlog','weekly_digest') THEN 'tvt_reminders_v1'
                ELSE 'tvt_tracker_updates_v1'
              END,
              h.`deliveredAt`, NULL, NULL
            FROM `notification_inbox` h JOIN `notification_events` e ON e.`eventKey` = h.`eventKey`
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `notification_follows`
              (`mediaId`, `mediaType`, `title`, `posterPath`, `createdAt`, `notifyEpisodes`,
               `notifyPremieres`, `notifyUpcoming`, `primed`, `lastSeenSeason`,
               `lastSeenEpisode`, `nextAirAt`)
            SELECT `mediaId`, `mediaType`, `title`, `posterPath`, `createdAt`,
              `notifyEpisodes`, `notifyPremieres`, `notifyUpcoming`, `primed`,
              `lastSeenSeason`, `lastSeenEpisode`, `nextAirAt`
            FROM `notification_subscriptions`
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `notification_cursors` (`key`, `value`, `updatedAt`, `primed`)
            SELECT `key`, `value`, `updatedAt`,
              CASE WHEN `key` IN
                ('notification.backlog.at', 'notification.badges.at', 'notification.digest.at',
                 'notification.scan.at') THEN 1 ELSE 0 END
            FROM `notification_checkpoints`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `notification_inbox`")
        db.execSQL("DROP TABLE `notification_subscriptions`")
        db.execSQL("DROP TABLE `notification_checkpoints`")
    }
}
