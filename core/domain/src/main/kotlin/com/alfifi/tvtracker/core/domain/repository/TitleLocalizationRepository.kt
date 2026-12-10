package com.alfifi.tvtracker.core.domain.repository

/**
 * Brings stored library snapshots in line with the current title language.
 *
 * The library keeps each title's name and artwork so it can render offline, which also froze them
 * in the language they were captured in. This pass rewrites only the rows whose captured language
 * is not the current one — the tracking state (rating, review, watchlist, watched) is untouched.
 */
interface TitleLocalizationRepository {

    /**
     * Refreshes at most [limit] stale rows; returns how many were rewritten.
     *
     * A row whose title cannot be fetched right now keeps its stored values and stays stale, so a
     * later pass (next launch, next language change) picks it up again.
     */
    suspend fun refreshLibrary(limit: Int = DEFAULT_BATCH): Int

    companion object {
        /** One pass stays bounded: the cache path is a single details request per row. */
        const val DEFAULT_BATCH = 200

        /**
         * A restore writes dozens of rows before their names are known, and an interrupted import
         * leaves them that way. One launch must be able to repair a whole library, not a corner of
         * it — 120 covers a big one and still stops on its own.
         */
        const val STARTUP_BATCH = 120
    }
}

/** The localized name and artwork of one title, as the library card should show them. */
data class TitleSnapshot(
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    /** Filled so a repaired row also feeds the watch-time totals; null when TMDB has none. */
    val runtimeMinutes: Int? = null,
    val releaseDate: String? = null,
    /**
     * The classification inputs (genre 16 + raw origin), carried so the same pass that
     * rewrites a title/language also fills rows whose origin was never recorded (pre-v35
     * rows, restored rows): without them those rows stay «not anime» forever.
     */
    val genreIds: List<Int> = emptyList(),
    val originCountries: List<String> = emptyList(),
    val originalLanguage: String? = null,
)

/** The read side of the language pass: the title as TMDB knows it in the current language. */
interface TitleSnapshotSource {

    /** Fetches (and caches) the title's snapshot, or `null` when it cannot be reached now. */
    suspend fun snapshot(mediaType: String, mediaId: Long): TitleSnapshot?
}

/** One library row waiting for its title to be rewritten, with the values it holds now. */
data class StaleLibraryRow(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val lang: String?,
)

/** The storage side of [TitleLocalizationRepository]: what is stale, and how a row is rewritten. */
interface LibrarySnapshotStore {

    /** Rows whose stored title is not in [language] (a null language counts as stale). */
    suspend fun staleRows(language: String, limit: Int): List<StaleLibraryRow>

    /**
     * Rewrites the localized fields of one row; a row that no longer exists is left alone.
     */
    suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String? = null,
        runtimeMinutes: Int? = null,
        genreIds: String? = null,
        originCountries: String? = null,
        originalLanguage: String? = null,
    )
}
