package com.alfifi.tvtracker.core.domain.repository

/**
 * Wipes every remaining piece of device-local user data.
 *
 * Room rows and the cloud session have their own owners; this port covers the DataStores
 * (posters, profile header, content/notification settings, spoiler overrides, browse state,
 * pinned-list view, continue-watching rail, recommendation hides) and the image files on
 * disk (custom posters, list images, profile images), which the settings screen cannot reach
 * on its own because some live in feature modules. "Clear all data" leaves nothing behind.
 */
interface LocalDataWiper {

    suspend fun wipeAllLocalData()
}
