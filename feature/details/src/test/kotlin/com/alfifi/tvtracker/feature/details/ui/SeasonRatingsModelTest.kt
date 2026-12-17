package com.alfifi.tvtracker.feature.details.ui

import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Locks the one place a ratings cell is decided: its score, its band, its announcement and its
 * gap state. The composable only prints what these models carry, so this table is the visual
 * contract of the matrix and the strip.
 */
class SeasonRatingsModelTest {

    private val labels = RatingsLabels(
        episodeCode = { "ح$it" },
        seasonCode = { "م$it" },
        seasonLabel = { number, name -> name?.takeIf { it.isNotBlank() } ?: "الموسم $number" },
        seasonWithAverage = { label, average -> "$label (متوسط $average)" },
        unratedShort = "—",
        mineSuffix = "، قيّمتها",
        cellDescription = { season, episode, score, rated ->
            if (rated) {
                "الموسم $season، الحلقة $episode، التقييم $score"
            } else {
                "الموسم $season، الحلقة $episode، بلا تقييم عام"
            }
        },
        cellDescriptionMineUnrated = { season, episode ->
            "الموسم $season، الحلقة $episode، لم تقيّمها"
        },
        noSeasonRatings = "لا توجد تقييمات",
    )

    private fun cell(
        rating: Double?,
        myRating: Double? = null,
        episode: Int = 8,
        source: ShareRatingsSource = ShareRatingsSource.PUBLIC,
    ) = SeasonRatingsModel.cell(
        seasonNumber = 1,
        episodeNumber = episode,
        rating = rating?.let { imdb(it) },
        myRating = myRating,
        present = true,
        labels = labels,
        source = source,
    )

    @Test
    fun `a scored cell prints one decimal and carries its band`() {
        val cases = listOf(
            4.9 to "<5",
            5.0 to "5–6",
            6.0 to "6–7",
            8.0 to "8–9",
            9.7 to "9.7+",
            10.0 to "9.7+",
        )
        for ((score, band) in cases) {
            val model = cell(score)
            assertThat(model.scoreText).isEqualTo(String.format(java.util.Locale.US, "%.1f", score))
            assertThat(model.band?.label).isEqualTo(band)
            assertThat(model.hasScore).isTrue()
            assertThat(model.mine).isFalse()
            assertThat(model.description).isEqualTo(
                "الموسم 1، الحلقة 8، التقييم ${String.format(java.util.Locale.US, "%.1f", score)}",
            )
        }
    }

    @Test
    fun `an unscored cell prints the dash and has no band`() {
        for (rating in listOf(null, 0.0)) {
            val model = cell(rating)
            assertThat(model.scoreText).isEqualTo("—")
            assertThat(model.band).isNull()
            assertThat(model.hasScore).isFalse()
            assertThat(model.description).isEqualTo("الموسم 1، الحلقة 8، بلا تقييم عام")
        }
    }

    @Test
    fun `a score that is only yours shows your number without a community band`() {
        val model = cell(rating = null, myRating = 7.5)

        // Your number replaces the dash, but the band follows the community score only.
        assertThat(model.scoreText).isEqualTo("7.5")
        assertThat(model.band).isNull()
        assertThat(model.hasScore).isFalse()
        assertThat(model.mine).isTrue()
        assertThat(model.description).isEqualTo("الموسم 1، الحلقة 8، بلا تقييم عام، قيّمتها")
    }

    @Test
    fun `a cell that is also yours ends its announcement with the addendum`() {
        val model = cell(rating = 8.0, myRating = 8.0)

        assertThat(model.mine).isTrue()
        assertThat(model.description).isEqualTo("الموسم 1، الحلقة 8، التقييم 8.0، قيّمتها")
    }

