package com.alfifi.tvtracker.core.notifications

import android.content.Context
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
}
