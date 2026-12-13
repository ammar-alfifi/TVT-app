package com.alfifi.tvtracker.feature.profile.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.share.ShareImageWriter
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareImage
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.core.ui.theme.isDarkPalette
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.launch

/**
 * The share sheet, rebuilt around three explicit choices the old sheet hid inside one
 * ambiguous link: what the recipient will see (cloud scope, or the dated snapshot card), how
 * it travels (image in two shapes, link, copy, QR), and — for a cloud account — whether the
 * live link keeps working. A snapshot is never dressed as the live profile, and a revoked
 * scope disables every exit instead of handing out a dead link.
 */
@Composable
@Suppress("LongMethod") // one sheet: state holders, dialog shell and action wiring
internal fun ShareProfileDialog(
    state: ProfileUiState,
    share: PreparedProfileShare?,
    shareLoading: Boolean,
    shareRevoked: Boolean,
    shareBusy: Boolean,
    scope: ProfileShareScope,
    cloudLinked: Boolean,
    tokenStatus: List<ProfileTokenInfo>,
    onScopeChange: (ProfileShareScope) -> Unit,
    onRotate: () -> Unit,
    onRevoke: () -> Unit,
    onDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    onShareFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val shareTitle = stringResource(R.string.share_title)
    var variant by remember { mutableStateOf(ShareCardVariant.SQUARE) }
    var showQr by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<ShareLinkConfirmation?>(null) }
    val link = share?.link
    val actionsEnabled = link != null && !shareLoading && !shareBusy && !shareRevoked
    val colorScheme = MaterialTheme.colorScheme
    // Same tile ground as the profile stats card: in a dark palette primaryContainer is a
    // light lilac that would glow on the exported card, so the accent stays in the pill.
    val darkPalette = isDarkPalette()
    val palette = remember(colorScheme, darkPalette) {
        ShareImagePalette(
            background = colorScheme.surfaceVariant.toArgb(),
            onBackground = colorScheme.onSurfaceVariant.toArgb(),
            primary = colorScheme.primary.toArgb(),
            onPrimary = colorScheme.onPrimary.toArgb(),
            avatarBackground = colorScheme.secondaryContainer.toArgb(),
            avatarForeground = colorScheme.onSecondaryContainer.toArgb(),
            tileBackground = (
                if (darkPalette) colorScheme.surfaceContainerHigh else colorScheme.primaryContainer
                ).toArgb(),
        )
    }
    val badgeLabels = rememberShareBadgeLabels(state.unlockedIds)
    val levelLine = pluralStringResource(
        R.plurals.profile_level_points,
        state.points,
        levelLabel(state.level),
        state.points,
    )
    val statTiles = listOf(
        ShareStatTile(
            value = state.stats.watched.toString(),
            label = stringResource(R.string.profile_stat_watched),
        ),
        ShareStatTile(
            value = state.stats.rated.toString(),
            label = stringResource(R.string.profile_stat_rated),
        ),
        ShareStatTile(
            value = state.stats.badges.toString(),
            label = stringResource(R.string.profile_stat_badges),
        ),
    )
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cardFooter = stringResource(R.string.share_card_footer)
    val displayName = profileName(state.displayName)
    // The strip across the card's top is the owner's own art — best-rated first, then recent —
    // the same collage rival trackers lead their share cards with. Posters are the w342 bucket
    // the profile rails already cache, so the strip usually settles from memory, not network.
    val posterUrls = remember(state.dashboard.topRated, state.dashboard.recentlyWatched) {
        (state.dashboard.topRated.asSequence() + state.dashboard.recentlyWatched.asSequence())
            .mapNotNull { media -> TmdbImages.poster(media.posterPath) }
            .distinct()
            .take(SHARE_POSTER_COUNT)
            .toList()
    }
    var posters by remember(posterUrls) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var postersReady by remember(posterUrls) { mutableStateOf(posterUrls.isEmpty()) }
    LaunchedEffect(posterUrls) {
        posters = posterUrls.mapNotNull { url -> loadShareBitmap(context, url) }
        postersReady = true
    }
    var avatarBitmap by remember(state.profile.imageUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(state.profile.imageUrl) {
        avatarBitmap = state.profile.imageUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { url -> loadShareBitmap(context, url) }
    }
    val cardBitmap = remember(
        displayName,
        levelLine,
        statTiles,
        badgeLabels,
        variant,
        palette,
        posters,
        avatarBitmap,
    ) {
        ProfileShareImageRenderer.render(
            name = displayName,
            levelLine = levelLine,
            stats = statTiles,
            footer = cardFooter,
            badges = badgeLabels,
            posters = posters,
            avatar = avatarBitmap,
            variant = variant,
            palette = palette,
            rtl = isRtl,
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.share_title)) },
        text = {
            ShareDialogBody(
                share = share,
                shareLoading = shareLoading,
                shareRevoked = shareRevoked,
                shareBusy = shareBusy,
                scope = scope,
                cloudLinked = cloudLinked,
                tokenStatus = tokenStatus,
                actionsEnabled = actionsEnabled,
                imageReady = postersReady,
                variant = variant,
                showQr = showQr,
                bitmap = cardBitmap,
                onScopeChange = onScopeChange,
                onVariantChange = { variant = it },
                onToggleQr = { showQr = !showQr },
                onRotateRequest = { confirmation = ShareLinkConfirmation.ROTATE },
                onRevokeRequest = { confirmation = ShareLinkConfirmation.REVOKE },
                onShareImage = {
                    val value = link ?: return@ShareDialogBody
                    coroutineScope.launch {
                        val written = runCatching { ShareImageWriter.write(context, cardBitmap) }.getOrNull()
                        // Awaited: the temp card is discarded when the sheet returns;
                        // a sheet that never opened counts as a failed share.
                        if (written == null ||
                            !shareImage(context, written, value, dialogTitle = shareTitle)
                        ) {
                            onShareFailure()
                        }
                    }
                },
                onShareLink = { link?.let { value -> shareText(context, value) } },
                onCopyLink = {
                    val value = link ?: return@ShareDialogBody
                    copyToClipboard(context, "TVTracker", value)
                    onCopySuccess()
                },
            )
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.profile_edit_cancel))
            }
        },
    )

    PendingShareConfirmation(
        confirmation = confirmation,
        onRotate = onRotate,
        onRevoke = onRevoke,
        onHandle = { confirmation = null },
    )
}

