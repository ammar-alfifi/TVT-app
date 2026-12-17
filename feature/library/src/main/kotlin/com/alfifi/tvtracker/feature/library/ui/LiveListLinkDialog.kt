package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.SHARE_LINK_TTL_DAYS
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay

/**
 * Shares one list as its live cloud link: the only form left, so the dialog is built around it
 * instead of offering formats. The link reveals this list alone and stays current until its token
 * expires or the owner revokes it. Sharing leaves the app and is the primary action, copying a
 * secondary one; revocation asks for confirmation and reports the real outcome, never assuming
 * the server accepted it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveListLinkDialog(
    listName: String,
    liveLink: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
    revoking: Boolean = false,
    revoked: Boolean = false,
    failed: Boolean = false,
    onRevokeLiveLink: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val link = liveLink?.takeIf { it.isNotBlank() }
    var confirmRevoke by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.library_share_list_title, listName)) },
        text = {
            LinkDialogBody(
                listName = listName,
                link = link,
                pending = pending,
                revoking = revoking,
                revoked = revoked,
                failed = failed,
                onRevokeCallback = onRevokeLiveLink?.let { { confirmRevoke = true } },
            )
        },
        confirmButton = {
            Button(
                onClick = { link?.let { shareText(context, it) } },
                enabled = link != null && !revoking && !revoked,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_export_share)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_import_close)) }
        },
    )

    if (confirmRevoke && link != null && onRevokeLiveLink != null) {
        RevokeConfirmDialog(
            onDismissRequest = { confirmRevoke = false },
            onConfirm = {
                confirmRevoke = false
                onRevokeLiveLink()
            },
        )
    }
}

/** The dialog body's four states: pending, revoked, failed, or the live link and its actions. */
@Composable
private fun LinkDialogBody(
    listName: String,
    link: String?,
    pending: Boolean,
    revoking: Boolean,
    revoked: Boolean,
    failed: Boolean,
    onRevokeCallback: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
        when {
            pending -> PendingLinkRow(textRes = R.string.library_share_link_pending)
            revoked -> LinkOutcomeRow(textRes = R.string.library_share_link_revoked)
            link == null -> Text(
                text = stringResource(R.string.library_share_link_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )

            else -> LiveLinkBody(
                link = link,
                listName = listName,
                revoking = revoking,
                failed = failed,
                onRevokeLiveLink = onRevokeCallback,
            )
        }
    }
}

@Composable
private fun RevokeConfirmDialog(
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(R.string.library_share_revoke_confirm_title)) },
        text = { Text(text = stringResource(R.string.library_share_revoke_confirm_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(
                    text = stringResource(R.string.library_export_revoke_link),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_cancel)) }
        },
    )
}

/** The wait while the token is minted and the document uploaded. */
@Composable
private fun PendingLinkRow(textRes: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp))
        Text(text = stringResource(textRes))
    }
}

/** The confirmation after a successful revocation. */
@Composable
private fun LinkOutcomeRow(textRes: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(text = stringResource(textRes))
    }
}

/** What the owner reads once the link exists: what it reveals, the link itself, and its actions. */
@Composable
private fun LiveLinkBody(
    link: String,
    listName: String,
    revoking: Boolean,
    failed: Boolean,
    onRevokeLiveLink: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = stringResource(R.string.library_share_link_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.library_share_link_expiry,
                SHARE_LINK_TTL_DAYS.toInt(),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinkUrlPanel(link = link)
        if (revoking) {
            PendingLinkRow(textRes = R.string.library_share_revoke_pending)
        }
        LinkActionButtons(
            link = link,
            listName = listName,
            revoking = revoking,
            onRevokeLiveLink = onRevokeLiveLink,
        )
        if (failed) {
            Text(
                text = stringResource(R.string.library_share_link_revoke_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun LinkUrlPanel(link: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = link,
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
            modifier = Modifier.padding(TvSpacing.xs),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkActionButtons(
    link: String,
    listName: String,
    revoking: Boolean,
    onRevokeLiveLink: (() -> Unit)?,
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_DURATION_MS)
            copied = false
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        OutlinedButton(
            onClick = {
                copyToClipboard(context, listName, link)
                copied = true
            },
            enabled = !revoking,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) {
            Icon(
                imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                contentDescription = null,
                modifier = Modifier.padding(end = TvSpacing.xxs),
            )
            Text(
                text = stringResource(
                    if (copied) R.string.library_export_copied_short else R.string.library_export_copy,
                ),
            )
        }
        if (onRevokeLiveLink != null) {
            TextButton(
                onClick = onRevokeLiveLink,
                enabled = !revoking,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_export_revoke_link))
            }
        }
    }
}

private const val COPIED_DURATION_MS = 2_000L