    @Test
    fun `a season shorter than the grid keeps its gap cells`() {
        val model = SeasonRatingsModel.buildMatrix(
            seasons = listOf(summary(1, episodeCount = 3), summary(2, episodeCount = 2)),
            ratings = mapOf(1 to mapOf(1 to imdb(8.0)), 2 to mapOf(1 to imdb(7.0))),
            myRatings = emptyMap(),
            labels = labels,
        )

        assertThat(model).isNotNull()
        assertThat(model!!.rowLabels).containsExactly("ح1", "ح2", "ح3").inOrder()
        assertThat(model.columns.map { it.label }).containsExactly("م1", "م2").inOrder()
        assertThat(model.columns[1].cells.map { it.present }).containsExactly(true, true, false).inOrder()
        // The gap keeps its row/height, so the columns stay aligned.
        assertThat(model.columns[1].cells.last().scoreText).isEqualTo("—")
    }

    @Test
    fun `the matrix is drawn from the main seasons only`() {
        assertThat(
            SeasonRatingsModel.buildMatrix(
                seasons = listOf(summary(0, episodeCount = 4)),
                ratings = emptyMap(),
                myRatings = emptyMap(),
                labels = labels,
            ),
        ).isNull()
    }

    @Test
    fun `the strip carries its title, its average and its episode labels`() {
        val model = SeasonRatingsModel.buildStrip(
            season = summary(2, episodeCount = 2, name = "Season Two"),
            ratings = mapOf(1 to imdb(8.0), 2 to imdb(9.0)),
            myRatings = emptyMap(),
            labels = labels,
        )

        assertThat(model.title).isEqualTo("Season Two (متوسط 8.5)")
        assertThat(model.emptyLabel).isNull()
        assertThat(model.cells.map { it.episodeLabel }).containsExactly("ح1", "ح2").inOrder()
        assertThat(model.cells.map { it.scoreText }).containsExactly("8.0", "9.0").inOrder()
    }

    @Test
    fun `the strip prefers the loaded season numbers over the dense fallback`() {
        // Unsealed summary (numbers invented 1..2) beside a loaded offset season:
        // cells must carry the real numbers the scores are keyed by.
        val model = SeasonRatingsModel.buildStrip(
            season = summary(23, episodeCount = 2, name = "Season 23").copy(numbers = emptyList()),
            ratings = mapOf(1156 to imdb(8.0), 1157 to imdb(9.0)),
            myRatings = emptyMap(),
            labels = labels,
            loadedNumbers = listOf(1156, 1157),
        )

        assertThat(model.cells.map { it.episodeLabel }).containsExactly("ح1156", "ح1157").inOrder()
        assertThat(model.cells.map { it.scoreText }).containsExactly("8.0", "9.0").inOrder()
    }

    @Test
    fun `a season with nothing to show says so instead of drawing an empty grid`() {
        val model = SeasonRatingsModel.buildStrip(
            season = summary(3, episodeCount = 0),
            ratings = emptyMap(),
            myRatings = emptyMap(),
            labels = labels,
        )

        assertThat(model.title).isEqualTo("الموسم 3")
        assertThat(model.emptyLabel).isEqualTo("لا توجد تقييمات")
        assertThat(model.cells).isEmpty()
    }

    @Test
    fun `in my-ratings mode a cell prints my score in my band, with no star or suffix`() {
        val model = cell(rating = 8.0, myRating = 6.5, source = ShareRatingsSource.MINE)

        assertThat(model.scoreText).isEqualTo("6.5")
        assertThat(model.band?.label).isEqualTo("6–7")
        assertThat(model.hasScore).isTrue()
        assertThat(model.mine).isFalse()
        assertThat(model.description).isEqualTo("الموسم 1، الحلقة 8، التقييم 6.5")
    }

    @Test
    fun `in my-ratings mode an episode i did not rate draws unrated, whatever IMDb says`() {
        val model = cell(rating = 8.0, myRating = null, source = ShareRatingsSource.MINE)

        assertThat(model.scoreText).isEqualTo("—")
        assertThat(model.band).isNull()
        assertThat(model.hasScore).isFalse()
        assertThat(model.mine).isFalse()
        assertThat(model.description).isEqualTo("الموسم 1، الحلقة 8، لم تقيّمها")
    }

