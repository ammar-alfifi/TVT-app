package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.runtime.Immutable
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.feature.details.DetailsInsights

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
    val cellDescriptionMineUnrated: (season: String, episode: String) -> String,
    val noSeasonRatings: String,
)

/**
 * Builds the ratings views once per data change (MODIFICATIONS §4.4).
 *
 * Called from `remember` in [SeasonSection], never from a cell: the matrix and the strip are the
 * same chart at two zooms, so they share one cell builder, one band lookup and one description.
 */
internal object SeasonRatingsModel {

    /**
     * Whether the «my ratings» view may be offered for this scope at all. It needs both sides:
     * a visible community score to replace and one of the owner's own scores drawn by a cell
     * in scope — with no ratings of one's own (or none left visible) the switch would only
     * offer an all-dash grid, so the caller hides it and spends no space on it.
     *
     * [seasonNumber] null means the whole-series matrix (main seasons only); a number means
     * that one season's strip. Scores outside a season's spine have no cell and do not count.
     */
    fun mineOfferedInScope(
        seasons: List<SeasonSummary>,
        ratings: Map<Int, Map<Int, RatingValue>>,
        myRatings: Map<Int, Map<Int, Double?>>,
        seasonNumber: Int?,
    ): Boolean {
        val scoped = if (seasonNumber == null) {
            seasons.filter { it.seasonNumber > 0 }
        } else {
            seasons.filter { it.seasonNumber == seasonNumber }
        }
        fun inSpine(season: SeasonSummary, episodeNumber: Int): Boolean =
            season.numbers.takeIf { it.isNotEmpty() }?.let { episodeNumber in it } ?: true
        val hasMine = scoped.any { season ->
            myRatings[season.seasonNumber].orEmpty().any { (number, value) ->
                value != null && inSpine(season, number)
            }
        }
        if (!hasMine) return false
        return scoped.any { season ->
            ratings[season.seasonNumber].orEmpty().any { (number, rating) ->
                rating.value > 0.0 && rating.value.isFinite() && inSpine(season, number)
            }
        }
    }

