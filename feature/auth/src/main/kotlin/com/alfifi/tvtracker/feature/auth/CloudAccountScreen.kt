@file:Suppress("TooManyFunctions", "LongMethod", "CyclomaticComplexMethod")

package com.alfifi.tvtracker.feature.auth

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.format.formatShortDateTime
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/** Entry point: binds the state holder to the screen and opens the OAuth URL in a Custom Tab. */
@Composable
fun CloudAccountRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CloudAccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.launchUrl) {
        val url = state.launchUrl ?: return@LaunchedEffect
        val uri = Uri.parse(url)
        val customTab = runCatching {
            CustomTabsIntent.Builder().build().intent.apply { data = uri }
        }.getOrNull()
        val opened = listOfNotNull(
            customTab,
            Intent(Intent.ACTION_VIEW, uri),
        ).any { intent -> runCatching { context.startActivity(intent) }.isSuccess }
        if (opened) viewModel.onAuthorizationLaunched() else viewModel.onBrowserUnavailable()
    }
    CloudAccountScreen(
        state = state,
        onBack = onBack,
        onConnect = viewModel::startConnect,
        onPassphraseChange = viewModel::onPassphraseChange,
        onConfirmPassphraseChange = viewModel::onConfirmPassphraseChange,
        onDisplayNameChange = viewModel::onDisplayNameChange,
        onSubmitPassphrase = viewModel::submitPassphrase,
        onBackup = viewModel::backupNow,
        onRestore = viewModel::restore,
        onDelete = viewModel::deleteDriveBackups,
        onLogout = viewModel::logout,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloudAccountScreen(
    state: CloudAccountUiState,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onPassphraseChange: (String) -> Unit,
    onConfirmPassphraseChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onSubmitPassphrase: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cloud_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cloud_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.md),
        ) {
            Text(
                text = stringResource(R.string.cloud_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.loading) {
                CloudAccountSkeleton()
            } else {
                when {
                    state.signedIn -> SignedInCard(
                        session = state.session,
                        lastBackupAt = state.lastBackupAt,
                        busy = state.busy,
                        needsReconnect = state.needsReconnect,
                        onConnect = onConnect,
                        onBackup = onBackup,
                        onRestore = onRestore,
                        onDelete = onDelete,
                        onLogout = onLogout,
                    )
                    state.awaitingRestore -> RestoreSessionForm(
                        state = state,
                        onPassphraseChange = onPassphraseChange,
                        onSubmit = onSubmitPassphrase,
                        onCancel = onLogout,
                    )
                    state.awaitingSetup -> SetupForm(
                        state = state,
                        onPassphraseChange = onPassphraseChange,
                        onConfirmPassphraseChange = onConfirmPassphraseChange,
                        onDisplayNameChange = onDisplayNameChange,
                        onSubmit = onSubmitPassphrase,
                        onCancel = onLogout,
                    )
                    else -> ConnectCard(
                        state = state,
                        onConnect = onConnect,
                    )
                }
            }
            Feedback(state = state)
        }
    }
}

@Composable
private fun CloudAccountSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    ShimmerSweepProvider {
        TvCard(
            modifier = modifier
                .fillMaxWidth()
                .semantics { contentDescription = loadingDescription },
        ) {
            Column(
                modifier = Modifier.padding(TvSpacing.md),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.48f)
                        .height(titleLine)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(bodyLine)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(bodyLine)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .height(bodyLine)
                        .clip(MaterialTheme.shapes.small),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(MaterialTheme.shapes.extraLarge),
                )
            }
        }
    }
}

@Composable
private fun ConnectCard(state: CloudAccountUiState, onConnect: () -> Unit) {
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.cloud_connect_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.cloud_connect_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.cloud_connect_permission),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.cloud_connect_permission_body),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(R.string.cloud_connect_permission_step),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onConnect,
                enabled = state.canConnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_connect))
            }
            if (state.busy) BusyIndicator()
        }
    }
}

