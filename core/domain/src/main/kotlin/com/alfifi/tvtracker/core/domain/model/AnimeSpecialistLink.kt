package com.alfifi.tvtracker.core.domain.model

// TMDB ↔ specialist-source (AniList/Jikan) linking (ANIME_SUPPORT Card 10). The hard rule:
// tracking and sync identity remain TMDB exclusively, forever. A specialist record is only
// an enrichment keyed by confidence — never a second tracking id, never a second library
// row. The network fetch itself stays behind Card 10's access-path decision, not built here.

/** One TMDB work as the linker sees it: its titles in every language TMDB carries. */
data class TmdbWorkTitles(
    val mediaId: Long,
    val mediaType: String,
    val titles: List<String>,
    val year: Int? = null,
    val episodeCount: Int? = null,
)

/** One specialist-source candidate (AniList id, MAL id via Jikan, …) as enrichment data. */
data class SpecialistCandidate(
    val source: String,
    val sourceId: String,
    val titles: List<String>,
    val year: Int? = null,
    val episodeCount: Int? = null,
)

/** How far a specialist candidate may be trusted to enrich a TMDB work. */
enum class SpecialistLinkConfidence {
    /** Title, year and (when known) episode count all agree — enrichment is safe. */
    CONFIDENT,

    /** Title agrees but the corroborating facts are missing or off — enrich with caution. */
    POSSIBLE,

    /** The candidate describes a different work (or cannot be told apart) — never enrich. */
    REJECTED,
}

/**
 * The stored enrichment record produced by a confident link. It carries the TMDB identity it
 * enriches and the specialist id it points at; it is never a tracking identity of its own.
 */
data class SpecialistLink(
    val mediaType: String,
    val mediaId: Long,
    val source: String,
    val sourceId: String,
    val confidence: SpecialistLinkConfidence,
)

/**
 * The one linking decision. Title agreement is mandatory (normalized equality over every
 * carried language); the year and the episode count corroborate it. A wrong-year namesake
 * and a same-year different title are both rejected — the documented false matches.
 */
object AnimeSpecialistLinker {

    fun confidence(work: TmdbWorkTitles, candidate: SpecialistCandidate): SpecialistLinkConfidence {
        val titles = normalized(work.titles)
        val titleMatches = candidate.titles.any { normalizeTitle(it) in titles }
        if (!titleMatches) return SpecialistLinkConfidence.REJECTED

        val yearAgrees = work.year != null && candidate.year != null &&
            kotlin.math.abs(work.year - candidate.year) <= 1
        val episodesAgree = work.episodeCount != null && candidate.episodeCount != null &&
            work.episodeCount == candidate.episodeCount
        val episodesKnown = work.episodeCount != null && candidate.episodeCount != null

        return when {
            yearAgrees && (!episodesKnown || episodesAgree) -> SpecialistLinkConfidence.CONFIDENT
            episodesAgree -> SpecialistLinkConfidence.CONFIDENT
            // Both corroborators known and both contradicting: a namesake, not this work.
            yearAgrees.not() && episodesKnown -> SpecialistLinkConfidence.REJECTED
            else -> SpecialistLinkConfidence.POSSIBLE
        }
    }

    /** The enrichment record for a linkable candidate, or null when it must never enrich. */
    fun link(work: TmdbWorkTitles, candidate: SpecialistCandidate): SpecialistLink? {
        val confidence = confidence(work, candidate)
        if (confidence == SpecialistLinkConfidence.REJECTED) return null
        return SpecialistLink(
            mediaType = work.mediaType,
            mediaId = work.mediaId,
            source = candidate.source,
            sourceId = candidate.sourceId,
            confidence = confidence,
        )
    }

    private fun normalized(titles: List<String>): Set<String> =
        titles.mapNotNull { title -> normalizeTitle(title).takeIf { it.isNotEmpty() } }.toSet()

    private fun normalizeTitle(title: String): String =
        title.lowercase()
            .map { char -> if (char.isLetterOrDigit()) char else ' ' }
            .joinToString("") { it.toString() }
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ")
}
