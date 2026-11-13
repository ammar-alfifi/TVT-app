package com.alfifi.tvtracker.core.domain.repository

/**
 * The reverse of [WebImportRepository]: hands the app's own lists back in the web's storage shape.
 *
 * The payload is a `backup.json`-shaped object — the same flat `localStorage` map the web's restore
 * reads — so a user who moves back, or keeps a web copy in the cloud, loses nothing: names, folders,
 * order, view mode, field switches, ratings, likes, reviews and the posters that originally came
 * from the web all travel.
 */
interface WebExportRepository {

    /** A web backup containing every list and folder, or null when there is nothing to export. */
    suspend fun exportBackup(): String?

    /** A web backup containing one list, for sharing a single list back to the web. */
    suspend fun exportList(listId: Long): String?

    /**
     * The short `?data=` payload the web's `list.html` reads: name, type and the item keys only.
     *
     * A whole backup document was being pasted into the URL, which made a twenty-item list a
     * multi-kilobyte link that chat apps truncated. The web page rebuilds everything else from its
     * own store, so the keys are the whole of what it needs.
     */
    suspend fun shareLinkPayload(listId: Long): String?
}
