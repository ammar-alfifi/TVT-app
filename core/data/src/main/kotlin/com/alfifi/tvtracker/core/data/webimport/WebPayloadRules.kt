package com.alfifi.tvtracker.core.data.webimport

/**
 * The web's own backup rules, pinned to `tvt-web/js/database.js`.
 *
 * [EXCLUDED_FRAGMENTS] is the list `backup()` filters with before upload (`626-648`). The test is
 * `key.startsWith(fragment) || key.includes(fragment)` — **substring, not prefix** — so `omdb_`
 * also drops `my_omdb_cache`. The order and the contents are asserted by a test: if the web grows
 * a key, the app must learn about it instead of silently shipping a payload the web rejects.
 */
object WebPayloadRules {

    /** `js/database.js:626-648`, verbatim and in order. */
    val EXCLUDED_FRAGMENTS: List<String> = listOf(
        "movie_details_",
        "series_details_",
        "episode_details_",
        "season_details_",
        "person_details_",
        "person_movie_details_",
        "series_summary_",
        "omdb_",
        "omdb_v2_",
        "cached_",
        "search_results_",
        "sync_code",
        "profile_data_changed",
        "profile_last_type",
        "profile_last_tab",
        "find_imdb_",
        "person_series_details_",
        "google_access_token",
        "google_token_expiration",
        "gd_access_token",
        "gd_backup_file_id",
        "badges_last_check",
    )

    /**
     * Keys that are preferences only. The web refuses to upload a payload that contains nothing
     * else (`660-690`), because such a file would silently wipe a user's lists on restore.
     */
    val PREFERENCE_ONLY: Set<String> = setOf(
        "theme",
        "animationsEnabled",
        "personalRatingScale",
        "cloud_username",
        "cloud_password_hash",
        "cloud_profile_image",
    )

    /** The web keeps rejecting payloads shorter than this (`675-680`). */
    const val MIN_PAYLOAD_LENGTH: Int = 50

    fun isExcluded(key: String): Boolean =
        EXCLUDED_FRAGMENTS.any { key.startsWith(it) || key.contains(it) }

    /** True when the payload carries something worth restoring, not just preferences. */
    fun hasRestorableData(keys: Collection<String>): Boolean = keys.any { it !in PREFERENCE_ONLY }

    /**
     * True for a key the codec rebuilds from typed records: tabs, item arrays, personal state,
     * posters, the flat details-page keys and the two JSON collections. Everything else — settings,
     * badges, notification history, `_profile`, future keys — travels verbatim through
     * [WebBackup.raw], so a payload the web wrote survives a trip through the app unchanged.
     */
    fun isModelled(key: String): Boolean = key == KEY_TABS ||
        key == KEY_INDEX_SCALE ||
        key == KEY_FAVORITE_PEOPLE ||
        key == KEY_SUBSCRIPTIONS ||
        key == KEY_EPISODE_PROGRESS ||
        key == KEY_TITLE_RATING_DATES ||
        key == KEY_SMART_LISTS ||
        key == KEY_WATCHLIST_MOVIES ||
        key == KEY_WATCHLIST_SERIES ||
        key.startsWith(KEY_ITEMS_PREFIX) ||
        key.startsWith(KEY_PERSONAL_PREFIX) ||
        POSTER_PREFIXES.any { key.startsWith(it) } ||
        FLAT_PREFIXES.any { key.startsWith(it) }

    const val KEY_TABS: String = "customTabs"
    const val KEY_ITEMS_PREFIX: String = "customTabItems_"
    const val KEY_PERSONAL_PREFIX: String = "personalRating_"
    const val KEY_INDEX_SCALE: String = "personalRatingScale"
    const val KEY_FAVORITE_PEOPLE: String = "favorite_people"
    const val KEY_SUBSCRIPTIONS: String = "notification_subscriptions"

    /**
     * Per-episode state of the app — the one block the web has no equivalent for.
     *
     * The web only ever tracked a series as a whole (`watched_tv_<id>`), so episode progress lived
     * nowhere in a cloud payload and a restore on another device came back with every show
     * untouched at episode level. The key is app-owned: the web stores it verbatim like any other
     * unknown key, and this app is the only reader, so both sides keep working.
     */
    const val KEY_EPISODE_PROGRESS: String = "episodeProgress"

    /**
     * When each rated title was first scored — app-owned, like [KEY_EPISODE_PROGRESS].
     *
     * The web has no rating timestamp for titles, so the app keeps it in a separate block instead
     * of inventing a flat web key. The block is `<itemKey>` → epoch millis; the web stores unknown
     * keys verbatim, so it survives a restore→backup cycle on the web.
     */
    const val KEY_TITLE_RATING_DATES: String = "titleRatingDates"

    /**
     * The saved smart-list definitions and their hidden works — app-owned, like
     * [KEY_EPISODE_PROGRESS].
     *
     * The web has no smart lists at all, so without this block a restore on another device turned
     * every smart list into a bare `customTabs` row with no rules: the lists came back manual and
     * empty, and the definitions (plus the exceptions) were simply gone. The web stores the
     * unknown key verbatim; this app is its only reader.
     */
    const val KEY_SMART_LISTS: String = "smartLists"

    const val KEY_WATCHLIST_MOVIES: String = "mlate"
    const val KEY_WATCHLIST_SERIES: String = "tvlate"
    const val KEY_PROFILE: String = "_profile"

    val POSTER_PREFIXES: List<String> = listOf(
        "listPoster_",
        "listSecondaryPoster_",
        "customSecondaryPoster_",
        "moviePoster_",
        "seriesPoster_",
        "characterPoster_",
    )

    /**
     * The flat keys the details pages own. Order is load-bearing: `watched_date_tv_` must be
     * matched before `watched_tv_`, and both before `watched_`.
     */
    val FLAT_PREFIXES: List<String> = listOf(
        "rating_tv_",
        "rating_",
        "like_tv_",
        "like_",
        "review_tv_",
        "review_",
        "watched_date_tv_",
        "watched_tv_",
        "watched_",
        "watch_date_",
    )
}