    /** The matrix, or null when there is no main season to draw. */
    fun buildMatrix(
        seasons: List<SeasonSummary>,
        ratings: Map<Int, Map<Int, RatingValue>>,
        myRatings: Map<Int, Map<Int, Double?>>,
        labels: RatingsLabels,
        buckets: List<RatingBucket> = defaultRatingBuckets,
        source: ShareRatingsSource = ShareRatingsSource.PUBLIC,
    ): MatrixModel? {
        val columns = seasons.filter { it.seasonNumber > 0 }.sortedBy { it.seasonNumber }
        if (columns.isEmpty()) return null
        // Rows come from the spine alone. A rating for a number the spine does not hold is not a
        // row: the spine is what the app counts, and a stray score must not invent an episode.
        // No row cap (ANIME_SUPPORT Card 6): the old 60-row ceiling silently hid episodes of
        // long seasons. The matrix composable lazy-composes its rows instead.
        val rows = columns.maxOf { it.effectiveNumbers.size }
        // Row labels borrow the first column's numbering only when every column shares
        // the same space; in a mixed space (absolute 1..1180 beside TMDB 1156..1180) the
        // borrowed label would misname most cells — rows are positions, label them so.
        val sharedSpace = columns.mapNotNull { it.effectiveNumbers.firstOrNull() }.distinct().size <= 1
        return MatrixModel(
            rowLabels = (1..rows).map { row ->
                val borrowed = if (sharedSpace) {
                    columns.first().effectiveNumbers.getOrNull(row - 1)
                } else {
                    null
                }
                labels.episodeCode(borrowed ?: row)
            },
            columns = columns.map { season ->
                val seasonRatings = ratings[season.seasonNumber].orEmpty()
                val mine = myRatings[season.seasonNumber].orEmpty()
                MatrixColumnModel(
                    seasonNumber = season.seasonNumber,
                    label = labels.seasonCode(season.seasonNumber),
                    cells = (1..rows).map { row ->
                        val number = season.effectiveNumbers.getOrNull(row - 1)
                        cell(
                            seasonNumber = season.seasonNumber,
                            episodeNumber = number ?: row,
                            rating = number?.let { seasonRatings[it] },
                            myRating = number?.let { mine[it] },
                            present = number != null,
                            labels = labels,
                            buckets = buckets,
                            source = source,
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
        loadedNumbers: List<Int> = emptyList(),
        source: ShareRatingsSource = ShareRatingsSource.PUBLIC,
    ): SeasonStripModel {
        // Before the seal, a loaded season's real numbers (1156..1180) outrank the
        // summary's dense 1..N fallback: cells drawn from the fallback would key scores
        // that do not exist and focus episodes that are not on screen. A sealed summary
        // always wins over a possibly partial loaded list.
        val numbers = if (season.numbers.isEmpty()) {
            loadedNumbers.ifEmpty { season.effectiveNumbers }
        } else {
            season.effectiveNumbers
        }
        // The title's average describes the drawn cells: scores outside the spine (no cell
        // exists for them) must not move it, and in «my ratings» it is my average, not IMDb's.
        val average = if (source == ShareRatingsSource.MINE) {
            val mineNumbers = numbers.toSet()
            myRatings.entries
                .filter { (number, _) -> mineNumbers.isEmpty() || number in mineNumbers }
                .mapNotNull { (_, value) -> value?.takeIf { it.isFinite() && it > 0.0 } }
                .takeIf { it.isNotEmpty() }
                ?.let { values -> values.sumOf { it } / values.size }
        } else {
            DetailsInsights.seasonRatingSummary(
                if (numbers.isEmpty()) ratings else ratings.filterKeys { it in numbers },
            )?.average
        }
        val seasonLabel = labels.seasonLabel(season.seasonNumber, season.name)
        val title = if (average == null) {
            seasonLabel
        } else {
            labels.seasonWithAverage(seasonLabel, RatingFormat.oneDecimal(average))
        }
        return SeasonStripModel(
            title = title,
            emptyLabel = if (numbers.isEmpty()) labels.noSeasonRatings else null,
            cells = numbers.map { number ->
                cell(
                    seasonNumber = season.seasonNumber,
                    episodeNumber = number,
                    rating = ratings[number],
                    myRating = myRatings[number],
                    present = true,
                    labels = labels,
                    showEpisodeLabel = true,
                    buckets = buckets,
                    source = source,
                )
            },
        )
    }

    /**
     * The single place a cell's text, colour band and announcement are decided.
     *
     * [ShareRatingsSource.PUBLIC] is the community view: its score, its band, and a star plus
     * suffix when the episode is also yours. [ShareRatingsSource.MINE] swaps the lead: my
     * score and its band, with no star or suffix — every drawn score is already mine, so
     * marking each one again would only repeat what the view itself says.
     */
    internal fun cell(
        seasonNumber: Int,
        episodeNumber: Int,
        rating: RatingValue?,
        myRating: Double?,
        present: Boolean,
        labels: RatingsLabels,
        buckets: List<RatingBucket> = defaultRatingBuckets,
        showEpisodeLabel: Boolean = false,
        source: ShareRatingsSource = ShareRatingsSource.PUBLIC,
    ): RatingCellModel {
        val value = rating?.value?.takeIf { it > 0.0 }
        val mineOnly = source == ShareRatingsSource.MINE
        val mine = !mineOnly && myRating != null
        // A cell with no community score still shows the score you gave it: "—" next to your own
        // star would claim the episode is unrated.
        val shown = if (mineOnly) myRating else value ?: myRating
        val scored = if (mineOnly) myRating != null else value != null
        val description = if (mineOnly && myRating == null) {
            labels.cellDescriptionMineUnrated(
                seasonNumber.toString(),
                episodeNumber.toString(),
            )
        } else {
            labels.cellDescription(
                seasonNumber.toString(),
                episodeNumber.toString(),
                RatingFormat.oneDecimal(shown ?: 0.0),
                scored,
            ) + if (mine) labels.mineSuffix else ""
        }
        return RatingCellModel(
            episodeNumber = episodeNumber,
            scoreText = shown?.let(RatingFormat::oneDecimal) ?: labels.unratedShort,
            episodeLabel = if (showEpisodeLabel) labels.episodeCode(episodeNumber) else null,
            description = description,
            band = bucketFor(if (mineOnly) myRating else value, buckets),
            mine = mine,
            hasScore = scored,
            present = present,
        )
    }
}

/** Western digits everywhere (MODIFICATIONS §4.5) — e.g. `8.25`, `9.0`. */
