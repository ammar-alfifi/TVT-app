package com.alfifi.tvtracker.core.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The permission name is spelled out in production because the framework constant is
 * inlined from API 33 — a typo here would silently stop the grant check from ever matching
 * on Android 13+, so the literal is pinned.
 */
class NotificationPermissionsTest {

    @Test
    fun `the spelled-out permission is the manifest POST_NOTIFICATIONS permission`() {
        assertEquals("android.permission.POST_NOTIFICATIONS", NotificationPermissions.PERMISSION)
    }
}
