package com.alfifi.tvtracker.navigation

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.title
import com.alfifi.tvtracker.feature.auth.CloudAccountRoute
import com.alfifi.tvtracker.feature.browse.ui.BrowseRoute
import com.alfifi.tvtracker.feature.browse.ui.person.PersonRoute
import com.alfifi.tvtracker.feature.details.ui.DetailsRoute
import com.alfifi.tvtracker.feature.explore.ui.ExploreRoute
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.ui.AddToListSheet
import com.alfifi.tvtracker.feature.library.ui.CustomListDetailRoute
import com.alfifi.tvtracker.feature.library.ui.LibraryRoute
import com.alfifi.tvtracker.feature.library.ui.ListEditorRoute
import com.alfifi.tvtracker.feature.library.ui.PinnedListDetailRoute
import com.alfifi.tvtracker.feature.library.ui.SharedListRoute
import com.alfifi.tvtracker.feature.library.ui.SmartListEditorRoute
import com.alfifi.tvtracker.feature.notifications.ui.NotificationsRoute
import com.alfifi.tvtracker.feature.profile.BadgeWatcherViewModel
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.ui.BadgesRoute
import com.alfifi.tvtracker.feature.profile.ui.ProfileRoute
import com.alfifi.tvtracker.feature.profile.ui.SharedProfileRoute
import com.alfifi.tvtracker.feature.profile.ui.WatchLogRoute
import com.alfifi.tvtracker.feature.settings.SettingsRoute
import com.alfifi.tvtracker.onboarding.OnboardingRoute
import com.alfifi.tvtracker.onboarding.OnboardingViewModel
import com.alfifi.tvtracker.feature.profile.R as ProfileR

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    deepLinkUri: String? = null,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val onboardingCompleted by viewModel.onboardingCompleted.collectAsStateWithLifecycle()
    // Hold off until the first DataStore read lands: the start keys depend on the tour flag.
    if (onboardingCompleted == null) {
        Box(modifier = modifier.fillMaxSize())
        return
    }
    val backStack = rememberNavBackStack(*startKeys(deepLinkUri, onboardingCompleted == true))
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val currentKey = backStack.lastOrNull()
    var addToListTarget by remember { mutableStateOf<MediaSummary?>(null) }

    val openUrl: (String) -> Unit = remember(context) {
        { url ->
            if (url.isNotBlank()) {
                // External links open in a Custom Tab, never in the app's own task.
                runCatching { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) }
            }
        }
    }
    val onAddToList: (MediaSummary) -> Unit = remember {
        { media: MediaSummary -> addToListTarget = media }
    }
    val actions = rememberNavActions(backStack)
    val provider = remember(actions, openUrl, onAddToList) {
        tvEntryProvider(actions = actions, openUrl = openUrl, onAddToList = onAddToList)
    }
    val unreadNotifications = rememberUnreadNotificationCount(deepLinkUri)

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                val isTopLevel = currentKey is Home || currentKey is Library ||
                    currentKey is Notifications || currentKey is Profile
                if (isTopLevel) {
                    TvBottomBar(
                        current = currentKey,
                        unreadCount = unreadNotifications,
                        onSelect = { backStack.switchToRoot(it) },
                    )
                }
            },
        ) { padding ->
            TvNavGraph(
                backStack = backStack,
                onBack = actions.onBack,
                provider = provider,
                // `padding` already reserves the status bar, so the insets it covers are consumed
                // here: otherwise every screen's own TopAppBar adds the status-bar inset a second
                // time and wastes ~68dp of height above its title.
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding),
            )
        }

        val target = addToListTarget
        if (target != null) {
            AddToListSheet(media = target, onDismiss = { addToListTarget = null })
        }

        BadgeUnlockNotifier(hostState = snackbarHostState)
    }
}

/** Announces freshly earned badges; the watcher persists them before emitting. */
@Composable
private fun BadgeUnlockNotifier(
    hostState: SnackbarHostState,
    viewModel: BadgeWatcherViewModel = hiltViewModel(),
) {
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.unlocked.collect { badge ->
            hostState.showSnackbar(resources.getString(ProfileR.string.badges_unlocked_message, badge.title))
        }
    }
}

/** Navigation callbacks bundled so the graph builder stays a short, readable call. */
private class NavActions(
    val openMedia: (MediaSummary) -> Unit,
    val openDetails: (String, Long) -> Unit,
    val openPerson: (Long) -> Unit,
    val openList: (Long) -> Unit,
    val openListEditor: (Long?) -> Unit,
    val openSmartListEditor: (Long?) -> Unit,
    val openBadges: () -> Unit,
    val openCloud: () -> Unit,
    val openSettings: () -> Unit,
    val openTour: () -> Unit,
    val finishTour: () -> Unit,
    val tourRestore: () -> Unit,
    val openNotifications: () -> Unit,
    val openLibrary: (ProfileLibrarySection) -> Unit,
    val openPinnedList: (PinnedListKind) -> Unit,
    val openWatchLog: () -> Unit,
    val openGrid: (ExploreSectionType?, MediaKind, Boolean) -> Unit,
    val onBack: () -> Unit,
)

@Composable
private fun rememberNavActions(backStack: NavBackStack<NavKey>): NavActions = remember(backStack) {
    NavActions(
        openMedia = { media -> backStack.add(Details(mediaType = media.mediaType, mediaId = media.mediaId)) },
        openDetails = { mediaType, mediaId -> backStack.add(Details(mediaType = mediaType, mediaId = mediaId)) },
        openPerson = { personId -> backStack.add(PersonDetails(personId)) },
        openList = { listId -> backStack.add(CustomListDetail(listId)) },
        openListEditor = { listId -> backStack.add(CustomListEditor(listId)) },
        openSmartListEditor = { listId -> backStack.add(SmartListEditor(listId)) },
        openBadges = { backStack.add(Badges) },
        openCloud = { backStack.add(CloudAccount) },
        openSettings = { backStack.add(Settings) },
        openTour = { backStack.add(Onboarding) },
        finishTour = { backStack.remove(Onboarding) },
        tourRestore = {
            backStack.remove(Onboarding)
            backStack.add(CloudAccount)
        },
        openNotifications = { backStack.switchToRoot(Notifications) },
        openLibrary = { section -> backStack.add(PinnedList(section.toPinnedList().key)) },
        openPinnedList = { kind -> backStack.add(PinnedList(kind.key)) },
        openWatchLog = { backStack.add(WatchLog) },
        openGrid = { section, kind, openSearch ->
            backStack.add(BrowseGrid(section = section, kind = kind, openSearch = openSearch))
        },
        onBack = { backStack.removeLastOrNull() },
    )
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
        transitionSpec = {
            fadeIn(tween(PAGE_FADE_MILLIS)) togetherWith fadeOut(tween(PAGE_FADE_MILLIS))
        },
        modifier = modifier,
    )
}

@Composable
private fun navEntryDecorators(): List<NavEntryDecorator<NavKey>> = listOf(
    rememberSaveableStateHolderNavEntryDecorator(),
    rememberViewModelStoreNavEntryDecorator(),
)

private fun tvEntryProvider(
    actions: NavActions,
    openUrl: (String) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
): (NavKey) -> NavEntry<NavKey> = entryProvider {
    topLevelEntries(actions = actions, onAddToList = onAddToList)
    pushedEntries(actions = actions, openUrl = openUrl, onAddToList = onAddToList)
}

/** The three bottom-navigation roots. */
private fun EntryProviderScope<NavKey>.topLevelEntries(
    actions: NavActions,
    onAddToList: (MediaSummary) -> Unit,
) {
    entry<Home> {
        ExploreRoute(
            onMediaClick = actions.openMedia,
            onAddToList = onAddToList,
            onSeeAllSection = { section, kind -> actions.openGrid(section, kind, false) },
            onSearchClick = { kind -> actions.openGrid(null, kind, true) },
        )
    }
    entry<Library> {
        LibraryRoute(
            onMediaClick = actions.openMedia,
            onListClick = actions.openList,
            onCreateList = { actions.openListEditor(null) },
            onCreateSmartList = { actions.openSmartListEditor(null) },
            onEditList = actions.openListEditor,
            onEditSmartList = actions.openSmartListEditor,
            onPinnedListClick = actions.openPinnedList,
        )
    }
    entry<Profile> {
        ProfileRoute(
            onMediaClick = actions.openMedia,
            onBadges = actions.openBadges,
            onOpenLibrary = actions.openLibrary,
            onOpenWatchLog = actions.openWatchLog,
            onOpenCloud = actions.openCloud,
            onOpenSettings = actions.openSettings,
        )
    }
    entry<Notifications> {
        NotificationsRoute(onMediaClick = actions.openDetails)
    }
}

/** Everything reachable on top of a root: badges, shared profiles, lists, people and details. */
private fun EntryProviderScope<NavKey>.pushedEntries(
    actions: NavActions,
    openUrl: (String) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
) {
    entry<Badges> {
        BadgesRoute(onBack = actions.onBack)
    }
    entry<Onboarding> {
        OnboardingRoute(
            onDone = actions.finishTour,
            onRestoreFromCloud = actions.tourRestore,
        )
    }
    entry<BrowseGrid> { key ->
        BrowseRoute(
            onPersonClick = actions.openPerson,
            onMediaClick = actions.openMedia,
            onAddToList = onAddToList,
            section = key.section,
            kind = key.kind,
            title = key.section?.title(),
            openSearch = key.openSearch,
            onBack = actions.onBack,
        )
    }
    entry<SharedProfile> { key ->
        SharedProfileRoute(payload = key.data, onBack = actions.onBack)
    }
    entry<SharedList> { key ->
        SharedListRoute(payload = key.data, onBack = actions.onBack)
    }
    editorEntries(actions)
    entry<CustomListDetail> { key ->
        CustomListDetailRoute(
            listId = key.listId,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
            onEdit = actions.openListEditor,
            onEditSmart = actions.openSmartListEditor,
        )
    }
    entry<PersonDetails> { key ->
        PersonRoute(
            personId = key.personId,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
        )
    }
    pinnedEntries(actions)
    entry<Details> { key ->
        DetailsRoute(
            mediaType = key.mediaType,
            mediaId = key.mediaId,
            onBack = actions.onBack,
            onPersonClick = actions.openPerson,
            onMediaClick = actions.openMedia,
            onOpenUrl = openUrl,
            onAddToList = onAddToList,
        )
    }
    accountEntries(actions)
}

/** The pinned lists and the watch log: the two destinations that moved out of the library tabs. */
private fun EntryProviderScope<NavKey>.pinnedEntries(actions: NavActions) {
    entry<PinnedList> { key ->
        PinnedListDetailRoute(
            kind = PinnedListKind.fromKey(key.kind) ?: PinnedListKind.WATCHLIST,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
        )
    }
    entry<WatchLog> {
        WatchLogRoute(
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
        )
    }
}

/** The account and settings destinations, kept together because they are one journey. */
private fun EntryProviderScope<NavKey>.accountEntries(actions: NavActions) {
    entry<CloudAccount> {
        CloudAccountRoute(onBack = actions.onBack)
    }
    entry<Settings> {
        SettingsRoute(
            onBack = actions.onBack,
            onOpenNotifications = actions.openNotifications,
            onOpenCloudAccount = actions.openCloud,
            onOpenTour = actions.openTour,
        )
    }
}

/** The two list editors: a plain list's name/cover, a smart list's rules. */
private fun EntryProviderScope<NavKey>.editorEntries(actions: NavActions) {
    entry<CustomListEditor> { key ->
        ListEditorRoute(
            listId = key.listId,
            onBack = actions.onBack,
            onSaveSuccess = actions.onBack,
        )
    }
    entry<SmartListEditor> { key ->
        SmartListEditorRoute(
            listId = key.listId,
            onBack = actions.onBack,
            onSaveSuccess = actions.onBack,
        )
    }
}

/** Pops every pushed destination, then switches the root to [key] when it is not already there. */
private fun MutableList<NavKey>.switchToRoot(key: NavKey) {
    if (lastOrNull() == key) return
    while (size > 1) removeLastOrNull()
    if (lastOrNull() != key) add(key)
}

private fun ProfileLibrarySection.toPinnedList(): PinnedListKind = when (this) {
    ProfileLibrarySection.WATCHLIST -> PinnedListKind.WATCHLIST
    ProfileLibrarySection.WATCHED -> PinnedListKind.WATCHED
    ProfileLibrarySection.RATED -> PinnedListKind.RATED
}

/**
 * The initial back stack: a deep-link target sits on top of [Home] and skips the tour, otherwise
 * the first launch shows [Onboarding] above [Home] until [onboardingCompleted] is set.
 */
internal fun startKeys(deepLinkUri: String?, onboardingCompleted: Boolean): Array<NavKey> {
    val target = deepLinkTarget(deepLinkUri)
    if (target != null) return arrayOf(Home, target)
    return if (onboardingCompleted) arrayOf(Home) else arrayOf(Home, Onboarding)
}

/** The default page cross-fade; removed by the “reduce motion” preference. */
private const val PAGE_FADE_MILLIS = 180
