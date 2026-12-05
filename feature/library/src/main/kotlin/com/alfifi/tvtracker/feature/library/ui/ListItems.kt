@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.library.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.core.ui.component.PosterPlaceholder
import com.alfifi.tvtracker.core.ui.component.StarRatingDisplay
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import java.util.Locale
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/**
 * The title to draw for a row.
 *
 * A stored row always has one, but a smart list's episode row comes from a query: the local store
 * may know the episode with no title at all, and the old SQL answered that with an Arabic
 * «الحلقة N» that appeared verbatim on an English screen. The word belongs here, next to every
 * other string, so the fallback follows the interface language.
 */
@Composable
internal fun ListItem.displayTitle(): String {
    if (title.isNotBlank()) return title
    return when (val ref = parseListItemKey(itemKey)) {
        is ListItemRef.Episode -> stringResource(R.string.library_episode_fallback, ref.episodeNumber)
        is ListItemRef.Season -> stringResource(R.string.library_season_fallback, ref.seasonNumber)
        else -> title
    }
}

/** The key of the header row, so the lazy lists keep it across recompositions. */
internal const val HEADER_KEY = "list-detail-header"

/**
 * The screen's two editing modes, as the item views need them.
 *
 * [reorderEnabled] is false when the list is not in the user's own order: a drag would then write
 * an order the active sort throws away on the next read.
 */
internal data class ListModes(
    val selectionMode: Boolean = false,
    val selectedKeys: Set<String> = emptySet(),
    val reorderMode: Boolean = false,
    val reorderEnabled: Boolean = true,
    /** The item whose poster the hub draws as the list's cover, when the list has one. */
    val coverKey: String? = null,
    /**
     * A smart list's rows are computed from rules, so they carry no editing affordances at all:
     * no menu, no removal, no drag and no selection. The rows stay tappable.
     */
    val readOnly: Boolean = false,
    /**
     * A pinned list's rows are the user's global media row: it has no per-list artwork, so the
     * menu never offers images or a cover. Ratings, likes and removal stay.
     */
    val flagBacked: Boolean = false,
    /**
     * The wording above the row's date («أضيف في …», «شوهد في …», «قيّم في …»), or null when the
     * screen has no meaningful date to show. The screen owns the wording; the row owns the format.
     */
    @StringRes val dateLabelRes: Int? = null,
)

/**
 * The screen's callbacks for the items of a list, grouped so a view keeps a readable signature.
 *
 * They are lambdas rather than an enum because every surface wires them to the same view model
 * callbacks and none of them owns state of its own.
 */
internal class ItemCallbacks(
    val onItemClick: (ListItem) -> Unit,
    val onRate: (ListItem) -> Unit,
    val onLike: (ListItem) -> Unit,
    val onRemove: (ListItem) -> Unit,
    val onEditImages: (ListItem) -> Unit,
    val onToggleSelection: (ListItem) -> Unit,
    val onLongPress: (ListItem) -> Unit,
    val onToggleCover: (ListItem) -> Unit,
    /** Pushes a work out of the smart list being shown; the row's only action there. */
    val onHide: (ListItem) -> Unit,
)

/**
 * The actions of one item, grouped so a row or a card keeps a readable signature.
 */
internal class ItemActions(
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
    val onRate: () -> Unit,
    val onLike: () -> Unit,
    val onRemove: () -> Unit,
    val onEditImages: (() -> Unit)?,
    val onToggleSelection: () -> Unit,
    val onToggleCover: (() -> Unit)?,
    val isCover: Boolean,
    /** Null for a plain list: hiding is a smart list's own answer to an unwanted work. */
    val onHide: (() -> Unit)? = null,
)

/**
 * The actions of one item as the active mode defines them.
 *
 * The mode decides what a tap means: picking the item in the selection mode, naming its new place
 * in the reorder mode, and opening it otherwise.
 */
internal fun itemActions(
    item: ListItem,
    modes: ListModes,
    callbacks: ItemCallbacks,
): ItemActions {
    val longClick: (() -> Unit)? = if (modes.reorderMode || modes.readOnly) {
        null
    } else {
        val action: () -> Unit = { callbacks.onLongPress(item) }
        action
    }
    return ItemActions(
        onClick = {
            when {
                modes.selectionMode -> callbacks.onToggleSelection(item)
                modes.reorderMode -> Unit // the drag handle owns the row in this mode
                else -> callbacks.onItemClick(item)
            }
        },
        onLongClick = longClick,
        onRate = { callbacks.onRate(item) },
        onLike = { callbacks.onLike(item) },
        onRemove = { callbacks.onRemove(item) },
        onEditImages = if (modes.flagBacked) null else ({ callbacks.onEditImages(item) }),
        onToggleSelection = { callbacks.onToggleSelection(item) },
        onToggleCover = if (modes.flagBacked) null else ({ callbacks.onToggleCover(item) }),
        isCover = modes.coverKey == item.key,
        onHide = if (modes.readOnly &&
            (item.itemType == ListItemType.MOVIE || item.itemType == ListItemType.TV)
        ) {
            val hide: () -> Unit = { callbacks.onHide(item) }
            hide
        } else {
            // An episode cannot be hidden from a smart list: exclusions key a work, so hiding one
            // by its show id would push out the whole series. Offer no action that does nothing.
            null
        },
    )
}

