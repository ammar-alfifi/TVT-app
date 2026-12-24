package com.alfifi.tvtracker.feature.settings

import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A file name the system save sheet can accept on every supported Android version. */
internal fun backupFileName(now: LocalDateTime = LocalDateTime.now()): String =
    "WatchTracker-backup-${now.format(BACKUP_TIMESTAMP)}.json"

/** Writes the complete UTF-8 document and reports failure instead of showing a false success. */
internal fun writeBackup(payload: String, output: OutputStream): Boolean = runCatching {
    output.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
    true
}.getOrDefault(false)

private val BACKUP_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)
