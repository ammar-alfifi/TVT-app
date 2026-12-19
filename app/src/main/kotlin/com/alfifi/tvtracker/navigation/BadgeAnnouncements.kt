package com.alfifi.tvtracker.navigation

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import com.alfifi.tvtracker.feature.profile.BadgeWatcherViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.alfifi.tvtracker.feature.profile.R as ProfileR

/**
 * Announces newly unlocked badges on the shell's snackbar, one message per burst.
 *
 * The first stats emission after an install or an import can grant a whole shelf of badges at
 * once; announcing each in turn would queue a dozen snackbars over the user's first seconds in
 * the app. Emissions inside [BADGE_BURST_WINDOW_MILLIS] of the first therefore fold into a
 * single summary naming the latest badge, and a lone unlock keeps the plain message.
 */
internal suspend fun BadgeWatcherViewModel.announceUnlocked(
    host: SnackbarHostState,
    context: Context,
    /**
     * A screen with its own bottom snackbar (details) shows its action confirmation there; the
     * shell's badge snackbar would sit over it and hide the feedback the user just asked for.
     * The unlock is still consumed, so it is not replayed later.
     */
    suppress: () -> Boolean = { false },
) {
    while (true) {
        val first = unlocked.first()
        var burst = 1
        withTimeoutOrNull(BADGE_BURST_WINDOW_MILLIS) {
            unlocked.collect { burst++ }
        }
        val latest = context.getString(first.titleRes)
        val message = if (burst == 1) {
            context.getString(ProfileR.string.badges_unlocked_message, latest)
        } else {
            context.resources.getQuantityString(ProfileR.plurals.badges_unlocked_many_message, burst, burst, latest)
        }
        if (!suppress()) host.showSnackbar(message, duration = SnackbarDuration.Short)
    }
}

/** How long unlocks keep folding into the announcement already being built. */
private const val BADGE_BURST_WINDOW_MILLIS = 300L
