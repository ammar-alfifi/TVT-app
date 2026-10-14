package com.alfifi.tvtracker.navigation

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.alfifi.tvtracker.R
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.browse.ui.BrowseRoute
import com.alfifi.tvtracker.feature.browse.ui.person.PersonRoute
import com.alfifi.tvtracker.feature.details.ui.DetailsRoute
import com.alfifi.tvtracker.feature.library.ui.AddToListSheet
import com.alfifi.tvtracker.feature.library.ui.CustomListDetailRoute
import com.alfifi.tvtracker.feature.library.ui.LibraryRoute
import com.alfifi.tvtracker.feature.library.ui.ListEditorRoute
import kotlinx.serialization.Serializable
import java.net.URI

/** Root destinations of the app graph (expanded feature by feature per BUILD_PLAN). */
@Serializable
sealed interface TvKey : NavKey

/** Browse is the first top-level tab. */
@Serializable
data object Home : TvKey

/** Library is the second top-level tab (watchlist / watched / ratings / custom lists). */
@Serializable
data object Library : TvKey

/** Person details, reachable from search results, cast rows and the `tvt://person` deep link. */
@Serializable
data class PersonDetails(val personId: Long) : TvKey

/** Movie/series details, reachable from every card and the `tvt://details` deep link. */
@Serializable
data class Details(val mediaType: String, val mediaId: Long) : TvKey

/** One custom list (drag reorder, export, remove). */
@Serializable
data class CustomListDetail(val listId: Long) : TvKey

/** Create/rename a custom list; a null [listId] means "create". */
@Serializable
data class CustomListEditor(val listId: Long?) : TvKey

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    deepLinkUri: String? = null,
) {
    val backStack = rememberNavBackStack(*startKeys(deepLinkUri))
    val context = LocalContext.current
    val openUrl: (String) -> Unit = remember(context) {
        { url ->
            if (url.isNotBlank()) {
                // External links open in a Custom Tab, never in the app's own task (BUILD_PLAN §6.4).
                runCatching { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) }
            }
        }
    }
    var addToListTarget by remember { mutableStateOf<MediaSummary?>(null) }
    val currentKey = backStack.lastOrNull()

    val openMedia: (MediaSummary) -> Unit = remember(backStack) {
        { media -> backStack.add(Details(mediaType = media.mediaType, mediaId = media.mediaId)) }
    }
    val openPerson: (Long) -> Unit = remember(backStack) {
        { personId -> backStack.add(PersonDetails(personId)) }
    }
    val openList: (Long) -> Unit = remember(backStack) {
        { listId -> backStack.add(CustomListDetail(listId)) }
    }
    val openListEditor: (Long?) -> Unit = remember(backStack) {
        { listId -> backStack.add(CustomListEditor(listId)) }
    }
    val onBack: () -> Unit = remember(backStack) { { backStack.removeLastOrNull() } }
    val onAddToList: (MediaSummary) -> Unit = remember { { media -> addToListTarget = media } }

    val provider = tvEntryProvider(
        onBack = onBack,
        openMedia = openMedia,
        openPerson = openPerson,
        openList = openList,
        openListEditor = openListEditor,
        openUrl = openUrl,
        onAddToList = onAddToList,
    )

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                if (currentKey is Home || currentKey is Library) {
                    TvBottomBar(current = currentKey, onSelect = { backStack.switchToRoot(it) })
                }
            },
        ) { padding ->
            TvNavGraph(
                backStack = backStack,
                onBack = onBack,
                provider = provider,
                modifier = Modifier.padding(padding),
            )
        }

        val target = addToListTarget
        if (target != null) {
            AddToListSheet(media = target, onDismiss = { addToListTarget = null })
        }
    }
}

