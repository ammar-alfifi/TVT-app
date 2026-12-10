package com.alfifi.tvtracker.di

import android.content.Context
import coil.Coil
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionStore
import com.alfifi.tvtracker.core.data.notification.NotificationSettingsStore
import com.alfifi.tvtracker.core.data.recommendation.RecommendationFeedback
import com.alfifi.tvtracker.core.data.repository.ContentFilterStore
import com.alfifi.tvtracker.core.data.repository.CustomPosterStore
import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.domain.repository.LocalDataWiper
import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import com.alfifi.tvtracker.feature.library.data.ContinueWatchingPreferences
import com.alfifi.tvtracker.feature.library.data.PinnedListPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * The app-level wipe: every device-local DataStore that holds user data, in one place.
 *
 * The stores live in `core:common`, `core:data` and two feature modules, so no single module
 * below `app` can name them all — that reachability is the whole reason this aggregator exists
 * at the composition root instead of inside the settings screen.
 */
class LocalDataWiperImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val spoilerProtection: SpoilerProtectionStore,
    private val contentFilter: ContentFilterStore,
    private val notificationSettings: NotificationSettingsStore,
    private val customPosters: CustomPosterStore,
    private val profileHeader: ProfileHeaderStore,
    private val recommendationFeedback: RecommendationFeedback,
    private val browsePreferences: BrowsePreferences,
    private val pinnedListPreferences: PinnedListPreferences,
    private val continueWatchingPreferences: ContinueWatchingPreferences,
) : LocalDataWiper {

    override suspend fun wipeAllLocalData() {
        spoilerProtection.clear()
        contentFilter.clear()
        notificationSettings.clear()
        customPosters.clear()
        profileHeader.clear()
        recommendationFeedback.clear()
        browsePreferences.clear()
        pinnedListPreferences.clear()
        continueWatchingPreferences.clear()
        deleteLocalImageFiles()
        clearImageCaches()
    }

    /** Coil's memory + disk caches hold the posters of the rows just wiped. */
    private suspend fun clearImageCaches() {
        Coil.imageLoader(context).apply {
            memoryCache?.clear()
            diskCache?.clear()
        }
    }

    /**
     * The image files the cleared stores point at: custom posters and list images under
     * `custom-posters`/`list_images` (WebImageStore), picked list images under
     * `list-images` (feature:library) and profile pictures under `profile-images`
     * (feature:profile). Clearing only the pointers would leave the bytes on disk.
     */
    private suspend fun deleteLocalImageFiles() = withContext(Dispatchers.IO) {
        IMAGE_DIRECTORIES.forEach { name -> File(context.filesDir, name).deleteRecursively() }
    }

    private companion object {
        // Names mirror their owners: CustomPosterStore/MediaPosterFiles and WebImageStore
        // (list_images), StoredImage (list-images), ProfileImageStorage (profile-images).
        val IMAGE_DIRECTORIES = listOf(
            "custom-posters",
            "list_images",
            "list-images",
            "profile-images",
        )
    }
}