/**
 * The pick box of the multi-select mode.
 *
 * It keeps a 48dp target but stays out of the accessibility tree: the row around it is the one
 * control TalkBack stops at, and it already carries the checkbox role and the picked state. Two
 * stops for one action is what makes a selectable list unusable with a screen reader.
 */
@Composable
internal fun SelectionCheckbox(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Checkbox(
        checked = checked,
        onCheckedChange = { onCheckedChange() },
        modifier = modifier
            .size(MinTouchTarget)
            .clearAndSetSemantics { },
    )
}

/**
 * The overflow of a smart list's row: one action, «إخفاء من القائمة».
 *
 * A computed row has no rating, no review and no stored position to change — the rules own all of
 * that — so the menu holds exactly the one edit a computed list allows: not wanting this work here.
 */
@Composable
internal fun SmartItemMenuButton(
    item: ListItem,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(
                    R.string.library_item_more_named,
                    item.displayTitle(),
                ),
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.library_smart_hide_item)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.VisibilityOff, contentDescription = null)
                },
                onClick = {
                    menuOpen = false
                    onHide()
                },
            )
        }
    }
}

/**
 * The one action entry of an item. Rating, liking, the own images and removing are all edits of
 * the item rather than navigation, so they share the overflow instead of taking a permanent footer
 * row that repeats values the card already shows.
 */
@Composable
internal fun ItemMenuButton(
    item: ListItem,
    onRate: () -> Unit,
    onLike: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onEditImages: (() -> Unit)? = null,
    onToggleCover: (() -> Unit)? = null,
    isCover: Boolean = false,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val rating = item.personalRating?.takeIf { it > 0.0 }
    Box(modifier = modifier) {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(
                    R.string.library_item_more_named,
                    item.displayTitle(),
                ),
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            MenuRateItem(rating = rating, onRate = onRate, onDismiss = { menuOpen = false })
            MenuLikeItem(item = item, onLike = onLike, onDismiss = { menuOpen = false })
            if (onEditImages != null) {
                MenuImagesItem(onEditImages = onEditImages, onDismiss = { menuOpen = false })
            }
            if (onToggleCover != null) {
                MenuCoverItem(
                    isCover = isCover,
                    onToggleCover = onToggleCover,
                    onDismiss = { menuOpen = false },
                )
            }
            if (onMoveUp != null) {
                MenuMoveItem(
                    label = stringResource(R.string.library_move_up),
                    icon = Icons.Filled.ArrowUpward,
                    onMove = onMoveUp,
                    onDismiss = { menuOpen = false },
                )
            }
            if (onMoveDown != null) {
                MenuMoveItem(
                    label = stringResource(R.string.library_move_down),
                    icon = Icons.Filled.ArrowDownward,
                    onMove = onMoveDown,
                    onDismiss = { menuOpen = false },
                )
            }
            if (onRemove != null) {
                MenuRemoveItem(onRemove = onRemove, onDismiss = { menuOpen = false })
            }
        }
    }
}

/** The entry that opens the item's own images. */
@Composable
private fun MenuImagesItem(onEditImages: () -> Unit, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text = stringResource(R.string.library_item_images_title)) },
        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
        onClick = {
            onDismiss()
            onEditImages()
        },
    )
}

/** The entry that gives the list this item's poster as its cover, or takes it back. */
@Composable
private fun MenuCoverItem(isCover: Boolean, onToggleCover: () -> Unit, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(
                    if (isCover) R.string.library_item_clear_cover else R.string.library_item_set_cover,
                ),
            )
        },
        leadingIcon = {
            Icon(
                imageVector = if (isCover) Icons.Filled.Check else Icons.Filled.PhotoAlbum,
                contentDescription = null,
                tint = if (isCover) {
                    MaterialTheme.colorScheme.primary
                } else {
                    LocalContentColor.current
                },
            )
        },
        onClick = {
            onDismiss()
            onToggleCover()
        },
    )
}

