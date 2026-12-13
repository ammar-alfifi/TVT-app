package com.alfifi.tvtracker.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.R

/**
 * Bottom navigation for the three top-level tabs: Explore, Library and the account.
 *
 * Notifications used to own the third slot while it was only a settings page — a master switch and
 * a delivery time. Trakt, Reelgood and Simkl all keep that page inside settings, so it moved there
 * (Profile → Settings → Notifications) and the slot is gone rather than filled with a duplicate.
 *
 * Above [LARGE_FONT_SCALE] the labels are dropped and the tabs are icons alone, each one carrying its
 * name as a content description. Material's bar fixes a single-line label slot, so a wrapped
 * «الملف الشخصي» at fontScale 2.0 was cut in half by the bar's own bounds — abbreviation, which
 * `docs/DESIGN_SYSTEM.md` §7 forbids. An icon with a name is read in full by a screen reader and
 * recognised by sight; a half-drawn word is neither.
 */
@Composable
internal fun TvBottomBar(
    current: NavKey?,
    onSelect: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
    libraryTabModifier: Modifier = Modifier,
    profileTabModifier: Modifier = Modifier,
) {
    val showLabels = LocalDensity.current.fontScale < LARGE_FONT_SCALE
    NavigationBar(modifier = modifier) {
        TvTab(
            selected = current is Home,
            label = stringResource(R.string.nav_browse),
            showLabel = showLabels,
            onClick = { onSelect(Home) },
        ) { description ->
            Icon(imageVector = Icons.Filled.Explore, contentDescription = description)
        }
        TvTab(
            selected = current is Library,
            label = stringResource(R.string.nav_library),
            showLabel = showLabels,
            onClick = { onSelect(Library) },
            modifier = libraryTabModifier,
        ) { description ->
            Icon(imageVector = Icons.Filled.Bookmarks, contentDescription = description)
        }
        TvTab(
            selected = current is Profile,
            label = stringResource(R.string.nav_profile),
            showLabel = showLabels,
            onClick = { onSelect(Profile) },
            modifier = profileTabModifier,
        ) { description ->
            Icon(imageVector = Icons.Filled.Person, contentDescription = description)
        }
    }
}

/**
 * One tab. [icon] receives the content description to wear, and it is null whenever the bar already
 * shows the label: the same word twice is a stutter, not a hint.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.TvTab(
    selected: Boolean,
    label: String,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (description: String?) -> Unit,
) {
    NavigationBarItem(
        modifier = modifier,
        selected = selected,
        onClick = onClick,
        icon = { icon(if (showLabel) null else label) },
        label = if (showLabel) {
            { Text(text = label) }
        } else {
            null
        },
    )
}

/** 1.3 is the largest scale the design system draws labels for; past it the slot cannot hold one. */
private const val LARGE_FONT_SCALE = 1.3f
