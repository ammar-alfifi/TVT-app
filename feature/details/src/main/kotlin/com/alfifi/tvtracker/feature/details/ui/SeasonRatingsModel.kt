package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Immutable
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.feature.details.DetailsInsights
import java.util.Locale

/**
 * One cell of the ratings grid, with everything it prints already computed.
 *
 * The composable only puts these values where they belong: no `stringResource`, no formatting and
 * no band lookup run while the cell is measured. A cell that the season does not have (a shorter
 * season kept level with the taller ones) is a model too — [present] is false and it renders as the
 * gap `Spacer` it always was, so the row grid stays identical.
 */
@Immutable
data class RatingCellModel(
    val episodeNumber: Int,
    val scoreText: String,
    /** The episode code printed inside a strip cell; null in the matrix, which has a label column. */
    val episodeLabel: String?,
    val description: String,
    val band: RatingBucket?,
    val mine: Boolean,
    val hasScore: Boolean,
    val present: Boolean,
)

/** One season column of the matrix: its header and one cell per row (or a gap). */
@Immutable
data class MatrixColumnModel(
    val seasonNumber: Int,
    val label: String,
    val cells: List<RatingCellModel>,
)

/** The whole matrix: the episode labels column and one column per season. */
@Immutable
data class MatrixModel(
    val rowLabels: List<String>,
    val columns: List<MatrixColumnModel>,
)

/** One season rotated as a strip: its title line, the empty-season line, and its cells. */
@Immutable
data class SeasonStripModel(
    val title: String,
    val emptyLabel: String?,
    val cells: List<RatingCellModel>,
)

/**
 * The strings the model needs, read from `strings.xml` once by the composition layer. The builder
 * never sees a `Context`, so it stays testable on the JVM and `strings.xml` stays the only source.
 */
@Immutable
class RatingsLabels(
    val episodeCode: (Int) -> String,
    val seasonCode: (Int) -> String,
    val seasonLabel: (number: Int, name: String?) -> String,
    val seasonWithAverage: (label: String, average: String) -> String,
    val unratedShort: String,
    val mineSuffix: String,
    val cellDescription: (season: String, episode: String, score: String, rated: Boolean) -> String,
    val noSeasonRatings: String,
)

/**
 * Builds the ratings views once per data change (MODIFICATIONS §4.4).
 *
 * Called from `remember` in [SeasonSection], never from a cell: the matrix and the strip are the
 * same chart at two zooms, so they share one cell builder, one band lookup and one description.
 */
internal object SeasonRatingsModel {

    /** The matrix, or null when there is no main season to draw. */
    fun buildMatrix(
        seasons: List<SeasonSummary>,
        ratings: Map<Int, Map<Int, RatingValue>>,
        myRatings: Map<Int, Map<Int, Double?>>,
        labels: RatingsLabels,
        buckets: List<RatingBucket> = defaultRatingBuckets,
    ): MatrixModel? {
        val columns = seasons.filter { it.seasonNumber > 0 }.sortedBy { it.seasonNumber }
        if (columns.isEmpty()) return null
        val rows = columns.maxOf { season ->
            maxOf(season.episodeCount, ratings[season.seasonNumber]?.keys?.maxOrNull() ?: 0)
        }.coerceAtMost(MAX_MATRIX_ROWS)
        return MatrixModel(
            rowLabels = (1..rows).map { labels.episodeCode(it) },
            columns = columns.map { season ->
                val seasonRatings = ratings[season.seasonNumber].orEmpty()
                val mine = myRatings[season.seasonNumber].orEmpty()
                val filled = maxOf(season.episodeCount, seasonRatings.keys.maxOrNull() ?: 0)
                MatrixColumnModel(
                    seasonNumber = season.seasonNumber,
                    label = labels.seasonCode(season.seasonNumber),
                    cells = (1..rows).map { episode ->
                        cell(
                            seasonNumber = season.seasonNumber,
                            episodeNumber = episode,
                            rating = seasonRatings[episode],
                            myRating = mine[episode],
                            present = episode <= filled,
                            labels = labels,
                            buckets = buckets,
                        )
                    },
                )
            },
        )
    }

    /**
     * One season as a wide strip. The title carries the season's average, so it is part of the
     * model: the composable never computes `DetailsInsights.seasonRatingSummary` itself.
     */
    fun buildStrip(
        season: SeasonSummary,
        ratings: Map<Int, RatingValue>,
        myRatings: Map<Int, Double?>,
        labels: RatingsLabels,
        buckets: List<RatingBucket> = defaultRatingBuckets,
    ): SeasonStripModel {
        val summary = DetailsInsights.seasonRatingSummary(ratings)
        val episodeCount = maxOf(season.episodeCount, ratings.keys.maxOrNull() ?: 0)
        val seasonLabel = labels.seasonLabel(season.seasonNumber, season.name)
        val title = if (summary == null) {
            seasonLabel
        } else {
            labels.seasonWithAverage(seasonLabel, formatScore(summary.average))
        }
        return SeasonStripModel(
            title = title,
            emptyLabel = if (episodeCount == 0) labels.noSeasonRatings else null,
            cells = if (episodeCount == 0) {
                emptyList()
            } else {
                (1..episodeCount).map { episode ->
                    cell(
                        seasonNumber = season.seasonNumber,
                        episodeNumber = episode,
                        rating = ratings[episode],
                        myRating = myRatings[episode],
                        present = true,
                        labels = labels,
                        showEpisodeLabel = true,
                        buckets = buckets,
                    )
                }
            },
        )
    }

    /** The single place a cell's text, colour band and announcement are decided. */
    internal fun cell(
        seasonNumber: Int,
        episodeNumber: Int,
        rating: RatingValue?,
        myRating: Double?,
        present: Boolean,
        labels: RatingsLabels,
        buckets: List<RatingBucket> = defaultRatingBuckets,
        showEpisodeLabel: Boolean = false,
    ): RatingCellModel {
        val value = rating?.value?.takeIf { it > 0.0 }
        val mine = myRating != null
        // A cell with no community score still shows the score you gave it: "—" next to your own
        // star would claim the episode is unrated.
        val shown = value ?: myRating
        val description = labels.cellDescription(
            seasonNumber.toString(),
            episodeNumber.toString(),
            formatScore(shown ?: 0.0),
            value != null,
        ) + if (mine) labels.mineSuffix else ""
        return RatingCellModel(
            episodeNumber = episodeNumber,
            scoreText = shown?.let(::formatScore) ?: labels.unratedShort,
            episodeLabel = if (showEpisodeLabel) labels.episodeCode(episodeNumber) else null,
            description = description,
            band = bucketFor(value, buckets),
            mine = mine,
            hasScore = value != null,
            present = present,
        )
    }

    private const val MAX_MATRIX_ROWS = 60
}

/** Separates a cell's announcement from the "yours" addendum. */
internal const val ARABIC_COMMA = "، "

/** Western digits everywhere (MODIFICATIONS §4.5) — e.g. `8.25`, `9.0`. */
internal fun formatScore(value: Double): String = String.format(Locale.US, "%.1f", value)
