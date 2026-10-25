package com.alfifi.tvtracker.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun AppearanceSection(state: SettingsUiState, actions: SettingsActions) {
    SettingsCard(title = stringResource(R.string.settings_appearance)) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyMedium)
        ChoiceRow(
            options = listOf(
                stringResource(R.string.settings_theme_system) to AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                stringResource(R.string.settings_theme_light) to AppCompatDelegate.MODE_NIGHT_NO,
                stringResource(R.string.settings_theme_dark) to AppCompatDelegate.MODE_NIGHT_YES,
            ),
            selected = state.themeMode,
            onSelect = actions.onThemeMode,
        )
        Text(
            text = stringResource(R.string.settings_rating_scale),
            style = MaterialTheme.typography.bodyMedium,
        )
        ChoiceRow(
            options = listOf(
                stringResource(R.string.settings_rating_scale_ten) to 10,
                stringResource(R.string.settings_rating_scale_five) to 5,
            ),
            selected = state.preferences.ratingScale,
            onSelect = actions.onRatingScale,
        )
        Text(
            text = stringResource(R.string.settings_rating_scale_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ToggleRow(
            title = stringResource(R.string.settings_dynamic_color),
            subtitle = stringResource(R.string.settings_dynamic_color_hint),
            checked = state.preferences.dynamicColor,
            onCheckedChange = actions.onDynamicColor,
        )
        ToggleRow(
            title = stringResource(R.string.settings_reduce_motion),
            subtitle = stringResource(R.string.settings_reduce_motion_hint),
            checked = state.preferences.reduceMotion,
            onCheckedChange = actions.onReduceMotion,
        )
    }
}

@Composable
internal fun LanguageSection(preferences: AppPreferences, actions: SettingsActions) {
    SettingsCard(title = stringResource(R.string.settings_language)) {
        Text(stringResource(R.string.settings_app_language), style = MaterialTheme.typography.bodyMedium)
        ChoiceRow(
            options = listOf(
                stringResource(R.string.settings_language_system) to AppPreferences.SYSTEM_LANGUAGE,
                stringResource(R.string.settings_arabic) to LANGUAGE_AR,
                stringResource(R.string.settings_english) to LANGUAGE_EN,
            ),
            selected = preferences.languageTag,
            onSelect = actions.onAppLanguage,
        )
        Text(
            text = stringResource(R.string.settings_title_language),
            style = MaterialTheme.typography.bodyMedium,
        )
        ChoiceRow(
            options = listOf(
                stringResource(R.string.settings_arabic) to LANGUAGE_AR,
                stringResource(R.string.settings_english) to LANGUAGE_EN,
            ),
            selected = preferences.titleLanguage,
            onSelect = actions.onTitleLanguage,
        )
        Text(
            text = stringResource(R.string.settings_poster_language),
            style = MaterialTheme.typography.bodyMedium,
        )
        ChoiceRow(
            options = listOf(
                stringResource(R.string.settings_arabic) to LANGUAGE_AR,
                stringResource(R.string.settings_english) to LANGUAGE_EN,
            ),
            selected = preferences.posterLanguage,
            onSelect = actions.onPosterLanguage,
        )
    }
}

@Composable
internal fun CloudSection(state: SettingsUiState, actions: SettingsActions) {
    SettingsCard(title = stringResource(R.string.settings_cloud)) {
        Text(
            text = state.session?.let { session ->
                stringResource(R.string.settings_cloud_linked, session.username)
            } ?: stringResource(R.string.settings_cloud_unlinked),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = state.lastBackupAt?.let { stamp ->
                stringResource(R.string.settings_cloud_last_backup, formatStamp(stamp))
            } ?: stringResource(R.string.settings_cloud_never),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.linked) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = actions.onBackup, enabled = !state.busy) {
                    Text(stringResource(R.string.settings_backup_now))
                }
                OutlinedButton(onClick = actions.onRestore, enabled = !state.busy) {
                    Text(stringResource(R.string.settings_restore))
                }
                TextButton(onClick = actions.onSignOut, enabled = !state.busy) {
                    Text(stringResource(R.string.settings_sign_out))
                }
            }
        }
    }
}

@Composable
internal fun DataSection(actions: SettingsActions) {
    SettingsCard(title = stringResource(R.string.settings_data)) {
        NavigationRow(
            title = stringResource(R.string.settings_export),
            subtitle = stringResource(R.string.settings_export_hint),
            onClick = actions.onExport,
        )
        NavigationRow(
            title = stringResource(R.string.settings_clear_cache),
            subtitle = null,
            onClick = actions.onClearCache,
        )
        NavigationRow(
            title = stringResource(R.string.settings_wipe),
            subtitle = stringResource(R.string.settings_wipe_hint),
            onClick = actions.onRequestWipe,
        )
    }
}

@Composable
internal fun AboutSection(version: String, onOpenPrivacy: () -> Unit) {
    SettingsCard(title = stringResource(R.string.settings_about)) {
        Text(
            text = stringResource(R.string.settings_version, version),
            style = MaterialTheme.typography.bodyMedium,
        )
        NavigationRow(
            title = stringResource(R.string.settings_privacy),
            subtitle = null,
            onClick = onOpenPrivacy,
        )
    }
}

@Composable
internal fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceRow(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (label, value) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(label)
            }
        }
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun NavigationRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onClick) {
            Icon(Icons.Filled.ChevronRight, contentDescription = title)
        }
    }
}

private fun formatStamp(millis: Long): String = STAMP_FORMAT.format(
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()),
)

private const val LANGUAGE_AR = "ar"
private const val LANGUAGE_EN = "en"
private val STAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
