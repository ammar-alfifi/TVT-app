package com.alfifi.tvtracker.navigation

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.alfifi.tvtracker.feature.auth.CloudAccountRoute

/**
 * The cloud account screen shows a password field and a sync code: block screenshots,
 * screen recording and the Recents thumbnail while it is composed, and lift the block
 * as soon as the destination leaves composition. Kept in navigation (not in the auth
 * feature) so the window policy lives with the single-activity host that owns it.
 *
 * Architectural debt (declared Phase 1 closing, docs/reviews/2026-12/): the protection
 * is attached to this navigation wrapper, not to the screen itself. Any future entry
 * path that reaches the cloud account destination without going through
 * `SecureAuthEntry` silently loses screenshot/recording blocking — reuse this wrapper
 * for every path to that destination.
 */
@Composable
internal fun SecureAuthEntry(onBack: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    CloudAccountRoute(onBack = onBack)
}