@Composable
@Suppress("LongMethod") // one connected card: status, backup, restore, delete and logout
private fun SignedInCard(
    session: CloudSession?,
    lastBackupAt: Long?,
    busy: Boolean,
    needsReconnect: Boolean,
    onConnect: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    onLogout: () -> Unit,
) {
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Icon(
                imageVector = Icons.Filled.CloudDone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            val label = session?.accountLabel.orEmpty()
            Text(
                text = if (label.isNotBlank()) {
                    stringResource(R.string.cloud_connected_as, label)
                } else {
                    stringResource(R.string.cloud_connected)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = lastBackupAt?.let { stamp ->
                    stringResource(R.string.cloud_last_backup, formatShortDateTime(stamp))
                } ?: stringResource(R.string.cloud_never_backed_up),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (needsReconnect) {
                Text(
                    text = stringResource(R.string.cloud_reconnect_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(
                    onClick = onConnect,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.cloud_action_reconnect))
                }
            }
            Button(
                onClick = onBackup,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_backup))
            }
            ConfirmActionButton(
                label = stringResource(R.string.cloud_action_restore),
                enabled = !busy,
                title = stringResource(R.string.cloud_restore_confirm_title),
                body = stringResource(R.string.cloud_restore_confirm_body),
                confirm = stringResource(R.string.cloud_action_restore),
                cancel = stringResource(R.string.cloud_action_cancel),
                onConfirm = onRestore,
            )
            ConfirmActionButton(
                label = stringResource(R.string.cloud_action_delete),
                enabled = !busy,
                title = stringResource(R.string.cloud_delete_confirm_title),
                body = stringResource(R.string.cloud_delete_confirm_body),
                confirm = stringResource(R.string.cloud_action_delete),
                cancel = stringResource(R.string.cloud_action_cancel),
                onConfirm = onDelete,
                destructive = true,
            )
            OutlinedButton(
                onClick = onLogout,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_logout))
            }
            if (busy) BusyIndicator()
        }
    }
}

@Composable
private fun ConfirmActionButton(
    label: String,
    enabled: Boolean,
    title: String,
    body: String,
    confirm: String,
    cancel: String,
    onConfirm: () -> Unit,
    destructive: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    onConfirm()
                }) {
                    Text(
                        text = confirm,
                        color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) {
                    Text(cancel)
                }
            },
        )
    }
}

@Composable
@Suppress("LongMethod") // one setup card: passphrase, confirmation, display name and warning
private fun SetupForm(
    state: CloudAccountUiState,
    onPassphraseChange: (String) -> Unit,
    onConfirmPassphraseChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.cloud_setup_title),
                style = MaterialTheme.typography.titleMedium,
            )
            PassphraseField(
                value = state.passphrase,
                label = stringResource(R.string.cloud_passphrase),
                hint = stringResource(R.string.cloud_passphrase_hint),
                errorText = when (state.validation) {
                    CloudValidation.PASSPHRASE_TOO_SHORT -> stringResource(R.string.cloud_error_password)
                    CloudValidation.PASSPHRASE_NEEDS_DIGIT -> stringResource(R.string.cloud_error_digit)
                    else -> null
                },
                onValueChange = onPassphraseChange,
                onSubmit = onSubmit,
            )
            PassphraseField(
                value = state.confirmPassphrase,
                label = stringResource(R.string.cloud_passphrase_confirm),
                hint = null,
                errorText = if (state.validation == CloudValidation.PASSPHRASE_MISMATCH) {
                    stringResource(R.string.cloud_error_passphrase_mismatch)
                } else {
                    null
                },
                onValueChange = onConfirmPassphraseChange,
                onSubmit = onSubmit,
            )
            OutlinedTextField(
                value = state.displayName,
                onValueChange = onDisplayNameChange,
                label = { Text(stringResource(R.string.cloud_display_name)) },
                isError = state.validation == CloudValidation.DISPLAY_NAME_REQUIRED,
                supportingText = {
                    Text(
                        if (state.validation == CloudValidation.DISPLAY_NAME_REQUIRED) {
                            stringResource(R.string.cloud_error_display_name)
                        } else {
                            stringResource(R.string.cloud_display_name_hint)
                        },
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.cloud_passphrase_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Button(
                onClick = onSubmit,
                enabled = state.canSubmitSetup,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_setup))
            }
            TextButton(
                onClick = onCancel,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_cancel_connection))
            }
            if (state.busy) BusyIndicator()
        }
    }
}

