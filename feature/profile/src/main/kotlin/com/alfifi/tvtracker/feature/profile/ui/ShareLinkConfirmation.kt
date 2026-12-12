package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.feature.profile.R

/** Which destructive link action is waiting for its confirmation. */
internal enum class ShareLinkConfirmation { ROTATE, REVOKE }

/** Shows the destructive-action confirmation while one is pending, then clears it. */
@Composable
internal fun PendingShareConfirmation(
    confirmation: ShareLinkConfirmation?,
    onRotate: () -> Unit,
    onRevoke: () -> Unit,
    onHandle: () -> Unit,
) {
    confirmation?.let { pending ->
        ShareLinkConfirmDialog(
            confirmation = pending,
            onConfirm = {
                onHandle()
                when (pending) {
                    ShareLinkConfirmation.ROTATE -> onRotate()
                    ShareLinkConfirmation.REVOKE -> onRevoke()
                }
            },
            onDismiss = onHandle,
        )
    }
}

@Composable
private fun ShareLinkConfirmDialog(
    confirmation: ShareLinkConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(
        if (confirmation == ShareLinkConfirmation.ROTATE) {
            R.string.share_rotate_confirm_title
        } else {
            R.string.share_revoke_confirm_title
        },
    )
    val body = stringResource(
        if (confirmation == ShareLinkConfirmation.ROTATE) {
            R.string.share_rotate_confirm_body
        } else {
            R.string.share_revoke_confirm_body
        },
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.share_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.profile_edit_cancel))
            }
        },
    )
}
