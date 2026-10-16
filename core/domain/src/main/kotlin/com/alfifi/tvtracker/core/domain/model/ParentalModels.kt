package com.alfifi.tvtracker.core.domain.model

/** Age classification shown on the details screen (MODIFICATIONS §5.1). */
data class AgeRating(
    /** Raw certification (`TV-MA`, `PG-13`, …) — kept for diagnostics. */
    val certification: String?,
    /** Localized display value (`+16`, «غير مصنف»). */
    val display: String,
    /** True for TV-MA / R / NC-17 — rendered with a warning tint. */
    val isMature: Boolean,
)

/** Severity of one parents-guide category. */
enum class ParentalSeverity { NONE, MILD, MODERATE, SEVERE }

/** One IMDb parents-guide category with its Arabic label (MODIFICATIONS §5.2). */
data class ParentalGuideEntry(
    val label: String,
    val severity: ParentalSeverity,
    val summary: String?,
)

/** The IMDb parents guide for a title. */
data class ParentsGuide(
    val entries: List<ParentalGuideEntry>,
    val summary: String? = null,
)
