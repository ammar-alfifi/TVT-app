package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.feature.library.PinnedListKind
import com.alfifi.tvtracker.feature.library.RatedCategory
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection

/** The three bottom-bar roots, indexed in bar order (right to left in RTL). */
internal const val TAB_HOME = 0
internal const val TAB_LIBRARY = 1
internal const val TAB_PROFILE = 2

internal fun tabKey(index: Int): NavKey = when (index) {
    1 -> Library
    2 -> Profile
    else -> Home
}

internal fun tabIndexOf(key: NavKey): Int? = when (key) {
    Home -> 0
    Library -> 1
    Profile -> TAB_PROFILE
    else -> null
}

/**
 * The tab a saved index stands for, after the bar has changed size.
 *
 * Saved state outlives a build: a device that last ran with a fourth tab restores a number the
 * stacks no longer have, and indexing them with it would throw on the first frame after the update.
 * Out-of-range values land on the last tab instead of crashing; in-range values are untouched.
 */
internal fun safeTabIndex(saved: Int, tabCount: Int): Int =
    if (tabCount <= 0) 0 else saved.coerceIn(0, tabCount - 1)

private fun ProfileLibrarySection.toPinnedList(): PinnedListKind = when (this) {
    ProfileLibrarySection.WATCHLIST -> PinnedListKind.WATCHLIST
    ProfileLibrarySection.WATCHED -> PinnedListKind.WATCHED
    ProfileLibrarySection.RATED,
    ProfileLibrarySection.RATED_FILMS,
    ProfileLibrarySection.RATED_SERIES,
    ProfileLibrarySection.RATED_EPISODES,
    -> PinnedListKind.RATED

    ProfileLibrarySection.LIKED -> PinnedListKind.LIKED
}

/** The profile rail's destination, including which category of «تقييماتي» it opens. */
internal fun ProfileLibrarySection.toPinnedListKey(): PinnedList = PinnedList(
    kind = toPinnedList().key,
    category = when (this) {
        ProfileLibrarySection.RATED_FILMS -> RatedCategory.FILMS.key
        ProfileLibrarySection.RATED_SERIES -> RatedCategory.SERIES.key
        ProfileLibrarySection.RATED_EPISODES -> RatedCategory.EPISODES.key
        else -> null
    },
)

/**
 * The initial back stack: a deep-link target sits on top of [Home] and skips the tour, otherwise
 * the first launch shows [Onboarding] above [Home] until [onboardingCompleted] is set.
 */
internal fun startKeys(deepLinkUri: String?, onboardingCompleted: Boolean): Array<NavKey> {
    val target = deepLinkTarget(deepLinkUri)
    if (target != null) return arrayOf(Home, target)
    return if (onboardingCompleted) arrayOf(Home) else arrayOf(Home, Onboarding)
}
