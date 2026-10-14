package com.alfifi.tvtracker.core.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Runtime-permission helpers for `POST_NOTIFICATIONS`.
 *
 * The app never nags: the permission is requested contextually from the notifications screen, and
 * a denial simply leaves the log working (the screen shows a banner and points at system settings).
 */
object NotificationPermissions {

    /** The runtime permission itself (only meaningful on API 33+). */
    const val PERMISSION: String = Manifest.permission.POST_NOTIFICATIONS

    /** Whether the runtime permission is required on this API level. */
    fun requiresRequest(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Granted on 33+; always true below, where the permission does not exist. */
    fun isGranted(context: Context): Boolean = !requiresRequest() ||
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Opens the system notification settings for this app (channel toggles live there). */
    fun openSystemSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
