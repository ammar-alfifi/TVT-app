package com.alfifi.tvtracker.core.testing.fake

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

/** The union knobs of the consolidated fakes: every former copy's behaviour in one class. */
class SharedFakesTest {

    @Test
    fun `app preferences fake publishes the pushed value`() = runTest {
        val fake = FakeAppPreferencesSource()

        assertThat(fake.preferences.first()).isEqualTo(AppPreferences())

        fake.values.value = AppPreferences(spoilerProtection = true)

        assertThat(fake.preferences.first().spoilerProtection).isTrue()
    }

    @Test
    fun `content filter fake defaults to hiding adult and flips on set`() = runTest {
        val fake = FakeContentFilterSettings()

        assertThat(fake.hideAdult.value).isTrue()

        fake.setHideAdult(false)

        assertThat(fake.hideAdult.value).isFalse()
    }

    @Test
    fun `rank fake answers the seeded ranking and records both lookups`() = runTest {
        val entries = listOf(GlobalRankEntry(imdbId = "tt1", rank = 1))
        val fake = FakeRankRepository(ranking = entries)

        assertThat(fake.ranking(RankBy.VOTES, 1_000)).isEqualTo(entries)
        assertThat(fake.refresh(RankBy.VOTES, 1_000)).isEqualTo(entries)
        assertThat(fake.works(RankBy.VOTES, MediaKind.MOVIE, 1)).isEqualTo(entries)
        assertThat(fake.rankingRequests).containsExactly(RankBy.VOTES to 1_000)
        assertThat(fake.refreshes).containsExactly(RankBy.VOTES to 1_000)
    }

    @Test
    fun `rank fake refresh failure and hang knobs survive the merge`() = runTest {
        val failing = FakeRankRepository()
        failing.failure = IOException("offline")
        val thrown = try {
            failing.refresh(RankBy.RATING, 500)
            null
        } catch (error: IOException) {
            error
        }
        assertThat(thrown?.message).isEqualTo("offline")
        assertThat(failing.refreshes).containsExactly(RankBy.RATING to 500)

        val hanging = FakeRankRepository().apply { hang = true }
        val deferred = async { hanging.refresh(RankBy.RATING, 500) }
        runCurrent() // let refresh enter its hang before cancelling, or the body never runs
        deferred.cancel()
        val cancelled = try {
            deferred.await()
            null
        } catch (error: CancellationException) {
            error
        }
        assertThat(cancelled).isNotNull()
        assertThat(hanging.cancelledRefreshes).isEqualTo(1)
    }

    @Test
    fun `ratings fake serves both constructor seeds and season knobs`() = runTest {
        val folder = RatingValue(9.0, votes = 10, source = RatingSource.IMDB)
        val ref = MediaRef("movie", 1L)
        val fake = FakeRatingsRepository(
            folderRating = folder,
            browseRatings = mapOf(ref to folder),
            imdbIds = mapOf(ref to "tt1"),
        )
        fake.episodeRatingsBySeason = mapOf(1 to mapOf(1 to folder))
        fake.cachedBySeason = mapOf(1 to mapOf(1 to folder))

        assertThat(fake.ratingFor("tt1", null)).isEqualTo(folder)
        assertThat(fake.resolveBrowse(emptyList())).isEqualTo(mapOf(ref to folder))
        assertThat(fake.imdbIdFor("movie", 1L)).isEqualTo("tt1")
        assertThat(fake.cachedImdbIds(emptyList())).isEqualTo(mapOf(ref to "tt1"))
        assertThat(
            fake.episodeRatings("tt1", season = 1, mediaId = 1L, expectedEpisodeCount = 3),
        ).isEqualTo(mapOf(1 to folder))
        assertThat(fake.cachedEpisodeRatings("tt1", season = 1)).isEqualTo(mapOf(1 to folder))
        assertThat(fake.requestedSeasons).containsExactly(1)
        assertThat(fake.expectedCounts).containsExactly(3)

        fake.rememberTitle("movie", 1L, "tt1", folder)
        fake.enrichLibraryInBackground(emptyList())

        assertThat(fake.rememberedTitles).containsExactly(Triple("movie", 1L, "tt1"))
        assertThat(fake.libraryEnrichCalls).isEqualTo(1)
    }

    @Test
    fun `ratings fake fail-resolve and season failure knobs survive the merge`() = runTest {
        assertThat(
            runCatching { FakeRatingsRepository(failResolve = true).resolveBrowse(emptyList()) }
                .exceptionOrNull(),
        ).isInstanceOf(IllegalStateException::class.java)

        val fake = FakeRatingsRepository().apply {
            errorSeasons = setOf(1)
            failSeasons = setOf(2)
        }
        val thrown = try {
            fake.episodeRatings("tt1", season = 1, mediaId = null, expectedEpisodeCount = null)
            null
        } catch (error: IOException) {
            error
        }
        assertThat(thrown?.message).isEqualTo("network down")
        assertThat(fake.episodeRatings("tt1", season = 2, mediaId = null, expectedEpisodeCount = null)).isEmpty()
    }
}
