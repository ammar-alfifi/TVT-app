package com.alfifi.tvtracker.core.notifications

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Contextual runtime-permission helpers; the prompt itself lives in feature/notifications. */
object NotificationPermissions {

    /**
     * `Manifest.permission.POST_NOTIFICATIONS`. Spelled out because the framework constant is inlined
     * from API 33, and referencing it directly is flagged as an inlined-API use below that level.
     */
    const val PERMISSION: String = "android.permission.POST_NOTIFICATIONS"

    /** The permission exists from Android 13, so older releases never ask for it. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    fun requiresRequest(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun isGranted(context: Context): Boolean {
        val permissionGranted = if (requiresRequest()) {
            ContextCompat.checkSelfPermission(context, PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return permissionGranted &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun openSystemSettings(context: Context) {
        val intent = Intent(ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            // API 24-25 has no notification-settings screen; app details is the fallback.
            val fallback = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }

    // `Settings.ACTION_APP_NOTIFICATION_SETTINGS` / `Settings.EXTRA_APP_PACKAGE`, spelled out for the
    // same inlining reason. The screen exists from API 26; on older releases the intent does not
    // resolve and `startActivity` throws, which `openSystemSettings` already swallows.
    private const val ACTION_APP_NOTIFICATION_SETTINGS = "android.settings.APP_NOTIFICATION_SETTINGS"
    private const val EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE"
}
