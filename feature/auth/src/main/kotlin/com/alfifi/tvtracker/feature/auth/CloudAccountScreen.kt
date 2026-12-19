package com.alfifi.tvtracker.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDone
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/** Entry point: binds the state holder to the screen. */
@Composable
fun CloudAccountRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CloudAccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    CloudAccountScreen(
        state = state,
        onBack = onBack,
        onModeChange = viewModel::onModeChange,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSyncCodeChange = viewModel::onSyncCodeChange,
        onSubmit = viewModel::submit,
        onBackup = viewModel::backupNow,
        onRestore = viewModel::restore,
        onLogout = viewModel::logout,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloudAccountScreen(
    state: CloudAccountUiState,
    onBack: () -> Unit,
    onModeChange: (CloudFormMode) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSyncCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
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
            if (state.signedIn) {
                SignedInCard(
                    session = state.session,
                    lastBackupAt = state.lastBackupAt,
                    busy = state.busy,
                    onBackup = onBackup,
                    onRestore = onRestore,
                    onLogout = onLogout,
                )
            } else {
                SignInForm(
                    state = state,
                    onModeChange = onModeChange,
                    onUsernameChange = onUsernameChange,
                    onPasswordChange = onPasswordChange,
                    onSyncCodeChange = onSyncCodeChange,
                    onSubmit = onSubmit,
                )
            }
            Feedback(state = state)
        }
    }
}

@Composable
@Suppress("LongMethod") // one card, one form: the whole surface in one pass
private fun SignedInCard(
    session: CloudSession?,
    lastBackupAt: Long?,
    busy: Boolean,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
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
            Text(
                text = stringResource(R.string.cloud_signed_in_as, session?.username.orEmpty()),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = lastBackupAt?.let { stamp ->
                    stringResource(R.string.cloud_last_backup, formatShortDateTime(stamp))
                } ?: stringResource(R.string.cloud_never_backed_up),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onBackup,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_backup))
            }
            var confirmRestore by remember { mutableStateOf(false) }
            OutlinedButton(
                onClick = { confirmRestore = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_restore))
            }
            if (confirmRestore) {
                AlertDialog(
                    onDismissRequest = { confirmRestore = false },
                    title = { Text(stringResource(R.string.cloud_restore_confirm_title)) },
                    text = { Text(stringResource(R.string.cloud_restore_confirm_body)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmRestore = false
                            onRestore()
                        }) {
                            Text(stringResource(R.string.cloud_action_restore))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmRestore = false }) {
                            Text(stringResource(R.string.cloud_action_cancel))
                        }
                    },
                )
            }
            OutlinedButton(
                onClick = onLogout,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.cloud_action_logout))
            }
            if (busy) {
                BusyIndicator()
            }
        }
    }
}

@Composable
@Suppress("LongMethod") // one card, one form: the whole surface in one pass
private fun SignInForm(
    state: CloudAccountUiState,
    onModeChange: (CloudFormMode) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSyncCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            ModeSelector(mode = state.mode, onModeChange = onModeChange)
            CredentialsFields(
                mode = state.mode,
                username = state.username,
                password = state.password,
                validation = state.validation,
                onUsernameChange = onUsernameChange,
                onPasswordChange = onPasswordChange,
                onSubmit = onSubmit,
            )
            if (state.mode == CloudFormMode.SIGN_IN) {
                SyncCodeField(value = state.syncCode, onValueChange = onSyncCodeChange)
            }
            Button(
                onClick = onSubmit,
                enabled = state.canSubmit,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (state.mode == CloudFormMode.REGISTER) {
                            R.string.cloud_action_register
                        } else {
                            R.string.cloud_action_sign_in
                        },
                    ),
                )
            }
            if (state.busy) {
                BusyIndicator()
            }
        }
    }
}

@Composable
private fun ColumnScope.BusyIndicator() {
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    CircularProgressIndicator(
        modifier = Modifier.align(
            Alignment.CenterHorizontally
        ).semantics { contentDescription = loadingDescription }
    )
}

