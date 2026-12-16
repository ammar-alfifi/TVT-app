package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay

/**
 * Shares one list as its live cloud link: the only form left, so the dialog is built around it
 * instead of offering formats. The link reveals this list alone and stays current while its
 * token is valid; sharing leaves the app and is the primary action, copying a secondary one.
 */
@Composable
internal fun LiveListLinkDialog(
    listName: String,
    liveLink: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
    onRevokeLiveLink: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val link = liveLink?.takeIf { it.isNotBlank() }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.library_share_list_title, listName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                when {
                    pending -> PendingLinkRow()
                    link == null -> Text(
                        text = stringResource(R.string.library_share_link_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )

                    else -> LiveLinkBody(
                        link = link,
                        listName = listName,
                        onRevokeLiveLink = onRevokeLiveLink,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { link?.let { shareText(context, it) } },
                enabled = link != null,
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
}

/** The wait while the token is minted and the document uploaded. */
@Composable
private fun PendingLinkRow() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp))
        Text(text = stringResource(R.string.library_share_link_pending))
    }
}

/** What the owner reads once the link exists: what it reveals, the link itself, and its actions. */
@Composable
private fun LiveLinkBody(
    link: String,
    listName: String,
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

    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        Text(
            text = stringResource(R.string.library_share_link_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
            OutlinedButton(
                onClick = {
                    copyToClipboard(context, listName, link)
                    copied = true
                },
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
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) {
                    Text(text = stringResource(R.string.library_export_revoke_link))
                }
            }
        }
    }
}

private const val COPIED_DURATION_MS = 2_000L
