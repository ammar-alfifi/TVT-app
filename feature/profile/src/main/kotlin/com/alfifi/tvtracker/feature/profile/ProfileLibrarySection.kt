package com.alfifi.tvtracker.feature.profile

/**
 * The library tab a profile rail wants to open. The profile feature stays independent of the
 * library feature; the app shell maps these intents to `LibraryTab`.
 */
enum class ProfileLibrarySection {
    WATCHLIST,
    WATCHED,
    RATED,
    LOG,
}
