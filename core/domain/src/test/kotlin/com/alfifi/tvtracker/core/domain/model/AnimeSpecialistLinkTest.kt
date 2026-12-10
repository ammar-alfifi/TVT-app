package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Card 10's linking contract on the documented sample: correct matches enrich, false
 * matches (same name another year, same year another title) never do. Identity stays TMDB:
 * a link only ever points *at* the TMDB work.
 */
class AnimeSpecialistLinkTest {

    private val attackOnTitan = TmdbWorkTitles(
        mediaId = 1429,
        mediaType = "tv",
        titles = listOf("هجوم العمالقة", "Attack on Titan", "Shingeki no Kyojin"),
        year = 2013,
        episodeCount = 89,
    )

    @Test
    fun `title year and episode count agreeing is a confident link`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "16498",
            titles = listOf("Shingeki no Kyojin", "Attack on Titan"),
            year = 2013,
            episodeCount = 89,
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.CONFIDENT)
        val link = AnimeSpecialistLinker.link(attackOnTitan, candidate)
        assertThat(link?.mediaId).isEqualTo(1429)
        assertThat(link?.mediaType).isEqualTo("tv")
        assertThat(link?.sourceId).isEqualTo("16498")
    }

    @Test
    fun `a namesake from another year is rejected`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "99999",
            titles = listOf("Attack on Titan"),
            year = 2026,
            episodeCount = 12,
        )

        // Title-only agreement never earns CONFIDENT; a far-off year whose episode count also
        // contradicts is a namesake and must never enrich.
        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.REJECTED)
        assertThat(AnimeSpecialistLinker.link(attackOnTitan, candidate)).isNull()
    }

    @Test
    fun `a wrong-year namesake is rejected even when the episode count matches`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "99999",
            titles = listOf("Attack on Titan"),
            year = 2026,
            episodeCount = 89,
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.REJECTED)
        assertThat(AnimeSpecialistLinker.link(attackOnTitan, candidate)).isNull()
    }

    @Test
    fun `an unknown year with a matching episode count is still confident`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "16498",
            titles = listOf("Attack on Titan"),
            episodeCount = 89,
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.CONFIDENT)
    }

    @Test
    fun `an unknown year with a contradicting episode count is rejected`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "16498",
            titles = listOf("Attack on Titan"),
            episodeCount = 12,
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.REJECTED)
    }

    @Test
    fun `a matching year with a contradicting count stays only possible`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "16498",
            titles = listOf("Attack on Titan"),
            year = 2014,
            episodeCount = 75,
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.POSSIBLE)
    }

    @Test
    fun `same year and count under a different title is rejected`() {
        val candidate = SpecialistCandidate(
            source = "jikan",
            sourceId = "1",
            titles = listOf("Cowboy Bebop"),
            year = 2013,
            episodeCount = 89,
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.REJECTED)
        assertThat(AnimeSpecialistLinker.link(attackOnTitan, candidate)).isNull()
    }

    @Test
    fun `title agreement with unknown corroborators is only possible`() {
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "16498",
            titles = listOf("attack on titan"),
        )

        assertThat(AnimeSpecialistLinker.confidence(attackOnTitan, candidate))
            .isEqualTo(SpecialistLinkConfidence.POSSIBLE)
    }

    @Test
    fun `punctuation and case do not break a title match`() {
        val work = attackOnTitan.copy(titles = listOf("Shingeki no Kyojin: The Final Season"))
        val candidate = SpecialistCandidate(
            source = "anilist",
            sourceId = "1",
            titles = listOf("SHINGEKI NO KYOJIN THE FINAL SEASON"),
            year = 2013,
            episodeCount = 89,
        )

        assertThat(AnimeSpecialistLinker.confidence(work, candidate))
            .isEqualTo(SpecialistLinkConfidence.CONFIDENT)
    }
}
