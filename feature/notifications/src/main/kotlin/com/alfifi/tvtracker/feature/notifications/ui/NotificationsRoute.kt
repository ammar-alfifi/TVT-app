@file:Suppress("TooManyFunctions")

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.notifications.NotificationPermissions
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationsMessage
import com.alfifi.tvtracker.feature.notifications.NotificationsViewModel
import com.alfifi.tvtracker.feature.notifications.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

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

    val prefsFailed = stringResource(R.string.notifications_prefs_failed)
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                NotificationsMessage.PrefsFailed -> snackbarHostState.showSnackbar(prefsFailed)
            }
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
) {
    val enableLabel = stringResource(R.string.notifications_enable)
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    val listContent: @Composable () -> Unit = {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(
                    if (state.loading) {
                        Modifier.semantics { contentDescription = loadingDescription }
                    } else {
                        Modifier
                    },
                ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            if (state.loading) {
                item(key = "notifications-switch-skeleton") { NotificationsSwitchSkeleton() }
                item(key = "notifications-divider-skeleton") { HorizontalDivider() }
                item(key = "notifications-time-title-skeleton") {
                    NotificationsTitleSkeleton()
                }
                item(key = "notifications-time-desc-skeleton") {
                    NotificationsDescriptionSkeleton()
                }
                items(count = DeliveryTime.entries.size, key = { "time-skeleton-$it" }) {
                    DeliveryTimeSkeleton()
                }
            } else {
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
                            enabled = true,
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
                        enabled = state.enabled,
                        onSelect = onSelectTime,
                    )
                }
            }
        }
    }
    if (state.loading) ShimmerSweepProvider { listContent() } else listContent()
}

@Composable
private fun NotificationsSwitchSkeleton() {
    val density = LocalDensity.current
    val line = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.46f)
                .height(line)
                .clip(MaterialTheme.shapes.small),
        )
        Spacer(modifier = Modifier.weight(1f))
        ShimmerBox(
            modifier = Modifier
                .width(52.dp)
                .height(32.dp)
                .clip(MaterialTheme.shapes.extraLarge),
        )
    }
}

@Composable
private fun NotificationsTitleSkeleton() {
    val density = LocalDensity.current
    val line = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    ShimmerBox(
        modifier = Modifier
            .fillMaxWidth(0.34f)
            .height(line)
            .clip(MaterialTheme.shapes.small),
    )
}

@Composable
private fun NotificationsDescriptionSkeleton() {
    val density = LocalDensity.current
    val line = with(density) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(line)
                .clip(MaterialTheme.shapes.small),
        )
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(line)
                .clip(MaterialTheme.shapes.small),
        )
    }
}

@Composable
private fun DeliveryTimeSkeleton() {
    val density = LocalDensity.current
    val line = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            ShimmerBox(modifier = Modifier.size(20.dp).clip(CircleShape))
        }
        ShimmerBox(
            modifier = Modifier
                .padding(start = TvSpacing.xs)
                .fillMaxWidth(0.42f)
                .height(line)
                .clip(MaterialTheme.shapes.small),
        )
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