/** The entry that moves the item one place up or down. */
@Composable
private fun MenuMoveItem(
    label: String,
    icon: ImageVector,
    onMove: () -> Unit,
    onDismiss: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = {
            onDismiss()
            onMove()
        },
    )
}

/** The entry that takes the item out of the list; the snackbar is what brings it back. */
@Composable
private fun MenuRemoveItem(onRemove: () -> Unit, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(R.string.library_remove_item),
                color = MaterialTheme.colorScheme.error,
            )
        },
        onClick = {
            onDismiss()
            onRemove()
        },
    )
}

/** The rating entry; it names the value it would change when the item already has one. */
@Composable
private fun MenuRateItem(rating: Double?, onRate: () -> Unit, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = rating?.let {
                    stringResource(R.string.library_item_rate_edit, oneDecimal(it))
                } ?: stringResource(R.string.library_item_rate),
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = if (rating != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    LocalContentColor.current
                },
            )
        },
        onClick = {
            onDismiss()
            onRate()
        },
    )
}

/** The like entry; it flips its wording with the item's own state. */
@Composable
private fun MenuLikeItem(item: ListItem, onLike: () -> Unit, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(
                    if (item.isLiked) R.string.library_item_unlike else R.string.library_item_like,
                ),
            )
        },
        leadingIcon = {
            Icon(
                imageVector = if (item.isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = null,
                tint = if (item.isLiked) {
                    MaterialTheme.colorScheme.error
                } else {
                    LocalContentColor.current
                },
            )
        },
        onClick = {
            onDismiss()
            onLike()
        },
    )
}

/**
 * The score stack: the IMDb score takes its own line, and the user's own marks (the heart and the
 * five stars) sit on the line under it, with the review beneath them.
 *
 * [showRating] is the list's «تقييمي» switch. The review is not behind a switch — it is the one
 * detail the user wrote, so the row always shows it, with the heart that explains it.
 */
@Composable
internal fun PersonalRatingLine(
    item: ListItem,
    modifier: Modifier = Modifier,
    publicRating: Double? = null,
) {
    val rating = item.personalRating?.takeIf { it > 0.0 }
    val public = publicRating?.takeIf { it > 0.0 }
    val review = item.review?.takeIf { it.isNotBlank() }
    if (public == null && rating == null && !item.isLiked && review == null) return

    val description = rating?.let {
        stringResource(R.string.library_rating_value_desc, oneDecimal(it), SCALE_MAX.toString())
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                },
            ),
    ) {
        if (public != null) PublicScore(public)
        if (item.isLiked || rating != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                if (item.isLiked) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = stringResource(R.string.library_meta_liked_desc),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (rating != null) PersonalStars(rating)
            }
        }
        review?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The item's public score, labelled by the IMDb wordmark rather than a star: the star already means
 * the user's own five-star rating on the same line, so the score needed a mark of its own.
 */
@Composable
private fun PublicScore(rating: Double) {
    val text = oneDecimal(rating)
    val description = stringResource(R.string.library_row_rating_desc, text)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Image(
            painter = painterResource(CoreUiR.drawable.ic_imdb),
            contentDescription = null,
            modifier = Modifier
                .height(11.dp)
                .aspectRatio(IMDB_LOGO_RATIO),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** The shared five-star run: same glyphs, fill direction and RTL order as the details control. */
@Composable
private fun PersonalStars(rating: Double) {
    StarRatingDisplay(
        rating = rating,
        starSize = 14.dp,
        modifier = Modifier.clearAndSetSemantics { },
    )
}

private const val IMDB_LOGO_RATIO = 575f / 289.83f

internal fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

/**
 * One image loader for both views: a stored TMDB path goes through the poster helper, while an
 * imported web poster (a local `file://` copy or a raw URL) is handed to the generic loader as-is.
 * A missing poster shows the title placeholder instead of a blank rectangle.
 */
@Composable
internal fun ListItemImage(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    when {
        path.isNullOrBlank() -> Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            PosterPlaceholder(
                title = contentDescription.orEmpty(),
                modifier = Modifier.fillMaxSize(),
            )
        }

        isDirectImage(path) -> TvRemoteImage(
            url = path,
            contentDescription = contentDescription,
            modifier = modifier,
        )

        else -> CoilAsyncPoster(
            path = path,
            contentDescription = contentDescription,
            modifier = modifier,
        )
    }
}

/** True when the stored path is already a loadable URL rather than a TMDB `poster_path`. */
internal fun isDirectImage(path: String): Boolean =
    path.startsWith("file://") ||
        path.startsWith("content://") ||
        path.startsWith("data:") ||
        path.startsWith("http://") ||
        path.startsWith("https://")

private const val SCALE_MAX = 10
