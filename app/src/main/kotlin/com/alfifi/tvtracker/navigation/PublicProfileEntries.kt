package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.feature.library.ui.SharedListRoute
import com.alfifi.tvtracker.feature.profile.ui.PublicCloudProfileRoute
import com.alfifi.tvtracker.feature.profile.ui.PublicCloudProfileSectionRoute
import com.alfifi.tvtracker.feature.profile.ui.PublicProfileRoute
import com.alfifi.tvtracker.feature.profile.ui.PublicProfileSectionRoute

/** The destinations a share link can land on, posters opening their own pages. */
internal fun EntryProviderScope<NavKey>.publicProfileEntries(actions: NavActions) {
    entry<PublicProfile> { key ->
        PublicProfileRoute(
            payload = key.data,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
            onOpenSection = { sectionKey ->
                actions.pushKey(PublicProfileSection(data = key.data, sectionKey = sectionKey))
            },
        )
    }
    entry<PublicCloudProfile> { key ->
        PublicCloudProfileRoute(
            username = key.username,
            token = key.token,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
            onOpenSection = { sectionKey ->
                actions.pushKey(
                    PublicCloudProfileSection(
                        username = key.username,
                        token = key.token,
                        sectionKey = sectionKey,
                    ),
                )
            },
        )
    }
    entry<PublicProfileSection> { key ->
        PublicProfileSectionRoute(
            payload = key.data,
            sectionKey = key.sectionKey,
            onBack = actions.onBack,
            onMediaClick = actions.openMedia,
            onPersonClick = actions.openPerson,
        )
    }
    entry<PublicCloudProfileSection> { key ->
        PublicCloudProfileSectionRoute(
            username = key.username,
            token = key.token,
            sectionKey = key.sectionKey,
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
