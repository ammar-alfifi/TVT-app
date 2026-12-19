package com.alfifi.tvtracker.navigation

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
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
import com.alfifi.tvtracker.R
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.title
import com.alfifi.tvtracker.feature.browse.ui.BrowseRoute
import com.alfifi.tvtracker.feature.browse.ui.person.PersonRoute
import com.alfifi.tvtracker.feature.details.ui.DetailsRoute
import com.alfifi.tvtracker.feature.explore.ui.ExploreRoute
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.RatedCategory
import com.alfifi.tvtracker.feature.library.ui.AddToListSheet
import com.alfifi.tvtracker.feature.library.ui.CustomListDetailRoute
import com.alfifi.tvtracker.feature.library.ui.LibraryRoute
import com.alfifi.tvtracker.feature.library.ui.ListEditorRoute
import com.alfifi.tvtracker.feature.library.ui.PinnedListDetailRoute
import com.alfifi.tvtracker.feature.library.ui.SmartListEditorRoute
import com.alfifi.tvtracker.feature.notifications.ui.NotificationsRoute
import com.alfifi.tvtracker.feature.profile.BadgeWatcherViewModel
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.PublicProfileViewModel
import com.alfifi.tvtracker.feature.profile.ui.BadgesRoute
import com.alfifi.tvtracker.feature.profile.ui.ProfileRoute
import com.alfifi.tvtracker.feature.profile.ui.WatchLogRoute
import com.alfifi.tvtracker.feature.settings.SettingsRoute
import com.alfifi.tvtracker.tour.FirstRunTourCard
import com.alfifi.tvtracker.tour.FirstRunTourHandle
import com.alfifi.tvtracker.tour.FirstRunTourTargets
import com.alfifi.tvtracker.tour.FirstRunTourViewModel
import com.alfifi.tvtracker.tour.FirstRunTourWelcomeCard
import com.alfifi.tvtracker.tour.firstRunTourStep
import kotlinx.coroutines.delay
import ly.com.tahaben.showcase_layout_compose.model.Gravity
import ly.com.tahaben.showcase_layout_compose.model.MsgAnimation
import ly.com.tahaben.showcase_layout_compose.model.ShowcaseMsg
import ly.com.tahaben.showcase_layout_compose.model.TargetShape
import ly.com.tahaben.showcase_layout_compose.ui.ShowcaseLayout
import ly.com.tahaben.showcase_layout_compose.ui.ShowcaseLayoutDefaults