/** Names the form being handed out: live cloud link (and its scope), dated card, or revoked. */
@Composable
private fun ShareModeBanner(share: PreparedProfileShare?, shareLoading: Boolean, shareRevoked: Boolean) {
    val text = when {
        shareRevoked -> stringResource(R.string.share_revoked_note)
        shareLoading && share == null -> stringResource(R.string.share_preparing)
        share?.isCloud == true && share.scope == ProfileShareScope.NO_LISTS ->
            stringResource(R.string.share_note_cloud_no_lists)
        share?.isCloud == true -> stringResource(R.string.share_note_cloud)
        share != null -> stringResource(R.string.share_note_card)
        else -> stringResource(R.string.share_preparing)
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(TvSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            if (shareLoading && share == null && !shareRevoked) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp))
            } else {
                Icon(imageVector = bannerIcon(share, shareRevoked), contentDescription = null)
            }
            Text(text = text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** What the cloud link will reveal; switching re-prepares the link for the chosen scope. */
@Composable
private fun ScopeSelector(scope: ProfileShareScope, onScopeChange: (ProfileShareScope) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = stringResource(R.string.share_scope_title),
            style = MaterialTheme.typography.labelLarge,
        )
        // Stacked full-width rows, not side-by-side chips: the two scope labels are long
        // Arabic sentences, and a Row squeezes the second chip into a vertical tower.
        FilterChip(
            selected = scope == ProfileShareScope.FULL,
            onClick = { onScopeChange(ProfileShareScope.FULL) },
            label = { Text(text = stringResource(R.string.share_scope_full)) },
            modifier = Modifier.fillMaxWidth(),
        )
        FilterChip(
            selected = scope == ProfileShareScope.NO_LISTS,
            onClick = { onScopeChange(ProfileShareScope.NO_LISTS) },
            label = { Text(text = stringResource(R.string.share_scope_no_lists)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The feed square or the tall story shape the image share will carry. */
@Composable
private fun VariantSelector(variant: ShareCardVariant, onVariantChange: (ShareCardVariant) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
        FilterChip(
            selected = variant == ShareCardVariant.SQUARE,
            onClick = { onVariantChange(ShareCardVariant.SQUARE) },
            label = { Text(text = stringResource(R.string.share_variant_square)) },
        )
        FilterChip(
            selected = variant == ShareCardVariant.STORY,
            onClick = { onVariantChange(ShareCardVariant.STORY) },
            label = { Text(text = stringResource(R.string.share_variant_story)) },
        )
    }
}

/** The four exits: image, link, copy, and the in-person QR. */
@Composable
private fun ShareActions(
    enabled: Boolean,
    imageEnabled: Boolean,
    showQr: Boolean,
    onToggleQr: () -> Unit,
    onShareImage: () -> Unit,
    onShareLink: () -> Unit,
    onCopyLink: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        // The image exit waits for the poster strip: what the sender previewed is what the
        // recipient gets, so a still-loading card is never handed out poster-less.
        ShareActionRow(
            icon = Icons.Filled.Image,
            text = stringResource(R.string.share_image),
            enabled = imageEnabled,
            onClick = onShareImage,
        )
        ShareActionRow(
            icon = Icons.Filled.Share,
            text = stringResource(R.string.share_link),
            enabled = enabled,
            onClick = onShareLink,
        )
        ShareActionRow(
            icon = Icons.Filled.ContentCopy,
            text = stringResource(R.string.share_copy_link),
            enabled = enabled,
            onClick = onCopyLink,
        )
        ShareActionRow(
            icon = Icons.Filled.QrCode,
            text = stringResource(R.string.share_qr),
            enabled = enabled,
            selected = showQr,
            onClick = onToggleQr,
        )
    }
}

@Composable
private fun ShareActionRow(
    icon: ImageVector,
    text: String,
    enabled: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Start,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Renewal and revocation for the live token of the selected scope, with its age named. */
@Composable
private fun LinkManagement(
    scope: ProfileShareScope,
    tokenStatus: List<ProfileTokenInfo>,
    busy: Boolean,
    onRotate: () -> Unit,
    onRevoke: () -> Unit,
) {
    val token = tokenStatus.firstOrNull { it.scope == scope }
    val statusText = when {
        token == null -> stringResource(R.string.share_token_none)
        token.createdAtMillis > 0 ->
            stringResource(R.string.share_token_since, formatShareDate(token.createdAtMillis))
        else -> stringResource(R.string.share_token_active)
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = stringResource(R.string.share_manage_title),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
            TextButton(onClick = onRotate, enabled = !busy) {
                Icon(imageVector = Icons.Filled.Refresh, contentDescription = null)
                Text(
                    text = stringResource(R.string.share_rotate),
                    modifier = Modifier.padding(start = TvSpacing.xs),
                )
            }
            TextButton(
                onClick = onRevoke,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(imageVector = Icons.Filled.Block, contentDescription = null)
                Text(
                    text = stringResource(R.string.share_revoke),
                    modifier = Modifier.padding(start = TvSpacing.xs),
                )
            }
        }
    }
}

/** The scrolling sheet body: mode banner and card first, exits and link management after. */
@Composable
private fun ShareDialogBody(
    share: PreparedProfileShare?,
    shareLoading: Boolean,
    shareRevoked: Boolean,
    shareBusy: Boolean,
    scope: ProfileShareScope,
    cloudLinked: Boolean,
    tokenStatus: List<ProfileTokenInfo>,
    actionsEnabled: Boolean,
    imageReady: Boolean,
    variant: ShareCardVariant,
    showQr: Boolean,
    bitmap: Bitmap,
    onScopeChange: (ProfileShareScope) -> Unit,
    onVariantChange: (ShareCardVariant) -> Unit,
    onToggleQr: () -> Unit,
    onRotateRequest: () -> Unit,
    onRevokeRequest: () -> Unit,
    onShareImage: () -> Unit,
    onShareLink: () -> Unit,
    onCopyLink: () -> Unit,
) {
    val scrollState = rememberScrollState()
    // Opening the QR extends the sheet past its fold; bring it fully into view instead of
    // leaving a clipped code the reader has to discover by scrolling.
    LaunchedEffect(showQr) {
        if (showQr) scrollState.animateScrollTo(Int.MAX_VALUE)
    }
    Column(
        modifier = Modifier.verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SharePreviewSection(
            share = share,
            shareLoading = shareLoading,
            shareRevoked = shareRevoked,
            scope = scope,
            cloudLinked = cloudLinked,
            variant = variant,
            bitmap = bitmap,
            onScopeChange = onScopeChange,
            onVariantChange = onVariantChange,
        )
        ShareActions(
            enabled = actionsEnabled,
            imageEnabled = actionsEnabled && imageReady,
            showQr = showQr,
            onToggleQr = onToggleQr,
            onShareImage = onShareImage,
            onShareLink = onShareLink,
            onCopyLink = onCopyLink,
        )
        if (showQr && share != null && !shareRevoked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ProfileQrCode(link = share.link)
                Text(
                    text = stringResource(R.string.share_qr_caption),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (cloudLinked) {
            HorizontalDivider(modifier = Modifier.fillMaxWidth())
            LinkManagement(
                scope = scope,
                tokenStatus = tokenStatus,
                busy = shareBusy,
                onRotate = onRotateRequest,
                onRevoke = onRevokeRequest,
            )
        }
    }
}

/** Banner, scope choice, shape choice and the captured card preview itself. */
@Composable
private fun SharePreviewSection(
    share: PreparedProfileShare?,
    shareLoading: Boolean,
    shareRevoked: Boolean,
    scope: ProfileShareScope,
    cloudLinked: Boolean,
    variant: ShareCardVariant,
    bitmap: Bitmap,
    onScopeChange: (ProfileShareScope) -> Unit,
    onVariantChange: (ShareCardVariant) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        ShareModeBanner(share = share, shareLoading = shareLoading, shareRevoked = shareRevoked)
        if (cloudLinked) {
            ScopeSelector(scope = scope, onScopeChange = onScopeChange)
        }
        VariantSelector(variant = variant, onVariantChange = onVariantChange)
        ShareProfileCard(bitmap = bitmap)
    }
}

/**
 * Loads one strip/avatar bitmap for the exported card. Hardware bitmaps are refused (a software
 * canvas cannot draw them) and a missing or offline image simply leaves its slot out — the
 * card must never fail to share over a poster.
 */
private suspend fun loadShareBitmap(context: Context, url: String): Bitmap? =
    runCatchingCancellable {
        val request = ImageRequest.Builder(context)
            .data(url)
            .allowHardware(false)
            .crossfade(false)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()

/** Posters across the exported card's top strip — four cells fill the rival cards' collage row. */
private const val SHARE_POSTER_COUNT = 4

/** The banner glyph names the form on offer: live cloud, frozen snapshot, or revoked link. */
private fun bannerIcon(share: PreparedProfileShare?, shareRevoked: Boolean): ImageVector = when {
    shareRevoked -> Icons.Filled.Block
    share?.isCloud == true -> Icons.Filled.Cloud
    else -> Icons.Filled.Image
}