/** The navigation graph itself, kept separate so the app shell stays readable. */
@Composable
private fun TvNavGraph(
    backStack: List<NavKey>,
    onBack: () -> Unit,
    provider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
) {
    NavDisplay(
        backStack = backStack,
        entryDecorators = navEntryDecorators(),
        entryProvider = provider,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
private fun navEntryDecorators(): List<NavEntryDecorator<NavKey>> = listOf(
    rememberSaveableStateHolderNavEntryDecorator(),
    rememberViewModelStoreNavEntryDecorator(),
)

@Suppress("LongParameterList")
private fun tvEntryProvider(
    onBack: () -> Unit,
    openMedia: (MediaSummary) -> Unit,
    openPerson: (Long) -> Unit,
    openList: (Long) -> Unit,
    openListEditor: (Long?) -> Unit,
    openUrl: (String) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
): (NavKey) -> NavEntry<NavKey> = entryProvider {
    entry<Home> {
        BrowseRoute(
            onPersonClick = openPerson,
            onMediaClick = openMedia,
            onAddToList = onAddToList,
        )
    }
    entry<Library> {
        LibraryRoute(
            onMediaClick = openMedia,
            onListClick = openList,
            onCreateList = { openListEditor(null) },
            onEditList = openListEditor,
        )
    }
    entry<CustomListDetail> { key ->
        CustomListDetailRoute(
            listId = key.listId,
            onBack = onBack,
            onMediaClick = openMedia,
            onEdit = openListEditor,
        )
    }
    entry<CustomListEditor> { key ->
        ListEditorRoute(
            listId = key.listId,
            onBack = onBack,
            onSaveSuccess = onBack,
        )
    }
    entry<PersonDetails> { key ->
        PersonRoute(
            personId = key.personId,
            onBack = onBack,
            onMediaClick = openMedia,
        )
    }
    entry<Details> { key ->
        DetailsRoute(
            mediaType = key.mediaType,
            mediaId = key.mediaId,
            onBack = onBack,
            onPersonClick = openPerson,
            onMediaClick = openMedia,
            onOpenUrl = openUrl,
            onAddToList = onAddToList,
        )
    }
}

/** Bottom navigation for the two top-level tabs; selecting one pops back to the root first. */
@Composable
private fun TvBottomBar(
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
    }
}

/** Pops every pushed destination, then switches the root to [key] when it is not already there. */
private fun MutableList<NavKey>.switchToRoot(key: NavKey) {
    while (size > 1) removeLastOrNull()
    if (lastOrNull() != key) add(key)
}

private fun startKeys(deepLinkUri: String?): Array<NavKey> {
    val target = deepLinkTarget(deepLinkUri) ?: return arrayOf(Home)
    return arrayOf(Home, target)
}

/**
 * Parses `tvt://person?id=NN` and `tvt://details?type=movie|tv&id=NN`.
 *
 * Uses `java.net.URI` (not `android.net.Uri`) so the parser stays unit-testable on the JVM.
 */
internal fun deepLinkTarget(uri: String?): NavKey? {
    val parsed = uri?.let { runCatching { URI(it) }.getOrNull() }
    if (parsed == null || parsed.scheme != DEEP_LINK_SCHEME) return null
    val params = parseQuery(parsed.rawQuery)
    return when (parsed.host) {
        HOST_PERSON -> params[PARAM_ID]?.toLongOrNull()?.let(::PersonDetails)
        HOST_DETAILS -> {
            val mediaId = params[PARAM_ID]?.toLongOrNull()
            val mediaType = params[PARAM_TYPE]?.takeIf { it in MEDIA_TYPES } ?: MEDIA_TYPE_MOVIE
            mediaId?.let { Details(mediaType = mediaType, mediaId = it) }
        }
        else -> null
    }
}

private fun parseQuery(rawQuery: String?): Map<String, String> = rawQuery
    ?.split('&')
    ?.mapNotNull { part ->
        val separator = part.indexOf('=')
        if (separator <= 0) null else part.substring(0, separator) to part.substring(separator + 1)
    }
    ?.toMap()
    .orEmpty()

private const val DEEP_LINK_SCHEME = "tvt"
private const val HOST_PERSON = "person"
private const val HOST_DETAILS = "details"
private const val PARAM_ID = "id"
private const val PARAM_TYPE = "type"
private const val MEDIA_TYPE_MOVIE = "movie"
private val MEDIA_TYPES = setOf(MEDIA_TYPE_MOVIE, "tv")