@Suppress("LongMethod", "CyclomaticComplexMethod") // the shell in one place
@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    deepLinkRequest: DeepLinkRequest? = null,
    tourViewModel: FirstRunTourViewModel = hiltViewModel(),
    // Created at the activity root, above every tab: the watcher checks badges after every
    // stats change for the life of the process, whichever screen the user is on.
    badgeWatcher: BadgeWatcherViewModel = hiltViewModel(),
    // One instance for the public profile and all its section screens: opening a section and
    // coming back must reuse the loaded profile (and its enrichment), never refetch it.
    publicProfileViewModel: PublicProfileViewModel = hiltViewModel(),
) {
    val tourSeen by tourViewModel.tourSeen.collectAsStateWithLifecycle()
    // Hold off until the first DataStore read lands: whether the tour starts depends on the flag,
    // and flashing the home tab first would show the very screen the tour then covers.
    if (tourSeen == null) {
        Box(modifier = modifier.fillMaxSize())
        return
    }
    // One back stack per tab, all remembered: a tab keeps its pushed screens, its scroll positions
    // and its ViewModels while another tab is on screen. The home stack is the only one that can
    // start on a deep link; the other tabs start on their root.
    val homeStack = rememberNavBackStack(
        *startKeys(deepLinkRequest?.uri),
    )
    val libraryStack = rememberNavBackStack(Library)
    val profileStack = rememberNavBackStack(Profile)
    val stacks = remember(homeStack, libraryStack, profileStack) {
        listOf(homeStack, libraryStack, profileStack)
    }
    // Each tab owns its entry state and ViewModels: switching tabs disposes the other display but
    // these decorators stay, so scroll positions, dialogs and ViewModels come back unchanged.
    val homeDecorators = rememberTabEntryDecorators()
    val libraryDecorators = rememberTabEntryDecorators()
    val profileDecorators = rememberTabEntryDecorators()
    val tabDecorators = remember(homeDecorators, libraryDecorators, profileDecorators) {
        listOf(homeDecorators, libraryDecorators, profileDecorators)
    }
    var activeTab by rememberSaveable { mutableIntStateOf(TAB_HOME) }
    // Saved state outlives the bar: a device that last ran the four-tab build restores an index
    // that no longer exists, and indexing the stacks with it would crash on the first frame.
    val activeIndex = safeTabIndex(activeTab, stacks.size)
    // Normalising through an unconditional write keeps the branch out of this already-complex
    // composition: setting it to the value it already has is a no-op replay.
    LaunchedEffect(activeIndex) { activeTab = activeIndex }
    val activeStack = stacks[activeIndex]

    // The first-run spotlight tour: an overlay on this shell, started once for a brand-new
    // install (never over a deep-link destination, never off the home root) and on demand from
    // Settings. Finishing or skipping either way ends in the same onFinish, which marks the
    // tour seen — a skipped tour is not offered again.
    val startsFromDeepLink = remember { deepLinkTarget(deepLinkRequest?.uri) != null }
    var isShowcasing by rememberSaveable { mutableStateOf(false) }
    var tourReplayRequested by rememberSaveable { mutableStateOf(false) }
    val tourHandle = remember { FirstRunTourHandle() }
    val tourTargets = remember { FirstRunTourTargets() }
    val tourEligible = tourSeen == false && !startsFromDeepLink
    // Starting is keyed on the tab and the home stack's depth: navigating away mid-delay cancels
    // the start, and coming back re-keys it. The longer replay delay lets the showcase layout
    // finish resetting its step counter after a tour that ended moments ago.
    LaunchedEffect(tourEligible, tourReplayRequested, activeIndex, activeStack.size) {
        if (isTourStartBlocked(tourEligible, tourReplayRequested, activeIndex, activeStack.size)) {
            return@LaunchedEffect
        }
        delay(if (tourReplayRequested) TOUR_REPLAY_DELAY_MS else TOUR_START_DELAY_MS)
        isShowcasing = true
    }
    // A deep link landing mid-tour pushes a destination the tour cannot highlight; end the tour
    // through its own skip path so its state resets cleanly instead of stranding the overlay.
    LaunchedEffect(activeIndex, activeStack.size) {
        if (isShowcasing && (activeIndex != TAB_HOME || activeStack.size != 1)) {
            tourHandle.scope?.skip()
        }
    }
    BackHandler(enabled = isShowcasing) { tourHandle.scope?.skip() }
    val replayTour: () -> Unit = remember(homeStack) {
        {
            while (homeStack.size > 1) homeStack.removeLastOrNull()
            activeTab = TAB_HOME
            tourReplayRequested = true
        }
    }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val detailsOwnsSnackbar = activeStack.lastOrNull() is Details
    val suppressBadgeSnackbar by rememberUpdatedState(detailsOwnsSnackbar)
    LaunchedEffect(badgeWatcher) {
        badgeWatcher.announceUnlocked(snackbarHostState, context) { suppressBadgeSnackbar }
    }
    var addToListTarget by remember { mutableStateOf<MediaSummary?>(null) }

    val openUrl: (String) -> Unit = remember(context) {
        { url ->
            val trimmed = url.trim()
            if (isOpenableExternalUrl(trimmed)) {
                // External links open in a Custom Tab, never in the app's own task; a device
                // without Custom Tabs support falls back to the default browser.
                val parsed = Uri.parse(trimmed)
                val opened = runCatching {
                    CustomTabsIntent.Builder().build().launchUrl(context, parsed)
                }.isSuccess
                if (!opened) {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, parsed)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
        }
    }
    val onAddToList: (MediaSummary) -> Unit = remember {
        { media: MediaSummary -> addToListTarget = media }
    }
    val openLibraryTab: () -> Unit = remember { { activeTab = TAB_LIBRARY } }
    val openExploreTab: () -> Unit = remember { { activeTab = TAB_HOME } }

    // Incoming links — the cold start's intent and every later one (singleTop + onNewIntent) —
    // go through one door: the destination lands on the home stack exactly as `startKeys` built
    // it cold, whatever tab was showing; the library is the one target that owns its own tab.
    // The token makes the same link work a second time, and starting one below it lets the cold
    // link be answered (a notice for a broken one) exactly once. A link this app cannot open is
    // reported in Arabic instead of being swallowed in silence.
    val invalidLinkMessage = stringResource(R.string.deep_link_invalid)
    val largeLinkMessage = stringResource(R.string.deep_link_too_large)
    val incompleteCloudLinkMessage = stringResource(R.string.deep_link_incomplete_cloud_profile)
    val legacyListLinkMessage = stringResource(R.string.deep_link_legacy_list)
    val routeLinkTarget: (NavKey) -> Unit = { target ->
        if (target == Library) {
            if (homeStack.lastOrNull() == Library) homeStack.removeLastOrNull()
            activeTab = TAB_LIBRARY
        } else {
            if (homeStack.lastOrNull() != target) homeStack.add(target)
            activeTab = TAB_HOME
        }
    }
    var handledToken by rememberSaveable {
        mutableLongStateOf((deepLinkRequest?.token ?: 0L) - 1L)
    }
    LaunchedEffect(deepLinkRequest?.token) {
        val request = deepLinkRequest ?: return@LaunchedEffect
        if (request.token <= handledToken) return@LaunchedEffect
        handledToken = request.token
        when (val outcome = deepLinkOutcome(request.uri)) {
            is DeepLinkOutcome.Target -> routeLinkTarget(outcome.key)
            is DeepLinkOutcome.Invalid -> snackbarHostState.showSnackbar(
                when (outcome.reason) {
                    InvalidReason.TOO_LARGE -> largeLinkMessage
                    InvalidReason.INCOMPLETE_CLOUD_PROFILE -> incompleteCloudLinkMessage
                    InvalidReason.LEGACY_LIST_LINK -> legacyListLinkMessage
                    InvalidReason.UNRECOGNIZED -> invalidLinkMessage
                },
            )
            DeepLinkOutcome.Ignored -> Unit
        }
    }

    // Back on a tab root returns to Explore; back on the Explore root leaves the app.
    BackHandler(enabled = activeStack.size <= 1 && activeTab != TAB_HOME) {
        activeTab = TAB_HOME
    }

    Box(modifier = modifier.fillMaxSize()) {
        // The tour wraps the whole shell scaffold, bar included: only then can it dim the bottom
        // bar and highlight its tabs. The two Explore targets are published into [tourTargets]
        // because the Nav3 entry provider is built outside this content lambda (see its doc).
        ShowcaseLayout(
            isShowcasing = isShowcasing,
            onFinish = {
                isShowcasing = false
                tourReplayRequested = false
                tourViewModel.markSeen()
            },
            greeting = ShowcaseMsg(enterAnim = MsgAnimation.FadeInOut(WELCOME_FADE_MS)) {
                FirstRunTourWelcomeCard(scope = this, handle = tourHandle)
            },
            targetShape = TargetShape.ROUNDED_RECTANGLE,
            cornerRadius = TourCornerRadius,
            animationDuration = TOUR_ANIMATION_MS,
            colors = ShowcaseLayoutDefaults.colors(
                overlayColor = MaterialTheme.colorScheme.scrim.copy(alpha = TOUR_OVERLAY_ALPHA),
            ),
        ) {
            val searchTitle = stringResource(R.string.tour_search_title)
            val searchBody = stringResource(R.string.tour_search_body)
            val watchTitle = stringResource(R.string.tour_watch_title)
            val watchBody = stringResource(R.string.tour_watch_body)
            val libraryTitle = stringResource(R.string.tour_library_title)
            val libraryBody = stringResource(R.string.tour_library_body)
            val profileTitle = stringResource(R.string.tour_profile_title)
            val profileBody = stringResource(R.string.tour_profile_body)
            // Remembered messages: rebuilding them every recomposition republished fresh tour
            // modifiers through the holder and invalidated the whole Explore entry each time.
            val searchMessage = remember(searchTitle, searchBody) {
                firstRunTourStep(Gravity.Bottom) {
                    FirstRunTourCard(
                        step = STEP_SEARCH,
                        total = TOUR_STEPS,
                        title = searchTitle,
                        body = searchBody,
                        scope = this,
                        handle = tourHandle,
                    )
                }
            }
            val watchMessage = remember(watchTitle, watchBody) {
                firstRunTourStep(Gravity.Bottom) {
                    FirstRunTourCard(
                        step = STEP_WATCH,
                        total = TOUR_STEPS,
                        title = watchTitle,
                        body = watchBody,
                        scope = this,
                        handle = tourHandle,
                    )
                }
            }
            val libraryMessage = remember(libraryTitle, libraryBody) {
                firstRunTourStep(Gravity.Top) {
                    FirstRunTourCard(
                        step = STEP_LIBRARY,
                        total = TOUR_STEPS,
                        title = libraryTitle,
                        body = libraryBody,
                        scope = this,
                        handle = tourHandle,
                    )
                }
            }
            val profileMessage = remember(profileTitle, profileBody) {
                firstRunTourStep(Gravity.Top) {
                    FirstRunTourCard(
                        step = STEP_PROFILE,
                        total = TOUR_STEPS,
                        title = profileTitle,
                        body = profileBody,
                        scope = this,
                        handle = tourHandle,
                    )
                }
            }
            SideEffect {
                tourTargets.searchAction = Modifier.showcase(STEP_SEARCH, searchMessage)
                tourTargets.hero = Modifier.showcase(STEP_WATCH, watchMessage)
            }
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    // The bar belongs to a tab root. A pushed screen (a list, details, the account…)
                    // owns the whole height and, where it is not a root by nature, draws a back arrow.
                    if (activeStack.size <= 1) {
                        TvBottomBar(
                            current = tabKey(activeIndex),
                            onSelect = { key ->
                                val index = tabIndexOf(key) ?: return@TvBottomBar
                                if (index == activeIndex) {
                                    // Re-selecting the current tab walks back to its root.
                                    while (activeStack.size > 1) activeStack.removeLastOrNull()
                                } else {
                                    activeTab = index
                                }
                            },
                            libraryTabModifier = Modifier.showcase(STEP_LIBRARY, libraryMessage),
                            profileTabModifier = Modifier.showcase(STEP_PROFILE, profileMessage),
                        )
                    }
                },
            ) { padding ->
                // `padding` already reserves the status bar, so the insets it covers are consumed
                // here: otherwise every screen's own TopAppBar adds the status-bar inset a second
                // time and wastes ~68dp of height above its title.
                val contentModifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
                val actions = rememberNavActions(
                    activeStack,
                    openLibraryTab,
                    openExploreTab,
                    tourTargets,
                    replayTour,
                )
                val provider = remember(actions, openUrl, onAddToList, publicProfileViewModel) {
                    tvEntryProvider(
                        actions = actions,
                        openUrl = openUrl,
                        onAddToList = onAddToList,
                        publicProfileViewModel = publicProfileViewModel,
                    )
                }
                TabDisplay(
                    stack = activeStack,
                    actions = actions,
                    provider = provider,
                    decorators = tabDecorators[activeIndex],
                    modifier = contentModifier,
                )
            }
        }

        val target = addToListTarget
        if (target != null) {
            AddToListSheet(media = target, onDismiss = { addToListTarget = null })
        }
    }
}

