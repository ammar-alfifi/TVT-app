package com.alfifi.tvtracker.feature.explore

import androidx.compose.runtime.Immutable
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation

/**
 * The personalized row's verbs, bundled so the screen signature does not grow one parameter per
 * action.
 *
 * They belong together: a pick can only be explained, hidden, or restored, and the message that
 * follows a hide is what makes the undo reachable.
 */
@Immutable
data class RecommendationActions(
    /** Opens «لماذا هذا؟» for one pick. */
    val onShowReason: (Recommendation) -> Unit,
    /** Removes the pick for good and announces it. */
    val onHide: (Recommendation) -> Unit,
    /** Closes the sheet without a decision. */
    val onDismissReason: () -> Unit,
    /** The snackbar's «تراجع». */
    val onUndoHide: (mediaType: String, mediaId: Long, kind: MediaKind) -> Unit,
    /** The snackbar showed the message; clear it so the next hide can announce itself. */
    val onMessageShown: () -> Unit,
)
