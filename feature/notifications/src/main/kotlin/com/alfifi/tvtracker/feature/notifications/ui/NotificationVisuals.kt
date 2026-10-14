@file:Suppress("TooManyFunctions") // small visual mappers, one branch per enum entry.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Recommend
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.NotificationChannel
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.feature.notifications.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Icon of a delivery channel. */
fun NotificationChannel.icon(): ImageVector = when (this) {
    NotificationChannel.EPISODES -> Icons.Filled.Tv
    NotificationChannel.RECOMMENDATIONS -> Icons.Filled.Recommend
    NotificationChannel.TRENDING -> Icons.Filled.TrendingUp
}

/** Accent colour of a delivery channel (kept inside the Material palette). */
@Composable
fun NotificationChannel.tint(): Color = when (this) {
    NotificationChannel.EPISODES -> MaterialTheme.colorScheme.primary
    NotificationChannel.RECOMMENDATIONS -> MaterialTheme.colorScheme.tertiary
    NotificationChannel.TRENDING -> MaterialTheme.colorScheme.secondary
}

/** Human label of an event type, used by the settings switches. */
@Composable
fun NotificationType.label(): String = when (this) {
    NotificationType.NEW_SEASON -> stringResource(R.string.notification_type_new_season)
    NotificationType.NEW_EPISODES -> stringResource(R.string.notification_type_new_episodes)
    NotificationType.SEASON_COMPLETE -> stringResource(R.string.notification_type_season_complete)
    NotificationType.COUNTDOWN -> stringResource(R.string.notification_type_countdown)
    NotificationType.PASSIVE_WATCHED -> stringResource(R.string.notification_type_passive_watched)
    NotificationType.FAVORITE_PEOPLE -> stringResource(R.string.notification_type_favorite_people)
    NotificationType.RECOMMENDATION -> stringResource(R.string.notification_type_recommendation)
    NotificationType.DAILY_DISCOVERY -> stringResource(R.string.notification_type_daily_discovery)
    NotificationType.TRENDING -> stringResource(R.string.notification_type_trending)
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
        else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
private const val MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY
