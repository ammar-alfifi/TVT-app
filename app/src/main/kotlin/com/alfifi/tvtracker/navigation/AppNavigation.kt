package com.alfifi.tvtracker.navigation

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.alfifi.tvtracker.feature.browse.ui.BrowseRoute
import com.alfifi.tvtracker.feature.browse.ui.person.PersonRoute
import com.alfifi.tvtracker.feature.details.ui.DetailsRoute
import kotlinx.serialization.Serializable
import java.net.URI

/** Root destinations of the app graph (expanded feature by feature per BUILD_PLAN). */
@Serializable
sealed interface TvKey : NavKey

/** Browse is the start destination; the top-level NavigationSuiteScaffold arrives with more tabs. */
@Serializable
data object Home : TvKey

/** Person details, reachable from search results, cast rows and the `tvt://person` deep link. */
@Serializable
data class PersonDetails(val personId: Long) : TvKey

/** Movie/series details, reachable from every card and the `tvt://details` deep link. */
@Serializable
data class Details(val mediaType: String, val mediaId: Long) : TvKey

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
                    onMediaClick = { media ->
                        backStack.add(Details(mediaType = media.mediaType, mediaId = media.mediaId))
                    },
                )
            }
            entry<PersonDetails> { key ->
                PersonRoute(
                    personId = key.personId,
                    onBack = { backStack.removeLastOrNull() },
                    onMediaClick = { media ->
                        backStack.add(Details(mediaType = media.mediaType, mediaId = media.mediaId))
                    },
                )
            }
            entry<Details> { key ->
                DetailsRoute(
                    mediaType = key.mediaType,
                    mediaId = key.mediaId,
                    onBack = { backStack.removeLastOrNull() },
                    onPersonClick = { personId -> backStack.add(PersonDetails(personId)) },
                    onMediaClick = { media ->
                        backStack.add(Details(mediaType = media.mediaType, mediaId = media.mediaId))
                    },
                    onOpenUrl = openUrl,
                )
            }
        },
        onBack = { backStack.removeLastOrNull() },
        modifier = modifier,
    )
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