/** Draws one tab's stack with the tab's own saveable state and ViewModel stores. */
@Composable
private fun TabDisplay(
    stack: NavBackStack<NavKey>,
    actions: NavActions,
    provider: (NavKey) -> NavEntry<NavKey>,
    decorators: List<NavEntryDecorator<NavKey>>,
    modifier: Modifier = Modifier,
) {
    NavDisplay(
        backStack = stack,
        entryDecorators = decorators,
        entryProvider = provider,
        onBack = actions.onBack,
        transitionSpec = {
            fadeIn(tween(PAGE_FADE_MILLIS)) togetherWith fadeOut(tween(PAGE_FADE_MILLIS))
        },
        modifier = modifier,
    )
}

/**
 * The saveable-state and ViewModel decorators of one tab.
 *
 * They are created here, above the display, so they survive a tab switch: the display unmounts,
 * the decorators keep every entry's saved UI state and ViewModel store. A real pop inside the tab
 * still clears that entry, because the decorator watches the tab's own back stack.
 */
@Composable
private fun rememberTabEntryDecorators(): List<NavEntryDecorator<NavKey>> {
    val owner = remember { TabViewModelStoreOwner() }
    DisposableEffect(owner) {
        onDispose { owner.viewModelStore.clear() }
    }
    return listOf(
        rememberSaveableStateHolderNavEntryDecorator(),
        rememberViewModelStoreNavEntryDecorator(viewModelStoreOwner = owner),
    )
}

