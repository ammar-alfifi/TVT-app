package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The storage boundary owns JSON names; the domain owns none. */
class SmartListDefinitionCodecTest {

    @Test
    fun `a versioned definition round-trips`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(
                yearFrom = 2000,
                yearTo = 2016,
                minMyRating = 7.5,
                watchState = SmartListWatchState.WATCHED,
            ),
        )
        val raw = SmartListDefinitionCodec.encode(definition)
        assertThat(raw).contains("\"schemaVersion\":$SMART_LIST_SCHEMA_VERSION")
        assertThat(raw).contains("\"scope\":\"episodes\"")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)
    }

    @Test
    fun `unreadable and unsupported payloads are rejected, not widened`() {
        assertThat(SmartListDefinitionCodec.decode(null)).isNull()
        assertThat(SmartListDefinitionCodec.decode("   ")).isNull()
        assertThat(SmartListDefinitionCodec.decode("{broken")).isNull()
        assertThat(
            SmartListDefinitionCodec.decode(
                """{"schemaVersion":${SMART_LIST_SCHEMA_VERSION + 1},"scope":"works","conditions":{}}""",
            ),
        ).isNull()
        assertThat(
            SmartListDefinitionCodec.decode(
                """{"schemaVersion":1,"scope":"future","conditions":{}}""",
            ),
        ).isNull()
    }

    @Test
    fun `a payload saved by an older build with contradictory rules still reads as a smart list`() {
        // D-E: the editor refuses to *create* such a pair; a row an older build already wrote must
        // never turn into «تحتاج إصلاح» because the app learned a new objection.
        val raw = """{"schemaVersion":2,"scope":"movies","conditions":{"unratedOnly":true,"minMyRating":7.0}}"""

        val definition = SmartListDefinitionCodec.decode(raw)

        assertThat(definition).isNotNull()
        assertThat(definition!!.isValid).isTrue()
        assertThat(definition.conditions.contradictions()).isNotEmpty()

        // The ceiling twin reads too: it is an editor contradiction, not an unreadable payload.
        val withCeiling =
            """{"schemaVersion":2,"scope":"movies","conditions":{"unratedOnly":true,"maxMyRating":6.0}}"""
        val ceiling = SmartListDefinitionCodec.decode(withCeiling)
        assertThat(ceiling).isNotNull()
        assertThat(ceiling!!.isValid).isTrue()
        assertThat(ceiling.conditions.contradictions()).isNotEmpty()
    }

    @Test
    fun `a future payload still offers the understood fields to the editor`() {
        val raw = """{"schemaVersion":9,"scope":"movies","conditions":{"yearFrom":2001,"rule":7}}"""
        assertThat(SmartListDefinitionCodec.decode(raw)).isNull()
        assertThat(SmartListDefinitionCodec.decodePartially(raw)?.scope)
            .isEqualTo(SmartListScope.MOVIES)
        assertThat(SmartListDefinitionCodec.decodePartially(raw)?.conditions?.yearFrom)
            .isEqualTo(2001)
        // …but saving back over it must be refused: the unknown fields would be dropped silently.
        assertThat(SmartListDefinitionCodec.isNewerThanCurrent(raw)).isTrue()
        assertThat(SmartListDefinitionCodec.isNewerThanCurrent("not json")).isFalse()
        assertThat(SmartListDefinitionCodec.isNewerThanCurrent(null)).isFalse()
    }

    @Test
    fun `a genre rule round-trips as part of the payload`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(genreIds = setOf(28)),
        )

        val raw = SmartListDefinitionCodec.encode(definition)

        assertThat(raw).contains("\"genreIds\":[28]")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)
    }

    @Test
    fun `a version 2 payload becomes one genre and keeps every other rule`() {
        // Written by the build that only knew a single genre id.
        val v2 = """{"schemaVersion":2,"scope":"series","conditions":{"genreId":10759,""" +
            """"minImdbRating":7.0,"personalStatus":"watched","addedWithinDays":30}}"""

        val decoded = SmartListDefinitionCodec.decode(v2)

        assertThat(decoded?.schemaVersion).isEqualTo(SMART_LIST_SCHEMA_VERSION)
        assertThat(decoded?.conditions?.genreIds).containsExactly(10759)
        assertThat(decoded?.conditions?.minImdbRating).isEqualTo(7.0)
        assertThat(decoded?.conditions?.watchState).isEqualTo(SmartListWatchState.WATCHED)
        assertThat(decoded?.conditions?.addedWithinDays).isEqualTo(30)
        // The upgrade is a read: the list gives the same rows it gave before.
        assertThat(decoded?.isValid).isTrue()
    }

    @Test
    fun `the six version 3 rules round-trip together`() {
        // A series scope can carry every one of them: genres are per kind, and «أتابعها الآن» is
        // about a show. The show rule itself is the episode scope's, tested on its own below.
        val definition = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(
                genreIds = setOf(28, 35),
                inLibrary = true,
                memberOfListId = 12L,
                ratedWithinDays = 30,
                watchState = SmartListWatchState.IN_PROGRESS,
            ),
        )

        val raw = SmartListDefinitionCodec.encode(definition)

        assertThat(raw).contains("\"schemaVersion\":$SMART_LIST_SCHEMA_VERSION")
        assertThat(raw).contains("\"genreIds\":[28,35]")
        assertThat(raw).contains("\"memberOfListId\":12")
        assertThat(raw).contains("\"inLibrary\":true")
        assertThat(raw).contains("\"ratedWithinDays\":30")
        assertThat(raw).contains("\"watchState\":\"in_progress\"")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)
    }

    @Test
    fun `a show rule round-trips inside an episode scope`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(showId = 55L),
        )

        assertThat(SmartListDefinitionCodec.decode(SmartListDefinitionCodec.encode(definition)))
            .isEqualTo(definition)
    }

    @Test
    fun `a version 3 payload on an older build is still refused, not half read`() {
        // The reader only accepts up to its own version: that is what keeps «تحتاج إصلاح» honest.
        // (The newer-than-current version moves up with SMART_LIST_SCHEMA_VERSION.)
        val newerVersion = SMART_LIST_SCHEMA_VERSION + 1
        val newer = """{"schemaVersion":$newerVersion,"scope":"movies","conditions":{"genreIds":[28]}}"""

        assertThat(SmartListDefinitionCodec.decode(newer)).isNull()
        assertThat(SmartListDefinitionCodec.versionOf(newer)).isEqualTo(newerVersion)
    }

    @Test
    fun `the anime rule survives a round trip and a v3 payload reads with it off`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.WORKS,
            conditions = SmartListConditions(animeOnly = true, minMyRating = 8.0),
        )

        assertThat(SmartListDefinitionCodec.decode(SmartListDefinitionCodec.encode(definition)))
            .isEqualTo(definition.copy(schemaVersion = SMART_LIST_SCHEMA_VERSION))

        val v3 = """{"schemaVersion":3,"scope":"works","conditions":{"minMyRating":8.0}}"""
        assertThat(SmartListDefinitionCodec.decode(v3)?.conditions?.animeOnly).isFalse()
    }

    @Test
    fun `a version 1 payload is upgraded on read and keeps its results`() {
        // Written by a build before the genre rule existed: no `genreId` key at all.
        val v1 = """{"schemaVersion":1,"scope":"movies","conditions":{"yearFrom":2000,""" +
            """"yearTo":2016,"minImdbRating":8.0,"personalStatus":"unwatched"}}"""

        val decoded = SmartListDefinitionCodec.decode(v1)

        // The upgrade happens here, once: the stored payload is never rewritten to be readable.
        assertThat(decoded?.schemaVersion).isEqualTo(SMART_LIST_SCHEMA_VERSION)
        assertThat(decoded?.scope).isEqualTo(SmartListScope.MOVIES)
        assertThat(decoded?.conditions).isEqualTo(
            SmartListConditions(
                yearFrom = 2000,
                yearTo = 2016,
                minImdbRating = 8.0,
                watchState = SmartListWatchState.UNWATCHED,
            ),
        )
        // «any genre» is exactly what the v1 list meant, so its results do not change.
        assertThat(decoded?.isValid).isTrue()
    }

    @Test
    fun `a pre-migration payload from v25 is still read after the version bump`() {
        // `MIGRATION_25_26` writes the fields as they were then (status spelled the old way), with
        // whatever version the constant held: the reader must not care which one it was.
        val migrated = """{"schemaVersion":1,"scope":"series","conditions":{""" +
            """"minUserRating":null,"personalStatus":"watchlist"}}"""

        val decoded = SmartListDefinitionCodec.decode(migrated)

        assertThat(decoded?.conditions?.inWatchlist).isTrue()
        assertThat(decoded?.conditions?.watchState).isEqualTo(SmartListWatchState.ANY)
        assertThat(decoded?.isValid).isTrue()
    }

    @Test
    fun `the cheap rules round-trip inside the current payload`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(
                maxMyRating = 6.5,
                reviewed = true,
                watchedWithinDays = 30,
                addedWithinDays = 7,
            ),
        )

        val raw = SmartListDefinitionCodec.encode(definition)

        assertThat(raw).contains("\"schemaVersion\":$SMART_LIST_SCHEMA_VERSION")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)

        // «غير مقيّم» is its own rule (and excludes a ceiling); it round-trips the same way.
        val unrated = definition.copy(
            conditions = definition.conditions.copy(maxMyRating = null, unratedOnly = true),
        )
        assertThat(
            SmartListDefinitionCodec.decode(SmartListDefinitionCodec.encode(unrated)),
        ).isEqualTo(unrated)
    }

    @Test
    fun `the version 5 dimensions round-trip and older statuses upgrade into them`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(
                watchState = SmartListWatchState.UNWATCHED,
                inWatchlist = true,
                liked = false,
                reviewed = false,
                seasonNumber = null,
            ),
        )
        val raw = SmartListDefinitionCodec.encode(definition)
        assertThat(raw).contains("\"watchState\":\"unwatched\"")
        assertThat(raw).contains("\"inWatchlist\":true")
        assertThat(raw).contains("\"liked\":false")
        assertThat(raw).contains("\"reviewed\":false")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)

        // A v4 payload that only knew the single status and «لها مراجعة» reads as the same rules.
        val v4 = """{"schemaVersion":4,"scope":"movies","conditions":{""" +
            """"personalStatus":"liked","reviewedOnly":true,"animeOnly":false}}"""
        val upgraded = SmartListDefinitionCodec.decode(v4)
        assertThat(upgraded).isNotNull()
        assertThat(upgraded!!.conditions.watchState).isEqualTo(SmartListWatchState.ANY)
        assertThat(upgraded.conditions.liked).isTrue()
        assertThat(upgraded.conditions.reviewed).isTrue()
        assertThat(upgraded.conditions.inWatchlist).isNull()

        // An episode season round-trips; a works season is refused by the domain on read.
        val episodeSeason = SmartListDefinition(
            scope = SmartListScope.EPISODES,
            conditions = SmartListConditions(seasonNumber = 2, showId = 5L),
        )
        assertThat(SmartListDefinitionCodec.decode(SmartListDefinitionCodec.encode(episodeSeason)))
            .isEqualTo(episodeSeason)
        val invalidSeason = """{"schemaVersion":5,"scope":"works","conditions":{"seasonNumber":2}}"""
        assertThat(SmartListDefinitionCodec.decode(invalidSeason)).isNull()
    }

    @Test
    fun `version 6 adds the imdb ceiling and the result limit and older payloads read them off`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(
                minImdbRating = 9.0,
                maxImdbRating = 9.5,
                limit = 5,
            ),
        )
        val raw = SmartListDefinitionCodec.encode(definition)
        assertThat(raw).contains("\"maxImdbRating\":9.5")
        assertThat(raw).contains("\"limit\":5")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)

        val v5 = """{"schemaVersion":5,"scope":"series","conditions":{""" +
            """"minMyRating":7.0,"watchState":"watched"}}"""
        val upgraded = SmartListDefinitionCodec.decode(v5)
        assertThat(upgraded?.conditions?.maxImdbRating).isNull()
        assertThat(upgraded?.conditions?.limit).isNull()
        assertThat(upgraded?.conditions?.watchState).isEqualTo(SmartListWatchState.WATCHED)
        assertThat(upgraded?.isValid).isTrue()
    }
}
