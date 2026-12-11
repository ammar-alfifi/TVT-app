package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.alfifi.tvtracker.core.ui.share.ShareImageWriter
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareImage
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.launch

/**
 * Share sheet entry point: previews the card, then offers the rendered image (captured from the
 * Compose graphics layer) or the self-contained link.
 */
@Composable
internal fun ShareProfileDialog(
    state: ProfileUiState,
    link: String?,
    onDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    onShareFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()
    val shareTitle = stringResource(R.string.share_title)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.share_title)) },
        text = { SharePreview(state = state, link = link, graphicsLayer = graphicsLayer) },
        confirmButton = {
            ShareActions(
                linkReady = link != null,
                onShareImage = {
                    scope.launch {
                        val bitmap = runCatching {
                            graphicsLayer.toImageBitmap().asAndroidBitmap()
                        }.getOrNull()
                        val written = bitmap?.let { ShareImageWriter.write(context, it) }
                        // Awaited: the temp card is discarded when the sheet returns;
                        // a sheet that never opened counts as a failed share.
                        if (written == null ||
                            !shareImage(context, written, link.orEmpty(), dialogTitle = shareTitle)
                        ) {
                            onShareFailure()
                        }
                    }
                },
                onShareLink = { link?.let { value -> shareText(context, value) } },
                onCopyLink = {
                    val value = link ?: return@ShareActions
                    copyToClipboard(context, "TVTracker", value)
                    onCopySuccess()
                },
            )
        },
        dismissButton = null,
    )
}

/**
 * The three exits, one button each on its own line.
 *
 * The image share used to sit alone in the confirm slot while the two link actions shared the
 * dismiss slot, so one action read as a heading and the three never agreed on a width.
 */
@Composable
private fun ShareActions(
    linkReady: Boolean,
    onShareImage: () -> Unit,
    onShareLink: () -> Unit,
    onCopyLink: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        TextButton(onClick = onShareImage, modifier = Modifier.fillMaxWidth()) {
            ShareActionLabel(icon = Icons.Filled.Image, text = stringResource(R.string.share_image))
        }
        TextButton(onClick = onShareLink, enabled = linkReady, modifier = Modifier.fillMaxWidth()) {
            ShareActionLabel(icon = Icons.Filled.Share, text = stringResource(R.string.share_link))
        }
        TextButton(onClick = onCopyLink, enabled = linkReady, modifier = Modifier.fillMaxWidth()) {
            ShareActionLabel(icon = Icons.Filled.ContentCopy, text = stringResource(R.string.share_copy_link))
        }
    }
}

/** Icon + label, drawn the same way in all three actions. */
@Composable
private fun ShareActionLabel(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Icon(imageVector = icon, contentDescription = null)
        Text(text = text)
    }
}

/** The captured region: the card plus the note explaining what the link does. */
@Composable
private fun SharePreview(
    state: ProfileUiState,
    link: String?,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.drawWithContent {
                graphicsLayer.record { this@drawWithContent.drawContent() }
                drawLayer(graphicsLayer)
            },
        ) {
            ShareProfileCard(state = state)
        }
        Text(
            text = stringResource(
                if (link?.contains(CLOUD_QUERY) == true) R.string.share_note_cloud else R.string.share_note,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Marks the web's whole-document share link, which carries the account name instead of a card. */
private const val CLOUD_QUERY = "cloudProfile="
