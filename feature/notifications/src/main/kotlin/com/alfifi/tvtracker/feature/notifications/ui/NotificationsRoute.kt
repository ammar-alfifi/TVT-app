package com.alfifi.tvtracker.feature.notifications.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.notifications.NotificationPermissions
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationsMessage
import com.alfifi.tvtracker.feature.notifications.NotificationsViewModel
import com.alfifi.tvtracker.feature.notifications.R

/**
 * The notifications screen, in Trakt's shape: one master switch and one delivery time, and nothing
 * else. There is no inbox, no unread count and no per-type switch, because the app it mirrors has
 * none either — a release is announced once, at the moment the user chose.
 *
 * It is a page of preferences, so it is reached from Settings and never owned a tab of its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var permissionRefreshKey by remember { mutableIntStateOf(0) }
    val permissionGranted = remember(permissionRefreshKey) {
        NotificationPermissions.isGranted(context)
    }

    LaunchedEffect(permissionGranted) { viewModel.onPermissionResult(permissionGranted) }

    // Returning from system settings must refresh the banner without a recomposition guess.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionRefreshKey++
                // The exact-alarm permission may have been granted in system settings.
                viewModel.refreshExactAlarmState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { permissionRefreshKey++ }

    val messages = mapOf(
        NotificationsMessage.TestPosted to stringResource(R.string.notifications_test_posted),
        NotificationsMessage.TestDenied to stringResource(R.string.notifications_test_denied),
        NotificationsMessage.TestFailed to stringResource(R.string.notifications_test_failed),
        NotificationsMessage.CheckDone to stringResource(R.string.notifications_check_done),
        NotificationsMessage.CheckFailed to stringResource(R.string.notifications_check_failed),
        NotificationsMessage.PrefsFailed to stringResource(R.string.notifications_prefs_failed),
    )
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(messages.getValue(message))
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { NotificationsTopBar(onBack = onBack) },
    ) { padding ->
        NotificationsSettings(
            state = state,
            padding = padding,
            onEnableChange = { enabled ->
                viewModel.setEnabled(enabled)
                if (enabled && !state.permissionGranted) launcher.launch(POST_NOTIFICATIONS)
            },
            onRequestPermission = { launcher.launch(POST_NOTIFICATIONS) },
            onRequestExactAlarm = { openExactAlarmSettings(context) },
            onSelectTime = viewModel::setDeliveryTime,
            onSendTest = viewModel::sendTest,
            onCheckNow = viewModel::checkNow,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsTopBar(onBack: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(R.string.notifications_title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.notifications_back),
                )
            }
        },
    )
}

@Composable
@Suppress("LongMethod") // one cohesive settings page
private fun NotificationsSettings(
    state: com.alfifi.tvtracker.feature.notifications.NotificationsUiState,
    padding: androidx.compose.foundation.layout.PaddingValues,
    onEnableChange: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onRequestExactAlarm: () -> Unit,
    onSelectTime: (DeliveryTime) -> Unit,
    onSendTest: () -> Unit,
    onCheckNow: () -> Unit,
) {
    val enableLabel = stringResource(R.string.notifications_enable)
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.notifications_enable),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TvSwitch(
                    checked = state.enabled,
                    onCheckedChange = onEnableChange,
                    // Disabled until the stored pair has arrived: writing from the pre-load
                    // defaults used to overwrite the stored delivery time.
                    enabled = !state.loading,
                    modifier = Modifier.semantics {
                        contentDescription = enableLabel
                    },
                )
            }
        }
        if (!state.permissionGranted) {
            item { PermissionBlock(onRequestPermission) }
        }
        // Reduced precision, said out loud: WorkManager still delivers, just not on the minute.
        if (state.enabled && !state.exactAlarmsPermitted) {
            item { ExactAlarmBlock(onRequestExactAlarm) }
        }
        item { HorizontalDivider() }
        item {
            Text(
                text = stringResource(R.string.notifications_time_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        item {
            Text(
                text = stringResource(R.string.notifications_time_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(count = DeliveryTime.entries.size) { index ->
            DeliveryTimeRow(
                time = DeliveryTime.entries[index],
                selected = state.deliveryTime == DeliveryTime.entries[index],
                enabled = state.enabled && !state.loading,
                onSelect = onSelectTime,
            )
        }
        item { HorizontalDivider() }
        item { ActionButtons(state.busy, state.enabled, onSendTest, onCheckNow) }
    }
}

@Composable
private fun PermissionBlock(onRequestPermission: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = stringResource(R.string.notifications_rationale),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onRequestPermission) {
            Text(stringResource(R.string.notifications_get_notified))
        }
    }
}

@Composable
private fun ExactAlarmBlock(onRequestExactAlarm: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = stringResource(R.string.notifications_exact_alarm_rationale),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onRequestExactAlarm) {
            Text(stringResource(R.string.notifications_exact_alarm_action))
        }
    }
}

@Composable
private fun DeliveryTimeRow(
    time: DeliveryTime,
    selected: Boolean,
    enabled: Boolean,
    onSelect: (DeliveryTime) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onSelect(time) }
            .padding(vertical = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = { onSelect(time) },
            enabled = enabled,
        )
        Text(
            text = stringResource(time.labelRes()),
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_ALPHA)
            },
            modifier = Modifier.padding(start = TvSpacing.xs),
        )
    }
}

@Composable
private fun ActionButtons(
    busy: Boolean,
    enabled: Boolean,
    onSendTest: () -> Unit,
    onCheckNow: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
        // Both actions belong to the enabled notification feature: a test or scan while the
        // master switch is off would contradict the off state shown above.
        Button(onClick = onSendTest, enabled = !busy && enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.notifications_send_test))
        }
        Button(
            onClick = onCheckNow,
            enabled = !busy && enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.notifications_check_now))
        }
    }
}

private fun DeliveryTime.labelRes(): Int = when (this) {
    DeliveryTime.ON_RELEASE -> R.string.notifications_time_on_release
    DeliveryTime.BEFORE_30 -> R.string.notifications_time_before_30
    DeliveryTime.BEFORE_60 -> R.string.notifications_time_before_60
    DeliveryTime.BEFORE_180 -> R.string.notifications_time_before_180
}

// `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM`, spelled out for the same inlining reason
// as NotificationPermissions' settings action: the constant is inlined from API 31, and
// older releases simply cannot resolve the intent (caught below, app details fallback).
private const val ACTION_REQUEST_SCHEDULE_EXACT_ALARM = "android.settings.REQUEST_SCHEDULE_EXACT_ALARM"

private fun openExactAlarmSettings(context: Context) {
    val packageUri = Uri.parse("package:" + context.packageName)
    try {
        context.startActivity(Intent(ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(packageUri))
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(packageUri))
        } catch (_: ActivityNotFoundException) {
            // No settings screen resolves on this device; the notice simply stays.
        }
    }
}

private const val POST_NOTIFICATIONS = android.Manifest.permission.POST_NOTIFICATIONS
private const val DISABLED_ALPHA = 0.38f
