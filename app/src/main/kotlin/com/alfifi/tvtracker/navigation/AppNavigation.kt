package com.alfifi.tvtracker.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.alfifi.tvtracker.main.TvHomeRoute
import kotlinx.serialization.Serializable

/** Root destinations of the app graph (expanded feature by feature per BUILD_PLAN). */
@Serializable
sealed interface TvKey : NavKey

/** Stage 1 home entry; expands to the full NavigationSuiteScaffold destinations in Stage 2+. */
@Serializable
data object Home : TvKey

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(Home as NavKey)

    NavDisplay(
        backStack = backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Home> {
                TvHomeRoute()
            }
        },
        onBack = { backStack.removeLastOrNull() },
        modifier = modifier,
    )
}
