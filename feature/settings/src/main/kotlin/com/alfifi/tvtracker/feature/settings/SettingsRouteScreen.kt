package com.alfifi.tvtracker.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Entry point: binds the state holder to the screen. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onOpenNotifications) {
        SettingsActions(
            onBack = onBack,
            onOpenNotifications = onOpenNotifications,
            onThemeMode = viewModel::setThemeMode,
            onDynamicColor = viewModel::setDynamicColor,
            onReduceMotion = viewModel::setReduceMotion,
            onRatingScale = viewModel::setRatingScale,
            onAppLanguage = viewModel::setAppLanguage,
            onTitleLanguage = viewModel::setTitleLanguage,
            onPosterLanguage = viewModel::setPosterLanguage,
            onBackup = viewModel::backupNow,
            onRestore = viewModel::restore,
            onSignOut = viewModel::signOut,
            onExport = viewModel::exportJson,
            onClearCache = viewModel::clearImageCache,
            onRequestWipe = viewModel::requestWipe,
            onCancelWipe = viewModel::cancelWipe,
            onConfirmWipe = viewModel::confirmWipe,
            onOpenPrivacy = viewModel::openPrivacy,
            onClosePrivacy = viewModel::closePrivacy,
            onDismissMessage = viewModel::dismissMessage,
        )
    }

    SettingsScreen(state = state, actions = actions, modifier = modifier)
}

/** Every callback, bundled so the section composables stay readable. */
class SettingsActions(
    val onBack: () -> Unit,
    val onOpenNotifications: () -> Unit,
    val onThemeMode: (Int) -> Unit,
    val onDynamicColor: (Boolean) -> Unit,
    val onReduceMotion: (Boolean) -> Unit,
    val onRatingScale: (Int) -> Unit,
    val onAppLanguage: (String) -> Unit,
    val onTitleLanguage: (String) -> Unit,
    val onPosterLanguage: (String) -> Unit,
    val onBackup: () -> Unit,
    val onRestore: () -> Unit,
    val onSignOut: () -> Unit,
    val onExport: () -> Unit,
    val onClearCache: () -> Unit,
    val onRequestWipe: () -> Unit,
    val onCancelWipe: () -> Unit,
    val onConfirmWipe: () -> Unit,
    val onOpenPrivacy: () -> Unit,
    val onClosePrivacy: () -> Unit,
    val onDismissMessage: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val message = messageText(state.message)
    LaunchedEffect(state.message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            actions.onDismissMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "appearance") { AppearanceSection(state = state, actions = actions) }
            item(key = "language") { LanguageSection(preferences = state.preferences, actions = actions) }
            item(key = "notifications") {
                NavigationRow(
                    title = stringResource(R.string.settings_notifications),
                    subtitle = stringResource(R.string.settings_notifications_hint),
                    onClick = actions.onOpenNotifications,
                )
            }
            item(key = "cloud") { CloudSection(state = state, actions = actions) }
            item(key = "data") { DataSection(actions = actions) }
            item(key = "about") {
                AboutSection(version = state.appVersion, onOpenPrivacy = actions.onOpenPrivacy)
            }
        }
    }

    if (state.confirmingWipe) {
        WipeDialog(onCancel = actions.onCancelWipe, onConfirm = actions.onConfirmWipe)
    }
    if (state.privacyOpen) {
        PrivacyDialog(onClose = actions.onClosePrivacy)
    }
}

@Composable
private fun WipeDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.settings_wipe_confirm_title)) },
        text = { Text(stringResource(R.string.settings_wipe_confirm_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.settings_wipe_confirm_action),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
private fun PrivacyDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings_privacy)) },
        text = { Text(stringResource(R.string.settings_privacy_body)) },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

/** One line per outcome; the screen never reads a repository message directly. */
@Composable
private fun messageText(message: SettingsMessage?): String? = when (message) {
    SettingsMessage.Exported -> stringResource(R.string.settings_exported)
    SettingsMessage.ExportEmpty -> stringResource(R.string.settings_export_empty)
    SettingsMessage.BackedUp -> stringResource(R.string.settings_backed_up)
    SettingsMessage.CacheCleared -> stringResource(R.string.settings_cache_cleared)
    SettingsMessage.Wiped -> stringResource(R.string.settings_wiped)
    SettingsMessage.Failed -> stringResource(R.string.settings_failed)
    is SettingsMessage.Restored -> {
        stringResource(R.string.settings_restored, message.lists, message.items)
    }

    null -> null
}
