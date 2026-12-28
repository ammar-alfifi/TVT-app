package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.DEFAULT_PROFILE_NAME
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UserProfile

/**
 * Everything the account tab renders. The screen is identity-first: the header answers *who* the
 * user is (a local editable display name), the dashboard answers *what their taste looks like* —
 * the library owns the content itself, so no media grid is streamed here.
 */
data class ProfileUiState(
    val profile: UserProfile = UserProfile(),
    /** True once the local profile row has emitted, so the guest fallback never flashes. */
    val profileLoaded: Boolean = false,
    val stats: ProfileStats = ProfileStats(),
    /** True once the library counters have emitted, so all-time zeroes never flash. */
    val statsLoaded: Boolean = false,
    val dashboard: ProfileDashboard = ProfileDashboard(),
    /** True once the dashboard flow has emitted — keeps "no taste yet" from flashing on cold start. */
    val dashboardLoaded: Boolean = false,
    /** True once the account session has emitted, so «غير مرتبط» never flashes while loading. */
    val cloudLoaded: Boolean = false,
    /** True when a configured Google Drive account is connected. */
    val cloudLinked: Boolean = false,
    /** Local-only account label (Google email/label) for the linked indicator, never shared. */
    val cloudAccountLabel: String? = null,
    /** Portable avatar source used by the cloud document; the local profile keeps its file URI. */
    val cloudProfileImage: String? = null,
    /** Set when a profile stream fails, so the screen shows a failure instead of a skeleton or zeroes. */
    val failed: Boolean = false,
    /**
     * True once any stream has emitted. A failure after this point keeps the loaded tab behind a
     * banner; the full-screen failed state is only for a failure with nothing loaded yet.
     */
    val hasLoadedData: Boolean = false,
    /** Avatar write in flight; the editor stays open and disables duplicate saves. */
    val profileSaving: Boolean = false,
    /** The local avatar write failed; the cloud value must not be overwritten. */
    val profileSaveFailed: Boolean = false,
    /** Local save succeeded but the immediate cloud upload did not. */
    val profileCloudSyncFailed: Boolean = false,
    /** Incremented after each successful local save so the route can close and acknowledge it. */
    val profileSaveCompleted: Int = 0,
) {

    /** One local display name, with the neutral guest fallback when it is empty. */
    val displayName: String
        get() = profile.displayName.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_NAME
}
