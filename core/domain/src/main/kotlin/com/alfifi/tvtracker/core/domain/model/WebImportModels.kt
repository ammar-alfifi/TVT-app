package com.alfifi.tvtracker.core.domain.model

/** Where the imported payload came from; only affects the report wording. */
enum class WebImportSource {
    /** A `backup_<user>_<stamp>.json` file — the web's cloud backup (every list, rating and image). */
    BACKUP_FILE,

    /** A `?data=…` share link, or the bare base64 payload of one — a single list. */
    SHARE_LINK,
}

/** How an import treats an item that is already in the target list. */
enum class WebImportMode {
    /** Keep what is already there (the default, and what a re-import of the same file does). */
    SKIP_EXISTING,

    /** Overwrite the stored snapshot/personal state with the payload's. */
    REPLACE_EXISTING,
}

/** A read-only summary shown before an import is confirmed. */
data class WebImportPreview(
    val source: WebImportSource,
    val listNames: List<String>,
    val folderCount: Int,
    val itemCount: Int,
    val ratingCount: Int,
    val imageCount: Int,
    /** Titles the details pages rated/liked/reviewed/watched outside any list. */
    val titleCount: Int = 0,
    val favoritePeopleCount: Int = 0,
    val subscriptionCount: Int = 0,
    /** Lists whose `sourceId` already exists here, i.e. a re-import rather than a first one. */
    val alreadyImportedLists: Int,
) {
    val isEmpty: Boolean get() = listNames.isEmpty() && folderCount == 0 && titleCount == 0
}

/**
 * What an import actually did. Every count is reported so the user can see that nothing was
 * dropped: items that could not be enriched yet are counted in [pendingEnrichment] and stay in the
 * list, keyed by their `itemKey` until the enrichment pass fills their snapshot.
 */
data class WebImportReport(
    val source: WebImportSource,
    val foldersCreated: Int,
    val listsCreated: Int,
    val listsMerged: Int,
    val itemsImported: Int,
    val itemsSkipped: Int,
    val ratingsImported: Int,
    val imagesImported: Int,
    val imagesFailed: Int,
    /** Titles written into the personal library (the details pages' own store). */
    val titlesImported: Int = 0,
    /** Of those, the ones whose title/poster/runtime were fetched from TMDB. */
    val titlesEnriched: Int = 0,
    /** The rest keep their item key as a title until their details screen is opened. */
    val titlesUnresolved: Int = 0,
    val favoritePeopleImported: Int = 0,
    val subscriptionsImported: Int = 0,
    val pendingEnrichment: Int,
    val warnings: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = listsCreated == 0 && listsMerged == 0 && foldersCreated == 0
}
