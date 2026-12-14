package com.alfifi.tvtracker.core.network

import okhttp3.Interceptor
import okhttp3.logging.HttpLoggingInterceptor
import timber.log.Timber

/**
 * Debug-only HTTP logging (BASIC level: method, URL, status). The logging-interceptor
 * artifact is a `debugImplementation` dependency, so this factory lives in the debug
 * source set and the release source set provides the pass-through counterpart.
 *
 * Every log line goes through [redactHttpQueryValues]: BASIC still prints the full
 * request URL, and query strings in this app can carry tokens and message ids that
 * must never reach logcat or a shared bug report.
 */
internal fun debugHttpLoggingInterceptor(): Interceptor =
    HttpLoggingInterceptor { message -> Timber.d(redactHttpQueryValues(message)) }
        .apply { level = HttpLoggingInterceptor.Level.BASIC }

/** Replaces every query-parameter value in [message] with `REDACTED`, keeping names and paths. */
internal fun redactHttpQueryValues(message: String): String =
    QUERY_VALUE.toRegex().replace(message) { match -> "${match.groupValues[1]}=REDACTED" }

private const val QUERY_VALUE = """([?&][A-Za-z0-9_.\-%]+)=([^&\s]*)"""
