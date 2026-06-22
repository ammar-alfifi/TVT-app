package com.ammar.tvtracker.core.util

import com.ammar.tvtracker.BuildConfig
import android.util.Log

object TVTrackerLogger {
    private const val TAG = "TVTracker"

    fun d(message: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, message)
    }

    fun i(message: String) = Log.i(TAG, message)
    fun w(message: String, tr: Throwable? = null) = Log.w(TAG, message, tr)
    fun e(message: String, tr: Throwable? = null) = Log.e(TAG, message, tr)
}
