package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus

/** The four number boxes of the editor, so one handler can tell them apart. */
enum class SmartRuleField { YEAR_FROM, YEAR_TO, MIN_IMDB, MIN_USER_RATING }

/** The years a release-date rule may name; anything outside is treated as a typo. */
internal val SMART_LIST_YEAR_RANGE = 1900..2100

/** The rating bounds of both score rules (TMDB/IMDb and the user's own, both out of ten). */
internal val SMART_LIST_RATING_RANGE = 0.0..10.0

/**
 * Form state of the smart-list editor (`listId == null` means "create").
 *
 * The numeric fields are kept as text so an empty box means "this rule is off" rather than zero,
 * and so a half-typed value never rewrites the list's name mid-keystroke. [rules] is the one place
 * that turns the form back into the domain object, which keeps the save path and the generated name
 * reading the exact same interpretation.
 */
data class SmartListEditorUiState(
    val listId: Long? = null,
    val name: String = "",
    /** The cover a rename keeps; the rule editor never changes it. */
    val coverUrl: String = "",
    val description: String = "",
    /** `movie`, `tv`, or null for both. */
    val mediaType: String? = null,
    val yearFrom: String = "",
    val yearTo: String = "",
    val minImdb: String = "",
    val minUserRating: String = "",
    val status: SmartListStatus = SmartListStatus.ANY,
    /** True once the user typed a name: the generated one stops following the rules. */
    val nameEdited: Boolean = false,
    val loaded: Boolean = false,
    val nameError: Boolean = false,
    val yearError: Boolean = false,
    val ratingError: Boolean = false,
    val dirty: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
    /** Works the rules match right now; null until the first preview answers or if it fails. */
    val matchCount: Int? = null,
) {

    /**
     * The rules as the query will read them. An unparsable or out-of-range box contributes no rule
     * (and raises its own error flag in the view model), so it can never widen or narrow the list
     * behind the user's back.
     */
    val rules: SmartListRules
        get() = SmartListRules(
            mediaType = mediaType,
            yearFrom = yearFrom.trim().toIntOrNull()?.takeIf { it in SMART_LIST_YEAR_RANGE },
            yearTo = yearTo.trim().toIntOrNull()?.takeIf { it in SMART_LIST_YEAR_RANGE },
            minImdbRating = minImdb.trim().toDoubleOrNull()
                ?.takeIf { it in SMART_LIST_RATING_RANGE },
            minUserRating = minUserRating.trim().toDoubleOrNull()
                ?.takeIf { it in SMART_LIST_RATING_RANGE },
            status = status,
        )

    /** Saving is blocked by a blank name and by a box that holds something unusable. */
    val canSave: Boolean get() = name.isNotBlank() && !yearError && !ratingError
}
