package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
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
                personalStatus = SmartListPersonalStatus.WATCHED,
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
        assertThat(definition.conditions.contradictions(definition.scope)).isNotEmpty()
    }

    @Test
    fun `a future payload still offers the understood fields to the editor`() {
        val raw = """{"schemaVersion":9,"scope":"movies","conditions":{"yearFrom":2001,"rule":7}}"""
        assertThat(SmartListDefinitionCodec.decode(raw)).isNull()
        assertThat(SmartListDefinitionCodec.decodePartially(raw)?.scope)
            .isEqualTo(SmartListScope.MOVIES)
        assertThat(SmartListDefinitionCodec.decodePartially(raw)?.conditions?.yearFrom)
            .isEqualTo(2001)
    }

    @Test
    fun `a genre rule round-trips as part of the payload`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.MOVIES,
            conditions = SmartListConditions(genreId = 28),
        )

        val raw = SmartListDefinitionCodec.encode(definition)

        assertThat(raw).contains("\"genreId\":28")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)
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
                personalStatus = SmartListPersonalStatus.UNWATCHED,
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

        assertThat(decoded?.conditions?.personalStatus).isEqualTo(SmartListPersonalStatus.WATCHLIST)
        assertThat(decoded?.isValid).isTrue()
    }

    @Test
    fun `the cheap rules round-trip inside the version 2 payload`() {
        val definition = SmartListDefinition(
            scope = SmartListScope.SERIES,
            conditions = SmartListConditions(
                maxMyRating = 6.5,
                reviewedOnly = true,
                watchedWithinDays = 30,
                addedWithinDays = 7,
            ),
        )

        val raw = SmartListDefinitionCodec.encode(definition)

        assertThat(raw).contains("\"schemaVersion\":2")
        assertThat(SmartListDefinitionCodec.decode(raw)).isEqualTo(definition)

        // «غير مقيّم» is its own rule (and excludes a ceiling); it round-trips the same way.
        val unrated = definition.copy(
            conditions = definition.conditions.copy(maxMyRating = null, unratedOnly = true),
        )
        assertThat(
            SmartListDefinitionCodec.decode(SmartListDefinitionCodec.encode(unrated)),
        ).isEqualTo(unrated)
    }
}
