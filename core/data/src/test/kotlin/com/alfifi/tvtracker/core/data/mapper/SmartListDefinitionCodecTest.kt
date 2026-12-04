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
        assertThat(raw).contains("\"schemaVersion\":1")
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
    fun `a future payload still offers the understood fields to the editor`() {
        val raw = """{"schemaVersion":9,"scope":"movies","conditions":{"yearFrom":2001,"rule":7}}"""
        assertThat(SmartListDefinitionCodec.decode(raw)).isNull()
        assertThat(SmartListDefinitionCodec.decodePartially(raw)?.scope)
            .isEqualTo(SmartListScope.MOVIES)
        assertThat(SmartListDefinitionCodec.decodePartially(raw)?.conditions?.yearFrom)
            .isEqualTo(2001)
    }
}
