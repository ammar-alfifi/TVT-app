@file:Suppress("TooManyFunctions") // one small section per settings concern.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.notification.MAX_DAILY_LIMIT
import com.alfifi.tvtracker.core.domain.notification.MAX_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.MIN_DAILY_LIMIT
import com.alfifi.tvtracker.core.domain.notification.MIN_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.SETTINGS_KINDS
import com.alfifi.tvtracker.feature.notifications.R
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun NotificationSettingsCard(
    preferences: NotificationPreferences,
    subscriptionCount: Int,
    sendingTest: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onToggleKind: (NotificationKind, Boolean) -> Unit,
    onQuietToggle: (Boolean) -> Unit,
    onQuietStartHour: (Int) -> Unit,
    onQuietEndHour: (Int) -> Unit,
    onDailyLimitChange: (Int) -> Unit,
    onScanIntervalChange: (Int) -> Unit,
    onSendTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MasterSwitch(preferences = preferences, onEnabledChange = onEnabledChange)
            if (subscriptionCount > 0) {
                Text(
                    text = stringResource(R.string.notifications_settings_subscriptions, subscriptionCount),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            KindsSection(preferences = preferences, onToggleKind = onToggleKind)
            QuietSection(
                preferences = preferences,
                onQuietToggle = onQuietToggle,
                onQuietStartHour = onQuietStartHour,
                onQuietEndHour = onQuietEndHour,
            )
            LimitsSection(
                preferences = preferences,
                onDailyLimitChange = onDailyLimitChange,
                onScanIntervalChange = onScanIntervalChange,
            )
            HorizontalDivider()
            TestSection(sendingTest = sendingTest, enabled = preferences.enabled, onSendTest = onSendTest)
            DozeNote()
        }
    }
}

@Composable
private fun MasterSwitch(
    preferences: NotificationPreferences,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.notifications_settings_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.notifications_settings_enabled_desc),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(checked = preferences.enabled, onCheckedChange = onEnabledChange)
    }
}

@Composable
private fun KindsSection(
    preferences: NotificationPreferences,
    onToggleKind: (NotificationKind, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val enabledCount = SETTINGS_KINDS.count { preferences.kinds[it] == true }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        TextButton(onClick = { expanded = !expanded }) {
            Text(
                text = stringResource(
                    R.string.notifications_settings_kinds_show,
                    enabledCount,
                    SETTINGS_KINDS.size,
                ),
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
            )
        }
        if (expanded) {
            SETTINGS_KINDS.forEach { kind ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = kind.label(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = preferences.kinds[kind] ?: kind.defaultEnabled,
                        onCheckedChange = { enabled -> onToggleKind(kind, enabled) },
                        enabled = preferences.enabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuietSection(
    preferences: NotificationPreferences,
    onQuietToggle: (Boolean) -> Unit,
    onQuietStartHour: (Int) -> Unit,
    onQuietEndHour: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val quiet = preferences.quietHours
    var start by remember(quiet.startMinute) {
        mutableFloatStateOf(quiet.startMinute / 60f)
    }
    var end by remember(quiet.endMinute) {
        mutableFloatStateOf(quiet.endMinute / 60f)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.notifications_settings_quiet),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.notifications_settings_quiet_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = quiet.enabled,
                onCheckedChange = onQuietToggle,
                enabled = preferences.enabled,
            )
        }
        if (quiet.enabled) {
            Text(
                text = stringResource(
                    R.string.notifications_settings_quiet_window,
                    clockLabel(start),
                    clockLabel(end),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            HourSlider(
                label = stringResource(R.string.notifications_settings_quiet_start),
                value = start,
                enabled = preferences.enabled,
                onValueChange = { start = it },
                onValueCommit = { onQuietStartHour(start.roundToInt()) },
            )
            HourSlider(
                label = stringResource(R.string.notifications_settings_quiet_end),
                value = end,
                enabled = preferences.enabled,
                onValueChange = { end = it },
                onValueCommit = { onQuietEndHour(end.roundToInt()) },
            )
        }
    }
}

@Composable
private fun HourSlider(
    label: String,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueCommit: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueCommit,
            valueRange = 0f..23f,
            steps = 22,
            enabled = enabled,
        )
    }
}

@Composable
private fun LimitsSection(
    preferences: NotificationPreferences,
    onDailyLimitChange: (Int) -> Unit,
    onScanIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var daily by remember(preferences.dailyLimit) { mutableFloatStateOf(preferences.dailyLimit.toFloat()) }
    var scan by remember(preferences.scanIntervalHours) {
        mutableFloatStateOf(preferences.scanIntervalHours.toFloat())
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Text(
            text = pluralStringResource(
                R.plurals.notifications_settings_daily_limit,
                preferences.dailyLimit,
                preferences.dailyLimit,
            ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = daily,
            onValueChange = { daily = it },
            onValueChangeFinished = { onDailyLimitChange(daily.roundToInt()) },
            valueRange = MIN_DAILY_LIMIT.toFloat()..MAX_DAILY_LIMIT.toFloat(),
            steps = MAX_DAILY_LIMIT - MIN_DAILY_LIMIT - 1,
            enabled = preferences.enabled,
        )
        Text(
            text = pluralStringResource(
                R.plurals.notifications_settings_scan_interval,
                preferences.scanIntervalHours,
                preferences.scanIntervalHours,
            ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = scan,
            onValueChange = { scan = it },
            onValueChangeFinished = { onScanIntervalChange(scan.roundToInt()) },
            valueRange = MIN_SCAN_INTERVAL_HOURS.toFloat()..MAX_SCAN_INTERVAL_HOURS.toFloat(),
            steps = MAX_SCAN_INTERVAL_HOURS - MIN_SCAN_INTERVAL_HOURS - 1,
            enabled = preferences.enabled,
        )
        Text(
            text = stringResource(R.string.notifications_settings_scan_hint),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun TestSection(
    sendingTest: Boolean,
    enabled: Boolean,
    onSendTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.notifications_settings_test_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.notifications_settings_test_desc),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (sendingTest) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        } else {
            OutlinedButton(onClick = onSendTest, enabled = enabled) {
                Text(text = stringResource(R.string.notifications_settings_test_action))
            }
        }
    }
}

@Composable
private fun DozeNote(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Text(
            text = stringResource(R.string.notifications_settings_doze_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.notifications_settings_doze_body),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun clockLabel(hour: Float): String {
    val value = hour.roundToInt().coerceIn(0, 23)
    return String.format(Locale.US, "%02d:00", value)
}
