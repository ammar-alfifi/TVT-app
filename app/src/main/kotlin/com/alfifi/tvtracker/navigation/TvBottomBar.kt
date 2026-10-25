package com.alfifi.tvtracker.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.R

/** Bottom navigation for the top-level tabs, with the unread badge on the alerts tab. */
@Composable
internal fun TvBottomBar(
    current: NavKey?,
    unreadCount: Int,
    onSelect: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(modifier = modifier) {
        NavigationBarItem(
            selected = current is Home,
            onClick = { onSelect(Home) },
            icon = { Icon(imageVector = Icons.Filled.Explore, contentDescription = null) },
            label = { Text(text = stringResource(R.string.nav_browse)) },
        )
        NavigationBarItem(
            selected = current is Library,
            onClick = { onSelect(Library(tab = (current as? Library)?.tab)) },
            icon = { Icon(imageVector = Icons.Filled.Bookmarks, contentDescription = null) },
            label = { Text(text = stringResource(R.string.nav_library)) },
        )
        NavigationBarItem(
            selected = current is Notifications,
            onClick = { onSelect(Notifications) },
            icon = {
                BadgedBox(
                    badge = {
                        if (unreadCount > 0) {
                            Badge {
                                Text(text = if (unreadCount > BADGE_MAX) "$BADGE_MAX+" else unreadCount.toString())
                            }
                        }
                    },
                ) {
                    Icon(imageVector = Icons.Filled.Notifications, contentDescription = null)
                }
            },
            label = { Text(text = stringResource(R.string.nav_notifications)) },
        )
        NavigationBarItem(
            selected = current is Profile,
            onClick = { onSelect(Profile) },
            icon = { Icon(imageVector = Icons.Filled.Person, contentDescription = null) },
            label = { Text(text = stringResource(R.string.nav_profile)) },
        )
    }
}

private const val BADGE_MAX = 9
