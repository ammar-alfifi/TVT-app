@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.domain.format.formatShortDateTime
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.zaki.dynamic.core.LocalThemeController
import com.zaki.dynamic.core.model.ThemeMode

@Composable
internal fun AppearanceSection(actions: SettingsActions) {
    val controller = LocalThemeController.current.controller
    val themeState by controller.state.collectAsStateWithLifecycle()
    val families = remember { controller.getAvailableThemeFamilies() }
    val currentFamily = families.familyOf(themeState.resolved.id)

    SettingsCard(title = stringResource(R.string.settings_appearance)) {
        OutlinedButton(
            onClick = actions.onOpenThemePicker,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.settings_change_theme))
        }
        Text(
            // Both halves of the choice: the caption named the palette only, so a user who had
            // just switched to dark still read «ألوان النظام» and saw nothing change.
            text = stringResource(
                R.string.settings_current_theme,
                listOfNotNull(
                    themeState.selection.mode.label(),
                    currentFamily?.let { themeFamilyName(it) } ?: themeState.resolved.displayName,
                ).joinToString(THEME_SUMMARY_SEPARATOR),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun LanguageSection(preferences: AppPreferences, actions: SettingsActions) {
    val arabicLabel = stringResource(R.string.settings_arabic)
    val englishLabel = stringResource(R.string.settings_english)
    val languageOptions = listOf(arabicLabel to LANGUAGE_AR, englishLabel to LANGUAGE_EN)
    SettingsCard(title = stringResource(R.string.settings_language)) {
        Text(stringResource(R.string.settings_app_language), style = MaterialTheme.typography.bodyMedium)
        ChoiceRow(
            options = listOf(
                stringResource(R.string.settings_language_system) to AppPreferences.SYSTEM_LANGUAGE,
            ) + languageOptions,
            selected = preferences.languageTag,
            onSelect = actions.onAppLanguage,
        )
        Text(
            text = stringResource(R.string.settings_title_language),
            style = MaterialTheme.typography.bodyMedium,
        )
        ChoiceRow(
            options = languageOptions,
            selected = preferences.titleLanguage,
            onSelect = actions.onTitleLanguage,
        )
        Text(
            text = stringResource(R.string.settings_poster_language),
            style = MaterialTheme.typography.bodyMedium,
        )
        ChoiceRow(
            options = languageOptions,
            selected = preferences.posterLanguage,
            onSelect = actions.onPosterLanguage,
        )
    }
}

@Composable
internal fun WatchingSection(preferences: AppPreferences, actions: SettingsActions) {
    SettingsCard(title = stringResource(R.string.settings_watching)) {
        SwitchRow(
            title = stringResource(R.string.settings_episode_prompt),
            subtitle = stringResource(R.string.settings_episode_prompt_hint),
            checked = preferences.episodeRatingPrompt,
            onCheckedChange = actions.onEpisodeRatingPrompt,
        )
        SwitchRow(
            title = stringResource(R.string.settings_spoiler_protection),
            subtitle = stringResource(R.string.settings_spoiler_protection_hint),
            checked = preferences.spoilerProtection,
            onCheckedChange = actions.onSpoilerProtection,
        )
    }
}

@Composable
@Suppress("LongMethod")
internal fun CloudSection(state: SettingsUiState, actions: SettingsActions) {
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    SettingsCard(title = stringResource(R.string.settings_cloud)) {
        NavigationRow(
            title = stringResource(R.string.settings_cloud_open),
            subtitle = state.session?.takeIf { it.isConfigured }?.let { session ->
                stringResource(
                    R.string.settings_cloud_linked,
                    session.accountLabel.ifBlank { "Google Drive" },
                )
            } ?: stringResource(R.string.settings_cloud_unlinked),
            onClick = actions.onOpenCloudAccount,
        )
        Text(
            text = state.lastBackupAt?.let { stamp ->
                stringResource(R.string.settings_cloud_last_backup, formatShortDateTime(stamp))
            } ?: stringResource(R.string.settings_cloud_never),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.linked) {
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                    OutlinedButton(onClick = actions.onBackup, enabled = !state.busy) {
                        Text(stringResource(R.string.settings_backup_now))
                    }
                    OutlinedButton(onClick = { confirmRestore = true }, enabled = !state.busy) {
                        Text(stringResource(R.string.settings_restore))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                    TextButton(onClick = actions.onSignOut, enabled = !state.busy) {
                        Text(stringResource(R.string.settings_sign_out))
                    }
                    TextButton(onClick = { confirmDelete = true }, enabled = !state.busy) {
                        Text(
                            text = stringResource(R.string.settings_delete_backups),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.settings_restore_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (confirmRestore) {
                AlertDialog(
                    onDismissRequest = { confirmRestore = false },
                    title = { Text(stringResource(R.string.settings_restore_confirm_title)) },
                    text = { Text(stringResource(R.string.settings_restore_confirm_body)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmRestore = false
                                actions.onRestore()
                            },
                        ) {
                            Text(stringResource(R.string.settings_restore))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmRestore = false }) {
                            Text(stringResource(R.string.settings_cancel))
                        }
                    },
                )
            }
            if (confirmDelete) {
                AlertDialog(
                    onDismissRequest = { confirmDelete = false },
                    title = { Text(stringResource(R.string.settings_delete_confirm_title)) },
                    text = { Text(stringResource(R.string.settings_delete_confirm_body)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmDelete = false
                                actions.onDeleteDriveBackups()
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_delete_backups),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDelete = false }) {
                            Text(stringResource(R.string.settings_cancel))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun DataSection(actions: SettingsActions, busy: Boolean) {
    SettingsCard(title = stringResource(R.string.settings_data)) {
        NavigationRow(
            title = stringResource(R.string.settings_export),
            subtitle = stringResource(R.string.settings_export_hint),
            onClick = actions.onExport,
            enabled = !busy,
        )
        NavigationRow(
            title = stringResource(R.string.settings_import),
            subtitle = stringResource(R.string.settings_import_hint),
            onClick = actions.onImport,
            enabled = !busy,
        )
    }
}

@Composable
internal fun AboutSection(version: String) {
    SettingsCard(title = stringResource(R.string.settings_about)) {
        Text(
            text = stringResource(R.string.settings_version, version),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun SettingsCard(title: String, content: @Composable () -> Unit) {
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun <T> ChoiceRow(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    TvSegmentedControl(
        labels = options.map { (label, _) -> label },
        selectedIndex = options.indexOfFirst { (_, value) -> value == selected },
        onSelect = { index -> onSelect(options[index].second) },
        minTouchTarget = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    // The whole row toggles (the switch itself is handler-less): tapping the label used to do
    // nothing, which read as a dead setting row.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TvSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun NavigationRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = TvSpacing.xxs),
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
        Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** Skeletons for the preference-backed cards while the stored pair has not arrived yet. */
@Composable
internal fun LanguageSectionSkeleton() {
    val line = with(LocalDensity.current) {
        MaterialTheme.typography.bodyMedium.lineHeight.toDp()
    }
    SettingsCard(title = stringResource(R.string.settings_language)) {
        repeat(3) {
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.34f)
                        .height(line)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(MaterialTheme.shapes.large),
                )
            }
        }
    }
}

@Composable
internal fun WatchingSectionSkeleton() {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    SettingsCard(title = stringResource(R.string.settings_watching)) {
        repeat(2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = TvSpacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.46f)
                            .height(titleLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(bodyLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
                ShimmerBox(
                    modifier = Modifier
                        .width(52.dp)
                        .height(32.dp)
                        .clip(MaterialTheme.shapes.extraLarge),
                )
            }
        }
    }
}

@Composable
internal fun CloudSectionSkeleton() {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    SettingsCard(title = stringResource(R.string.settings_cloud)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = TvSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.44f)
                        .height(titleLine)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(bodyLine)
                        .clip(MaterialTheme.shapes.small),
                )
            }
            ShimmerBox(
                modifier = Modifier
                    .size(24.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        }
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.52f)
                .height(bodyLine)
                .clip(MaterialTheme.shapes.small),
        )
    }
}

/** The mode as the user reads it in the picker, never a raw enum name. */
@Composable
private fun ThemeMode.label(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.theme_mode_system
        ThemeMode.LIGHT -> R.string.theme_mode_light
        ThemeMode.DARK -> R.string.theme_mode_dark
    },
)

/** «داكن · ألوان النظام» — the mode first, because it is the half the label used to hide. */
private const val THEME_SUMMARY_SEPARATOR = " \u00b7 "

private const val LANGUAGE_AR = "ar"
private const val LANGUAGE_EN = "en"
