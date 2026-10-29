@file:Suppress("TooManyFunctions") // one small visual/text mapper per enum entry.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.feature.notifications.NotificationFilter
import com.alfifi.tvtracker.feature.notifications.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun NotificationCategory.icon(): ImageVector = when (this) {
    NotificationCategory.EPISODES -> Icons.Filled.Tv
    NotificationCategory.REMINDERS -> Icons.Filled.Alarm
    NotificationCategory.PEOPLE -> Icons.Filled.Person
    NotificationCategory.MILESTONES -> Icons.Filled.EmojiEvents
    NotificationCategory.SYSTEM -> Icons.Filled.Notifications
}

@Composable
fun NotificationCategory.tint(): Color = when (this) {
    NotificationCategory.EPISODES -> MaterialTheme.colorScheme.primary
    NotificationCategory.REMINDERS -> MaterialTheme.colorScheme.tertiary
    NotificationCategory.PEOPLE -> MaterialTheme.colorScheme.secondary
    NotificationCategory.MILESTONES -> MaterialTheme.colorScheme.error
    NotificationCategory.SYSTEM -> MaterialTheme.colorScheme.primary
}

@Composable
fun NotificationKind.label(): String = when (this) {
    NotificationKind.NEW_EPISODE -> stringResource(R.string.notification_kind_new_episode)
    NotificationKind.SEASON_PREMIERE -> stringResource(R.string.notification_kind_season_premiere)
    NotificationKind.UPCOMING_EPISODE -> stringResource(R.string.notification_kind_upcoming)
    NotificationKind.SEASON_ANNOUNCED -> stringResource(R.string.notification_kind_announced)
    NotificationKind.BACKLOG -> stringResource(R.string.notification_kind_backlog)
    NotificationKind.WEEKLY_DIGEST -> stringResource(R.string.notification_kind_digest)
    NotificationKind.FAVORITE_WORK -> stringResource(R.string.notification_kind_favorite_work)
    NotificationKind.ACHIEVEMENT -> stringResource(R.string.notification_kind_achievement)
    NotificationKind.TEST -> stringResource(R.string.notification_kind_test)
    NotificationKind.UNKNOWN -> stringResource(R.string.notification_kind_unknown)
}

@Composable
fun NotificationFilter.label(): String = when (this) {
    NotificationFilter.ALL -> stringResource(R.string.notifications_filter_all)
    NotificationFilter.UNREAD -> stringResource(R.string.notifications_filter_unread)
    NotificationFilter.EPISODES -> stringResource(R.string.notifications_filter_episodes)
    NotificationFilter.REMINDERS -> stringResource(R.string.notifications_filter_reminders)
    NotificationFilter.PEOPLE -> stringResource(R.string.notifications_filter_people)
    NotificationFilter.MILESTONES -> stringResource(R.string.notifications_filter_milestones)
}

@Composable
fun relativeTime(epochMillis: Long, now: Long): String {
    val minutes = (now - epochMillis) / MILLIS_PER_MINUTE
    return when {
        minutes < 1 -> stringResource(R.string.notifications_time_now)
        minutes < MINUTES_PER_HOUR -> pluralStringResource(
            R.plurals.notifications_time_minutes,
            minutes.toInt(),
            minutes.toInt(),
        )
        minutes < MINUTES_PER_DAY -> pluralStringResource(
            R.plurals.notifications_time_hours,
            (minutes / MINUTES_PER_HOUR).toInt(),
            (minutes / MINUTES_PER_HOUR).toInt(),
        )
        minutes < MINUTES_PER_WEEK -> pluralStringResource(
            R.plurals.notifications_time_days,
            (minutes / MINUTES_PER_DAY).toInt(),
            (minutes / MINUTES_PER_DAY).toInt(),
        )
        else -> ABSOLUTE_DATE_FORMATTER.format(
            Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate(),
        )
    }
}

private val ABSOLUTE_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
private const val MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY

enum class NotificationDayGroup { TODAY, YESTERDAY, THIS_WEEK, OLDER }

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