/** A ViewModel store that belongs to one tab instead of the activity. */
private class TabViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** Navigation callbacks bundled so the graph builder stays a short, readable call. */
internal class NavActions(
    val openMedia: (MediaSummary) -> Unit,
    val openPerson: (Long) -> Unit,
    val openList: (Long) -> Unit,
    val openListEditor: (Long?) -> Unit,
    val openSmartListEditor: (Long?) -> Unit,
    val openBadges: () -> Unit,
    val openCloud: () -> Unit,
    val openSettings: () -> Unit,
    val replayTour: () -> Unit,
    val tourTargets: FirstRunTourTargets,
    val openNotifications: () -> Unit,
    val openLibrary: (ProfileLibrarySection) -> Unit,
    val openPinnedList: (PinnedListKind) -> Unit,
    val openRatedCategory: (RatedCategory) -> Unit,
    val openWatchLog: () -> Unit,
    val openGrid: (ExploreSectionType?, MediaKind, Boolean, Boolean) -> Unit,
    val openLibraryTab: () -> Unit,
    val openExploreTab: () -> Unit,
    val onBack: () -> Unit,
    /** The one push rule, exposed for entries that must open a destination built from their own key. */
    val pushKey: (NavKey) -> Unit,
)

@Composable
private fun rememberNavActions(
    backStack: NavBackStack<NavKey>,
    onOpenLibraryTab: () -> Unit,
    onOpenExploreTab: () -> Unit,
    tourTargets: FirstRunTourTargets,
    onReplayTour: () -> Unit,
): NavActions = remember(backStack, onOpenLibraryTab, onOpenExploreTab, tourTargets, onReplayTour) {
    // One push rule for the whole graph: a second tap on the poster that is already open — or on
    // the title a «مشابه» rail shows — used to append an identical entry, so Back re-showed the
    // same screen and the user had to press it twice. The deep-link path already guarded itself.
    val push: (NavKey) -> Unit = { key -> if (backStack.lastOrNull() != key) backStack.add(key) }
    NavActions(
        openMedia = { media -> push(Details(mediaType = media.mediaType, mediaId = media.mediaId)) },
        openPerson = { personId -> push(PersonDetails(personId)) },
        openList = { listId -> push(CustomListDetail(listId)) },
        openListEditor = { listId -> push(CustomListEditor(listId)) },
        openSmartListEditor = { listId -> push(SmartListEditor(listId)) },
        openBadges = { push(Badges) },
        openCloud = { push(CloudAccount) },
        openSettings = { push(Settings) },
        replayTour = onReplayTour,
        tourTargets = tourTargets,
        openNotifications = { push(Notifications) },
        openLibrary = { section -> push(section.toPinnedListKey()) },
        openPinnedList = { kind -> push(PinnedList(kind.key)) },
        openRatedCategory = { category ->
            push(PinnedList(PinnedListKind.RATED.key, category.key))
        },
        openWatchLog = { push(WatchLog) },
        openGrid = { section, kind, openSearch, animeOnly ->
            push(BrowseGrid(section, kind, openSearch, animeOnly))
        },
        // Guarded: NavDisplay requires a non-empty back stack, and two back events in one frame
        // (the arrow plus a predictive-back completion) would remove the root entry too.
        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
        openLibraryTab = onOpenLibraryTab,
        openExploreTab = onOpenExploreTab,
        pushKey = push,
    )
}

private fun tvEntryProvider(
    actions: NavActions,
    openUrl: (String) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
    publicProfileViewModel: PublicProfileViewModel,
): (NavKey) -> NavEntry<NavKey> = entryProvider {
    topLevelEntries(actions = actions, onAddToList = onAddToList)
    pushedEntries(
        actions = actions,
        openUrl = openUrl,
        onAddToList = onAddToList,
        publicProfileViewModel = publicProfileViewModel,
    )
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
            onSeeAllSection = { section, kind, animeOnly ->
                actions.openGrid(section, kind, false, animeOnly)
            },
            onSearchClick = { kind, animeOnly -> actions.openGrid(null, kind, true, animeOnly) },
            searchActionModifier = actions.tourTargets.searchAction,
            heroModifier = actions.tourTargets.hero,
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
            onOpenLibraryRoot = actions.openLibraryTab,
            onOpenWatchLog = actions.openWatchLog,
            onOpenCloud = actions.openCloud,
            onOpenSettings = actions.openSettings,
        )
    }
    entry<Notifications> {
        NotificationsRoute(onBack = actions.onBack)
    }
}

/** Everything reachable on top of a root: badges, shared profiles, lists, people and details. */
private fun EntryProviderScope<NavKey>.pushedEntries(
    actions: NavActions,
    openUrl: (String) -> Unit,
    onAddToList: (MediaSummary) -> Unit,
    publicProfileViewModel: PublicProfileViewModel,
) {
    entry<Badges> {
        BadgesRoute(onBack = actions.onBack)
    }
    entry<BrowseGrid> { key ->
        BrowseRoute(
            onPersonClick = actions.openPerson,
            onMediaClick = actions.openMedia,
            onAddToList = onAddToList,
            section = key.section, kind = key.kind, animeOnly = key.animeOnly,
            title = key.section?.title(),
            openSearch = key.openSearch,
            onBack = actions.onBack,
        )
    }
    publicProfileEntries(actions, publicProfileViewModel)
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
        val kind = PinnedListKind.fromKey(key.kind)
        if (kind == null) {
            // A restored or legacy key must never render a different list silently. At the
            // stack root onBack is a no-op, so render the library instead of a blank screen.
            LaunchedEffect(key) { actions.onBack() }
        }
        PinnedListDetailRoute(
            kind = kind ?: PinnedListKind.WATCHLIST,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onOpenRatedCategory = actions.openRatedCategory,
            onExplore = actions.openExploreTab,
            category = key.category?.let(RatedCategory::fromKey),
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
        SecureAuthEntry(onBack = actions.onBack)
    }
    entry<Settings> {
        SettingsRoute(
            onBack = actions.onBack,
            onOpenNotifications = actions.openNotifications,
            onOpenCloudAccount = actions.openCloud,
            onOpenTour = actions.replayTour,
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

/** The default page cross-fade; removed by the “reduce motion” preference. */
private const val PAGE_FADE_MILLIS = 150

/**
 * Whether the tour must not start now: neither due (first run or an explicit replay) or not on
 * the home root it highlights. Kept out of the effect so the launch keys stay readable.
 */
private fun isTourStartBlocked(
    tourEligible: Boolean,
    tourReplayRequested: Boolean,
    activeIndex: Int,
    homeStackSize: Int,
): Boolean = (!tourEligible && !tourReplayRequested) ||
    activeIndex != TAB_HOME ||
    homeStackSize != 1

/** The spotlight tour's four steps, in registration order; the greeting is step 0. */
private const val TOUR_STEPS = 4
private const val STEP_SEARCH = 1
private const val STEP_WATCH = 2
private const val STEP_LIBRARY = 3
private const val STEP_PROFILE = 4
private const val TOUR_ANIMATION_MS = 350
private const val WELCOME_FADE_MS = 250
private const val TOUR_START_DELAY_MS = 700L
private const val TOUR_REPLAY_DELAY_MS = 1_400L
private const val TOUR_OVERLAY_ALPHA = 0.85f

/** A small radius that cannot clip any target: the round search action, the square hero, the tabs. */
private val TourCornerRadius = 8.dp
