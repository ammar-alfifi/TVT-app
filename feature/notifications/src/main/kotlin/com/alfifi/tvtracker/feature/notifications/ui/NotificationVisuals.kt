@file:Suppress("TooManyFunctions") // small visual mappers, one branch per enum entry.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.NotificationChannel
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.feature.notifications.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Icon of a delivery channel. */
fun NotificationChannel.icon(): ImageVector = when (this) {
    NotificationChannel.EPISODES -> Icons.Filled.Tv
    NotificationChannel.QUIET -> Icons.Filled.NotificationsNone
}

/** Accent colour of a delivery channel (kept inside the Material palette). */
@Composable
fun NotificationChannel.tint(): Color = when (this) {
    NotificationChannel.EPISODES -> MaterialTheme.colorScheme.primary
    NotificationChannel.QUIET -> MaterialTheme.colorScheme.secondary
}

/** Human label of an event type, used by the settings switches. */
@Composable
fun NotificationType.label(): String = when (this) {
    NotificationType.NEW_SEASON -> stringResource(R.string.notification_type_new_season)
    NotificationType.NEW_EPISODES -> stringResource(R.string.notification_type_new_episodes)
    NotificationType.SEASON_COMPLETE -> stringResource(R.string.notification_type_season_complete)
    NotificationType.COUNTDOWN -> stringResource(R.string.notification_type_countdown)
    NotificationType.FAVORITE_PEOPLE -> stringResource(R.string.notification_type_favorite_people)
    NotificationType.BACKLOG_REMINDER -> stringResource(R.string.notification_type_backlog_reminder)
    NotificationType.BADGE_LEVEL -> stringResource(R.string.notification_type_badge_level)
    NotificationType.WEEKLY_DIGEST -> stringResource(R.string.notification_type_weekly_digest)
    NotificationType.UNKNOWN -> stringResource(R.string.notification_type_unknown)
}

/**
 * Relative age of a log row. Deliberately coarse: Arabic plural forms are simplified to a single
 * wording per unit (the web's banner shows no timestamp at all), with an absolute date past a week.
 */
@Composable
fun relativeTime(epochMillis: Long, now: Long): String {
    val minutes = (now - epochMillis) / MILLIS_PER_MINUTE
    return when {
        minutes < 1 -> stringResource(R.string.notifications_time_now)
        minutes < MINUTES_PER_HOUR -> stringResource(R.string.notifications_time_minutes, minutes.toInt())
        minutes < MINUTES_PER_DAY -> stringResource(
            R.string.notifications_time_hours,
            (minutes / MINUTES_PER_HOUR).toInt(),
        )
        minutes < MINUTES_PER_WEEK -> stringResource(
            R.string.notifications_time_days,
            (minutes / MINUTES_PER_DAY).toInt(),
        )
        else -> ABSOLUTE_DATE_FORMATTER.format(
            Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate(),
        )
    }
}

/** Thread-safe, stateless date formatter for the absolute fallback. */
private val ABSOLUTE_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
private const val MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY

/** Coarse day buckets used to group the log (MODIFICATIONS §7.4). */
enum class NotificationDayGroup { TODAY, YESTERDAY, THIS_WEEK, OLDER }

/** Which bucket [epochMillis] falls in, relative to [now]. */
fun notificationDayGroup(epochMillis: Long, now: Long): NotificationDayGroup {
    val days = (now - epochMillis) / (MILLIS_PER_MINUTE * MINUTES_PER_DAY)
    return when {
        days < 1 -> NotificationDayGroup.TODAY
        days < 2 -> NotificationDayGroup.YESTERDAY
        days < 7 -> NotificationDayGroup.THIS_WEEK
        else -> NotificationDayGroup.OLDER
    }
}

@Composable
fun NotificationDayGroup.label(): String = when (this) {
    NotificationDayGroup.TODAY -> stringResource(R.string.notifications_group_today)
    NotificationDayGroup.YESTERDAY -> stringResource(R.string.notifications_group_yesterday)
    NotificationDayGroup.THIS_WEEK -> stringResource(R.string.notifications_group_week)
    NotificationDayGroup.OLDER -> stringResource(R.string.notifications_group_older)
}
