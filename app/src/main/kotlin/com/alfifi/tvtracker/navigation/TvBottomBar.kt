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
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.R

/** Bottom navigation for the three top-level tabs. */
@Composable
internal fun TvBottomBar(
    current: NavKey?,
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
            onClick = { onSelect(Library) },
            icon = { Icon(imageVector = Icons.Filled.Bookmarks, contentDescription = null) },
            label = { Text(text = stringResource(R.string.nav_library)) },
        )
        NavigationBarItem(
            selected = current is Profile,
            onClick = { onSelect(Profile) },
            icon = { Icon(imageVector = Icons.Filled.Person, contentDescription = null) },
            label = { Text(text = stringResource(R.string.nav_profile)) },
        )
    }
}