@Composable
private fun ModeSelector(
    mode: CloudFormMode,
    onModeChange: (CloudFormMode) -> Unit,
) {
    TvSegmentedControl(
        labels = CloudFormMode.entries.map { entry ->
            stringResource(
                if (entry == CloudFormMode.REGISTER) {
                    R.string.cloud_mode_register
                } else {
                    R.string.cloud_mode_sign_in
                },
            )
        },
        selectedIndex = CloudFormMode.entries.indexOf(mode),
        onSelect = { index -> onModeChange(CloudFormMode.entries[index]) },
        minTouchTarget = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Suppress("LongMethod") // both fields with their error states in one pass
@Composable
private fun CredentialsFields(
    mode: CloudFormMode,
    username: String,
    password: String,
    validation: CloudValidation?,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
        val usernameError = validation == CloudValidation.USERNAME_REQUIRED
        OutlinedTextField(
            value = username,
            onValueChange = onUsernameChange,
            label = { Text(stringResource(R.string.cloud_username)) },
            isError = usernameError,
            supportingText = if (usernameError) {
                { Text(stringResource(R.string.cloud_error_username)) }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        val passwordErrorText = when (validation) {
            CloudValidation.PASSWORD_TOO_SHORT -> stringResource(R.string.cloud_error_password)
            CloudValidation.PASSWORD_NEEDS_DIGIT -> stringResource(R.string.cloud_error_digit)
            else -> null
        }
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            label = { Text(stringResource(R.string.cloud_password)) },
            isError = passwordErrorText != null,
            // The rule is a registration rule: showing it above the sign-in form implied an
            // existing password had to obey it too.
            supportingText = if (passwordErrorText != null) {
                { Text(passwordErrorText) }
            } else if (mode == CloudFormMode.REGISTER) {
                { Text(stringResource(R.string.cloud_password_hint)) }
            } else {
                null
            },
            singleLine = true,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = stringResource(
                            if (passwordVisible) {
                                R.string.cloud_password_hide
                            } else {
                                R.string.cloud_password_show
                            },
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
}

@Composable
private fun SyncCodeField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.cloud_sync_code)) },
        supportingText = { Text(stringResource(R.string.cloud_sync_code_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** One line of feedback: a validation hint, a failure, or what the last action achieved. */
@Composable
private fun Feedback(state: CloudAccountUiState) {
    feedbackText(state)?.let { message ->
        val isNotice = state.error == null && state.validation == null
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isNotice) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
        )
    }
}

@Composable
private fun feedbackText(state: CloudAccountUiState): String? = when {
    state.validation == CloudValidation.USERNAME_REQUIRED -> stringResource(R.string.cloud_error_username)
    state.validation == CloudValidation.PASSWORD_TOO_SHORT -> stringResource(R.string.cloud_error_password)
    state.validation == CloudValidation.PASSWORD_NEEDS_DIGIT -> stringResource(R.string.cloud_error_digit)
    state.validation == CloudValidation.SYNC_CODE_INVALID -> stringResource(R.string.cloud_error_sync_code)
    state.error != null -> stringResource(errorText(state.error))
    state.notice == CloudNotice.Registered -> stringResource(R.string.cloud_register_done)
    state.notice == CloudNotice.SignedIn -> stringResource(R.string.cloud_sign_in_done)
    state.notice == CloudNotice.BackedUp -> stringResource(R.string.cloud_backup_done)
    state.notice == CloudNotice.SignedOut -> stringResource(R.string.cloud_signed_out)
    state.notice is CloudNotice.Restored -> {
        val restored = state.notice as CloudNotice.Restored
        stringResource(R.string.cloud_restore_done, restored.lists, restored.items)
    }

    else -> null
}

private fun errorText(failure: CloudFailure): Int = when (failure) {
    CloudFailure.NOT_AUTHENTICATED -> R.string.cloud_error_not_authenticated
    CloudFailure.INVALID_PASSWORD -> R.string.cloud_error_password
    CloudFailure.USERNAME_TAKEN -> R.string.cloud_error_username_taken
    CloudFailure.INVALID_CREDENTIALS -> R.string.cloud_error_invalid_credentials
    CloudFailure.NOT_FOUND -> R.string.cloud_error_not_found
    CloudFailure.RATE_LIMITED -> R.string.cloud_error_rate_limited
    CloudFailure.NETWORK -> R.string.cloud_error_network
    CloudFailure.SERVER -> R.string.cloud_error_server
    CloudFailure.EMPTY_PAYLOAD -> R.string.cloud_error_empty
    CloudFailure.CORRUPT_PAYLOAD -> R.string.cloud_error_corrupt
    CloudFailure.RESTORE_IN_PROGRESS -> R.string.cloud_error_busy
}
