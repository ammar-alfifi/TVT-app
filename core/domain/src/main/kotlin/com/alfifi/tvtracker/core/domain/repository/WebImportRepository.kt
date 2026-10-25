package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource

/**
 * Brings a web user's lists into the app without losing anything.
 *
 * Two payloads are accepted, both produced by the web itself:
 * - the Telegram **backup file** (`backup_<user>_<stamp>.json`) — every list, rating and poster,
 * - a **`?data=…` share link** (or its bare base64 payload) — one list, shared by another user.
 *
 * Importing the same payload twice must not duplicate anything: lists and folders are matched by
 * the web UUID they carry (`sourceId`), and items by their `itemKey` inside a list.
 */
interface WebImportRepository {

    /** Parses and counts without writing anything, so the user can confirm first. */
    suspend fun inspect(payload: String): WebImportPreview?

    /** Applies the payload. Throws nothing for a malformed payload — it returns `null` instead. */
    suspend fun import(payload: String, source: WebImportSource, mode: WebImportMode): WebImportReport?
}
