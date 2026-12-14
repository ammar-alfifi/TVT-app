package com.alfifi.tvtracker.core.network

import okhttp3.Interceptor

/**
 * Release counterpart of the debug source set's logging factory: the logging-interceptor
 * artifact is debug-only, so release gets a pass-through interceptor with the same
 * call site in `BaseHttpClient` and no logging code at all.
 */
internal fun debugHttpLoggingInterceptor(): Interceptor =
    Interceptor { chain -> chain.proceed(chain.request()) }
