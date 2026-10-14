@file:Suppress("TooManyFunctions") // one small section per settings concern.

package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MAX_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.MIN_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.feature.notifications.R
import com.alfifi.tvtracker.feature.notifications.SETTINGS_TYPES
import kotlin.math.roundToInt

/**
 * The settings section of the notification centre: the master switch, the per-type switches, the
 * periodic-check interval and the plain-language Doze note the plan asks for.
 */
@Composable
internal fun NotificationSettingsCard(
    settings: NotificationSettings,
    onEnableChange: (Boolean) -> Unit,
    onToggleType: (NotificationType, Boolean) -> Unit,
    onIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MasterSwitch(settings = settings, onEnableChange = onEnableChange)
            TypesSection(settings = settings, onToggleType = onToggleType)
            IntervalSection(settings = settings, onIntervalChange = onIntervalChange)
            DozeNote()
        }
    }
}

@Composable
private fun MasterSwitch(
    settings: NotificationSettings,
    onEnableChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.notifications_settings_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = settings.enabled, onCheckedChange = onEnableChange)
        }
        Text(
            text = stringResource(R.string.notifications_settings_enabled_desc),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TypesSection(
    settings: NotificationSettings,
    onToggleType: (NotificationType, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val enabledTypes = SETTINGS_TYPES.count { settings.types[it] != false }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider()
        TextButton(onClick = { expanded = !expanded }) {
            Text(
                text = if (expanded) {
                    stringResource(R.string.notifications_settings_types_hide)
                } else {
                    stringResource(
                        R.string.notifications_settings_types_show,
                        enabledTypes,
                        SETTINGS_TYPES.size,
                    )
                },
            )
        }
        if (expanded) {
            SETTINGS_TYPES.forEach { type ->
                TypeRow(type = type, settings = settings, onToggleType = onToggleType)
            }
        }
    }
}

@Composable
private fun IntervalSection(
    settings: NotificationSettings,
    onIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var interval by remember(settings.checkIntervalHours) {
        mutableFloatStateOf(settings.checkIntervalHours.toFloat())
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Text(
            text = stringResource(R.string.notifications_settings_interval),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(
                R.string.notifications_settings_interval_value,
                settings.checkIntervalHours,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = interval,
            onValueChange = { interval = it },
            onValueChangeFinished = { onIntervalChange(interval.roundToInt()) },
            valueRange = MIN_CHECK_INTERVAL_HOURS.toFloat()..MAX_CHECK_INTERVAL_HOURS.toFloat(),
            steps = MAX_CHECK_INTERVAL_HOURS - MIN_CHECK_INTERVAL_HOURS - 1,
            enabled = settings.enabled,
        )
        Text(
            text = stringResource(
                R.string.notifications_settings_interval_hint,
                MIN_CHECK_INTERVAL_HOURS,
                MAX_CHECK_INTERVAL_HOURS,
            ),
            style = MaterialTheme.typography.labelSmall,
        )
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

@Composable
private fun TypeRow(
    type: NotificationType,
    settings: NotificationSettings,
    onToggleType: (NotificationType, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = type.label(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = settings.types[type] ?: true,
            onCheckedChange = { enabled -> onToggleType(type, enabled) },
            enabled = settings.enabled,
        )
    }
}