@Composable
private fun RestoreSessionForm(
    state: CloudAccountUiState,
    onPassphraseChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.cloud_restore_session_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.cloud_restore_session_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PassphraseField(
                value = state.passphrase,
                label = stringResource(R.string.cloud_passphrase),
                hint = null,
                errorText = null,
                onValueChange = onPassphraseChange,
                onSubmit = onSubmit,
            )
            ConfirmActionButton(
                label = stringResource(R.string.cloud_action_restore),
                enabled = state.canSubmitRestore,
                title = stringResource(R.string.cloud_restore_confirm_title),
                body = stringResource(R.string.cloud_restore_confirm_body),
                confirm = stringResource(R.string.cloud_action_restore),
                cancel = stringResource(R.string.cloud_action_cancel),
                onConfirm = onSubmit,
            )
            TextButton(
                onClick = onCancel,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_cancel_connection))
            }
            if (state.busy) BusyIndicator()
        }
    }
}

@Composable
private fun PassphraseField(
    value: String,
    label: String,
    hint: String?,
    errorText: String?,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = errorText != null,
        supportingText = (errorText ?: hint)?.let { text -> { Text(text) } },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(
                        if (visible) R.string.cloud_password_hide else R.string.cloud_password_show,
                    ),
                )
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.BusyIndicator() {
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    CircularProgressIndicator(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .semantics { contentDescription = loadingDescription },
    )
}

@Composable
private fun Feedback(state: CloudAccountUiState) {
    val message = feedbackText(state) ?: return
    val isNotice = state.error == null && state.validation == null
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isNotice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun feedbackText(state: CloudAccountUiState): String? = when {
    state.validation == CloudValidation.PASSPHRASE_TOO_SHORT -> stringResource(R.string.cloud_error_password)
    state.validation == CloudValidation.PASSPHRASE_NEEDS_DIGIT -> stringResource(R.string.cloud_error_digit)
    state.validation == CloudValidation.PASSPHRASE_MISMATCH ->
        stringResource(R.string.cloud_error_passphrase_mismatch)
    state.validation == CloudValidation.DISPLAY_NAME_REQUIRED ->
        stringResource(R.string.cloud_error_display_name)
    state.error != null -> stringResource(errorText(state.error))
    state.notice == CloudNotice.Connected -> stringResource(R.string.cloud_notice_connected)
    state.notice == CloudNotice.Configured -> stringResource(R.string.cloud_notice_configured)
    state.notice == CloudNotice.RestoredSession -> stringResource(R.string.cloud_notice_restored_session)
    state.notice == CloudNotice.BackedUp -> stringResource(R.string.cloud_notice_backed_up)
    state.notice == CloudNotice.SignedOut -> stringResource(R.string.cloud_notice_signed_out)
    state.notice == CloudNotice.Deleted -> stringResource(R.string.cloud_notice_deleted)
    state.notice is CloudNotice.Restored -> {
        val restored = state.notice as CloudNotice.Restored
        stringResource(R.string.cloud_restore_done, restored.lists, restored.items)
    }
    else -> null
}

private fun errorText(failure: CloudFailure): Int = when (failure) {
    CloudFailure.NOT_AUTHENTICATED -> R.string.cloud_error_not_authenticated
    CloudFailure.NOT_CONFIGURED -> R.string.cloud_error_not_configured
    CloudFailure.INVALID_PASSWORD -> R.string.cloud_error_wrong_passphrase
    CloudFailure.ACCOUNT_MISMATCH -> R.string.cloud_error_account_mismatch
    CloudFailure.OAUTH_CANCELLED -> R.string.cloud_error_oauth_cancelled
    CloudFailure.OAUTH_UNAVAILABLE -> R.string.cloud_error_oauth_unavailable
    CloudFailure.INSUFFICIENT_SCOPE -> R.string.cloud_error_scope
    CloudFailure.NEEDS_RECONNECT -> R.string.cloud_error_reconnect
    CloudFailure.QUOTA_EXCEEDED -> R.string.cloud_error_quota
    CloudFailure.INVALID_SHARE -> R.string.cloud_error_share
    CloudFailure.NOT_FOUND -> R.string.cloud_error_not_found
    CloudFailure.RATE_LIMITED -> R.string.cloud_error_rate_limited
    CloudFailure.NETWORK -> R.string.cloud_error_network
    CloudFailure.SERVER -> R.string.cloud_error_server
    CloudFailure.EMPTY_PAYLOAD -> R.string.cloud_error_empty
    CloudFailure.CORRUPT_PAYLOAD -> R.string.cloud_error_corrupt
    CloudFailure.RESTORE_IN_PROGRESS -> R.string.cloud_error_busy
}
