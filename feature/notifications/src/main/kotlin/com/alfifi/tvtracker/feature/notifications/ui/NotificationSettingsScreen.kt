@file:Suppress("TooManyFunctions") // one small section per settings concern.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.formatShortDate
import com.alfifi.tvtracker.core.domain.notification.MAX_DAILY_LIMIT
import com.alfifi.tvtracker.core.domain.notification.MAX_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.MIN_DAILY_LIMIT
import com.alfifi.tvtracker.core.domain.notification.MIN_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.alfifi.tvtracker.core.domain.notification.SETTINGS_KINDS
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState
import com.alfifi.tvtracker.feature.notifications.R
import java.util.Locale

/**
 * The notification settings screen: master switch, event types, quiet hours, limits, the test
 * button, followed works and the battery note — one section per concern, in that order.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationSettingsContent(
    state: NotificationsUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onToggleKind: (NotificationKind, Boolean) -> Unit,
    onQuietToggle: (Boolean) -> Unit,
    onQuietStartMinute: (Int) -> Unit,
    onQuietEndMinute: (Int) -> Unit,
    onDailyLimitChange: (Int) -> Unit,
    onScanIntervalChange: (Int) -> Unit,
    onSendTest: () -> Unit,
    onMuteSubscription: (NotificationSubscription, Boolean) -> Unit,
    onUnfollow: (NotificationSubscription) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { SettingsTopBar(onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = TvSpacing.md,
                end = TvSpacing.md,
                top = TvSpacing.xs,
                bottom = TvSpacing.lg
            ),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            item(key = KEY_MASTER) {
                MasterSection(preferences = state.preferences, onEnabledChange = onEnabledChange)
            }
            item(key = KEY_KINDS) {
                KindsSection(preferences = state.preferences, onToggleKind = onToggleKind)
            }
            item(key = KEY_QUIET) {
                QuietSection(
                    preferences = state.preferences,
                    onQuietToggle = onQuietToggle,
                    onQuietStartMinute = onQuietStartMinute,
                    onQuietEndMinute = onQuietEndMinute,
                )
            }
            item(key = KEY_LIMITS) {
                LimitsSection(
                    preferences = state.preferences,
                    onDailyLimitChange = onDailyLimitChange,
                    onScanIntervalChange = onScanIntervalChange,
                )
            }
            item(key = KEY_TEST) {
                TestSection(
                    sendingTest = state.sendingTest,
                    enabled = state.preferences.enabled,
                    onSendTest = onSendTest,
                )
            }
            item(key = KEY_FOLLOWED) {
                FollowedSection(
                    subscriptions = state.subscriptions,
                    enabled = state.preferences.enabled,
                    onMuteSubscription = onMuteSubscription,
                    onUnfollow = onUnfollow,
                )
            }
            item(key = KEY_BATTERY) { BatterySection() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    TopAppBar(
        modifier = modifier,
        title = { Text(text = stringResource(R.string.notifications_settings_screen_title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.notifications_back),
                )
            }
        },
    )
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun MasterSection(
    preferences: NotificationPreferences,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = stringResource(R.string.notifications_settings_master),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.notifications_settings_enabled_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TvSwitch(checked = preferences.enabled, onCheckedChange = onEnabledChange)
        }
    }
}

@Composable
private fun KindsSection(
    preferences: NotificationPreferences,
    onToggleKind: (NotificationKind, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = stringResource(R.string.notifications_settings_events),
        modifier = modifier,
    ) {
        SETTINGS_KINDS.forEachIndexed { index, kind ->
            if (index > 0) HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = kind.label(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TvSwitch(
                    checked = preferences.kinds[kind] ?: kind.defaultEnabled,
                    onCheckedChange = { enabled -> onToggleKind(kind, enabled) },
                    enabled = preferences.enabled,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietSection(
    preferences: NotificationPreferences,
    onQuietToggle: (Boolean) -> Unit,
    onQuietStartMinute: (Int) -> Unit,
    onQuietEndMinute: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val quiet = preferences.quietHours
    var picking by remember { mutableStateOf<QuietTarget?>(null) }

    SectionCard(
        title = stringResource(R.string.notifications_settings_quiet),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.notifications_settings_quiet_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TvSwitch(
                checked = quiet.enabled,
                onCheckedChange = onQuietToggle,
                enabled = preferences.enabled,
            )
        }
        if (quiet.enabled) {
            QuietWindowRow(
                startMinute = quiet.startMinute,
                endMinute = quiet.endMinute,
                enabled = preferences.enabled,
                onPickStart = { picking = QuietTarget.START },
                onPickEnd = { picking = QuietTarget.END },
            )
        }
    }

    picking?.let { target ->
        val initialMinute = if (target == QuietTarget.START) quiet.startMinute else quiet.endMinute
        key(target) {
            QuietTimeDialog(
                initialMinute = initialMinute,
                onDismiss = { picking = null },
                onConfirm = { minute ->
                    picking = null
                    if (target == QuietTarget.START) onQuietStartMinute(minute) else onQuietEndMinute(minute)
                },
            )
        }
    }
}

@Composable
private fun QuietWindowRow(
    startMinute: Int,
    endMinute: Int,
    enabled: Boolean,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ClockField(
            label = stringResource(R.string.notifications_settings_quiet_start),
            minuteOfDay = startMinute,
            enabled = enabled,
            onClick = onPickStart,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = stringResource(
                R.string.notifications_settings_quiet_window,
                clockLabel(startMinute),
                clockLabel(endMinute),
            ),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ClockField(
            label = stringResource(R.string.notifications_settings_quiet_end),
            minuteOfDay = endMinute,
            enabled = enabled,
            onClick = onPickEnd,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ClockField(
    label: String,
    minuteOfDay: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onClick, enabled = enabled) {
            Text(text = clockLabel(minuteOfDay), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietTimeDialog(
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialMinute / MINUTES_PER_HOUR,
        initialMinute = initialMinute % MINUTES_PER_HOUR,
        is24Hour = true,
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.notifications_settings_quiet)) },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(pickerState.hour * MINUTES_PER_HOUR + pickerState.minute) },
            ) {
                Text(text = stringResource(R.string.notifications_settings_time_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.notifications_cancel))
            }
        },
    ) {
        TimePicker(state = pickerState)
    }
}

@Composable
private fun LimitsSection(
    preferences: NotificationPreferences,
    onDailyLimitChange: (Int) -> Unit,
    onScanIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = stringResource(R.string.notifications_settings_limits),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = pluralStringResource(
                    R.plurals.notifications_settings_daily_limit,
                    preferences.dailyLimit,
                    preferences.dailyLimit,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Stepper(
                value = preferences.dailyLimit,
                range = MIN_DAILY_LIMIT..MAX_DAILY_LIMIT,
                enabled = preferences.enabled,
                onValueChange = onDailyLimitChange,
            )
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = pluralStringResource(
                    R.plurals.notifications_settings_scan_interval,
                    preferences.scanIntervalHours,
                    preferences.scanIntervalHours,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Stepper(
                value = preferences.scanIntervalHours,
                range = MIN_SCAN_INTERVAL_HOURS..MAX_SCAN_INTERVAL_HOURS,
                enabled = preferences.enabled,
                onValueChange = onScanIntervalChange,
            )
        }
    }
}

@Composable
private fun Stepper(
    value: Int,
    range: IntRange,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { onValueChange(value - 1) },
            enabled = enabled && value > range.first,
        ) {
            Icon(
                imageVector = Icons.Filled.Remove,
                contentDescription = stringResource(R.string.notifications_settings_decrease),
            )
        }
        Text(text = value.toString(), style = MaterialTheme.typography.titleMedium)
        IconButton(
            onClick = { onValueChange(value + 1) },
            enabled = enabled && value < range.last,
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.notifications_settings_increase),
            )
        }
    }
}

@Composable
private fun TestSection(
    sendingTest: Boolean,
    enabled: Boolean,
    onSendTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = stringResource(R.string.notifications_settings_test_title),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.notifications_settings_test_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (sendingTest) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            } else {
                OutlinedButton(onClick = onSendTest, enabled = enabled) {
                    Text(text = stringResource(R.string.notifications_settings_test_action))
                }
            }
        }
    }
}

@Composable
private fun FollowedSection(
    subscriptions: List<NotificationSubscription>,
    enabled: Boolean,
    onMuteSubscription: (NotificationSubscription, Boolean) -> Unit,
    onUnfollow: (NotificationSubscription) -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        // The count belongs to the title: as a bare number in the card's trailing slot it floated
        // on a line of its own with nothing saying what it counted.
        title = if (subscriptions.isEmpty()) {
            stringResource(R.string.notifications_settings_followed)
        } else {
            stringResource(R.string.notifications_settings_followed_count, subscriptions.size)
        },
        modifier = modifier,
    ) {
        if (subscriptions.isEmpty()) {
            TvStateSection(
                icon = Icons.Outlined.NotificationsNone,
                title = stringResource(R.string.notifications_settings_followed_empty),
                description = stringResource(R.string.notifications_settings_followed_empty_desc),
                modifier = Modifier.fillMaxWidth().padding(vertical = TvSpacing.xs),
            )
        } else {
            subscriptions.forEachIndexed { index, subscription ->
                if (index > 0) HorizontalDivider()
                SubscriptionRow(
                    subscription = subscription,
                    enabled = enabled,
                    onMuteChange = { muted -> onMuteSubscription(subscription, muted) },
                    onUnfollow = { onUnfollow(subscription) },
                )
            }
        }
    }
}

@Composable
private fun SubscriptionRow(
    subscription: NotificationSubscription,
    enabled: Boolean,
    onMuteChange: (Boolean) -> Unit,
    onUnfollow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            CoilAsyncPoster(
                path = subscription.posterPath,
                contentDescription = null,
                mediaType = subscription.mediaType,
                mediaId = subscription.mediaId,
                modifier = Modifier.size(width = 44.dp, height = 64.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = subscription.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val nextAir = subscription.nextAirAt?.let { formatShortDate(it) }
                if (nextAir != null) {
                    Text(
                        text = stringResource(R.string.notifications_settings_followed_next, nextAir),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TvSwitch(
                checked = !subscription.isMuted(),
                onCheckedChange = { checked -> onMuteChange(!checked) },
                enabled = enabled,
            )
        }
        // Under the title, not under the switch: a destructive text action under a toggle reads
        // as that toggle's label.
        TextButton(
            onClick = onUnfollow,
            modifier = Modifier
                .align(Alignment.Start)
                .padding(start = SUBSCRIPTION_ACTION_INSET),
        ) {
            Text(text = stringResource(R.string.notifications_settings_unfollow))
        }
    }
}

@Composable
private fun BatterySection(modifier: Modifier = Modifier) {
    SectionCard(
        title = stringResource(R.string.notifications_settings_doze_title),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.notifications_settings_doze_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A title is muted only when all three alert families are off. */
private fun NotificationSubscription.isMuted(): Boolean =
    !notifyEpisodes && !notifyPremieres && !notifyUpcoming

private enum class QuietTarget { START, END }

private fun clockLabel(minuteOfDay: Int): String {
    val minute = minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)
    return String.format(Locale.US, "%02d:%02d", minute / MINUTES_PER_HOUR, minute % MINUTES_PER_HOUR)
}

private const val MINUTES_PER_HOUR = 60
private const val LAST_MINUTE_OF_DAY = 24 * MINUTES_PER_HOUR - 1
private const val KEY_MASTER = "master"
private const val KEY_KINDS = "kinds"
private const val KEY_QUIET = "quiet"
private const val KEY_LIMITS = "limits"
private const val KEY_TEST = "test"
private const val KEY_FOLLOWED = "followed"
private const val KEY_BATTERY = "battery"

/** Width of the poster column: the unfollow action lines up with the title above it. */
private val SUBSCRIPTION_ACTION_INSET = 68.dp
