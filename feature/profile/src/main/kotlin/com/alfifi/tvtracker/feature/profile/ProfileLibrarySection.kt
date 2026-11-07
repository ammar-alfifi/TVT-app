package com.alfifi.tvtracker.feature.profile

/**
 * The library tab a profile rail wants to open. The profile feature stays independent of the
 * library feature; the app shell maps these intents to `LibraryTab`.
 */
enum class ProfileLibrarySection {
    WATCHLIST,
    WATCHED,
    RATED,
    RATED_FILMS,
    RATED_SERIES,

    /** «تقييماتي» opened on its episodes category, from the profile's episode-rating rail. */
    RATED_EPISODES,
    LIKED,
}
