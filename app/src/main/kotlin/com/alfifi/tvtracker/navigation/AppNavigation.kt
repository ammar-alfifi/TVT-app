package com.alfifi.tvtracker.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.alfifi.tvtracker.feature.browse.ui.BrowseRoute
import com.alfifi.tvtracker.feature.browse.ui.person.PersonRoute
import kotlinx.serialization.Serializable

/** Root destinations of the app graph (expanded feature by feature per BUILD_PLAN). */
@Serializable
sealed interface TvKey : NavKey

/** Browse is the start destination; the top-level NavigationSuiteScaffold arrives with more tabs. */
@Serializable
data object Home : TvKey

/** Person details, reachable from search results (and the demo deep link). */
@Serializable
data class PersonDetails(val personId: Long) : TvKey

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    deepLinkPersonId: Long? = null,
) {
    val startKeys: Array<NavKey> = if (deepLinkPersonId != null) {
        arrayOf(Home, PersonDetails(deepLinkPersonId))
    } else {
        arrayOf(Home)
    }
    val backStack = rememberNavBackStack(*startKeys)

    NavDisplay(
        backStack = backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Home> {
                BrowseRoute(
                    onPersonClick = { personId -> backStack.add(PersonDetails(personId)) },
                )
            }
            entry<PersonDetails> { details ->
                PersonRoute(
                    personId = details.personId,
                    onBack = { backStack.removeLastOrNull() },
                    onMediaClick = { /* Stage 3: navigate to details */ },
                )
            }
        },
        onBack = { backStack.removeLastOrNull() },
        modifier = modifier,
    )
}
