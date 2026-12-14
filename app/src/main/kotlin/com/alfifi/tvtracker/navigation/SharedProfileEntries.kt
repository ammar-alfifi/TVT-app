package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.feature.library.ui.SharedListRoute
import com.alfifi.tvtracker.feature.profile.ui.SharedCloudProfileRoute
import com.alfifi.tvtracker.feature.profile.ui.SharedProfileRoute

/** The three destinations a share link can land on, posters opening their own pages. */
internal fun EntryProviderScope<NavKey>.sharedProfileEntries(actions: NavActions) {
    entry<SharedProfile> { key ->
        SharedProfileRoute(
            payload = key.data,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
        )
    }
    entry<SharedCloudProfile> { key ->
        SharedCloudProfileRoute(
            username = key.username,
            token = key.token,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
        )
    }
    entry<SharedList> { key ->
        SharedListRoute(
            payload = key.data,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
        )
    }
}