    @Test
    fun `the strip in my-ratings mode averages my scores, not the community ones`() {
        val model = SeasonRatingsModel.buildStrip(
            season = summary(2, episodeCount = 2, name = "Season Two"),
            ratings = mapOf(1 to imdb(8.0), 2 to imdb(9.0)),
            myRatings = mapOf(1 to 9.0, 2 to 7.0),
            labels = labels,
            source = ShareRatingsSource.MINE,
        )

        assertThat(model.title).isEqualTo("Season Two (متوسط 8.0)")
        assertThat(model.cells.map { it.scoreText }).containsExactly("9.0", "7.0").inOrder()
        assertThat(model.cells.map { it.band?.label }).containsExactly("9–9.7", "7–8").inOrder()
    }

    @Test
    fun `the strip in my-ratings mode with none of mine carries no average`() {
        val model = SeasonRatingsModel.buildStrip(
            season = summary(2, episodeCount = 2, name = "Season Two"),
            ratings = mapOf(1 to imdb(8.0), 2 to imdb(9.0)),
            myRatings = emptyMap(),
            labels = labels,
            source = ShareRatingsSource.MINE,
        )

        assertThat(model.title).isEqualTo("Season Two")
        assertThat(model.cells.map { it.scoreText }).containsExactly("—", "—").inOrder()
    }

    @Test
    fun `my-ratings mode is offered only where both kinds of scores are drawn`() {
        val seasons = listOf(summary(1, episodeCount = 2), summary(2, episodeCount = 2))
        val public = mapOf(
            1 to mapOf(1 to imdb(8.0)),
            2 to mapOf(1 to imdb(7.0)),
        )
        val mineInS1 = mapOf(1 to mapOf(1 to 9.0))

        // Whole series: my scores exist somewhere, public scores exist -> offered.
        assertThat(SeasonRatingsModel.mineOfferedInScope(seasons, public, mineInS1, null)).isTrue()
        // Scoped to the drawn strip: S1 has both, S2 has public only -> only S1 offers it.
        assertThat(SeasonRatingsModel.mineOfferedInScope(seasons, public, mineInS1, 1)).isTrue()
        assertThat(SeasonRatingsModel.mineOfferedInScope(seasons, public, mineInS1, 2)).isFalse()
        // No ratings of mine anywhere -> never offered.
        assertThat(SeasonRatingsModel.mineOfferedInScope(seasons, public, emptyMap(), null)).isFalse()
        // Mine but no visible public scores to replace -> not offered.
        assertThat(SeasonRatingsModel.mineOfferedInScope(seasons, emptyMap(), mineInS1, null)).isFalse()
        // A score outside the spine has no cell, so it cannot offer the switch either.
        val orphan = mapOf(1 to mapOf(99 to 9.0))
        assertThat(SeasonRatingsModel.mineOfferedInScope(seasons, public, orphan, null)).isFalse()
    }

    @Test
    fun `specials never offer my-ratings mode in the whole-series matrix`() {
        val seasons = listOf(summary(0, episodeCount = 2), summary(1, episodeCount = 2))
        val public = mapOf(
            0 to mapOf(1 to imdb(8.0)),
            1 to mapOf(1 to imdb(8.0)),
        )
        val mineOnlyInSpecials = mapOf(0 to mapOf(1 to 9.0))

        assertThat(
            SeasonRatingsModel.mineOfferedInScope(seasons, public, mineOnlyInSpecials, null),
        ).isFalse()
    }

    private fun imdb(value: Double) = RatingValue(value = value, source = RatingSource.IMDB)

    private fun summary(number: Int, episodeCount: Int, name: String? = null) = SeasonSummary(
        seasonNumber = number,
        name = name,
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = episodeCount,
        numbers = (1..episodeCount).toList(),
    )
}
