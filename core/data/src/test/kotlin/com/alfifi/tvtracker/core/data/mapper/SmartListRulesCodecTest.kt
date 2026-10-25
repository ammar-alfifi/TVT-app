package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The stored shape of a smart list's rules.
 *
 * The codec is the only thing between a rule set and the database, so it must round-trip every
 * field, ignore what a newer build wrote, and never throw on a row it cannot read.
 */
class SmartListRulesCodecTest {

    @Test
    fun `a full rule set round-trips`() {
        val rules = SmartListRules(
            mediaType = SmartListRules.MEDIA_TYPE_TV,
            yearFrom = 2000,
            yearTo = 2016,
            minImdbRating = 8.0,
            minUserRating = 7.5,
            status = SmartListStatus.WATCHLIST,
        )

        assertThat(SmartListRulesCodec.decode(SmartListRulesCodec.encode(rules))).isEqualTo(rules)
    }

    @Test
    fun `a plain list stores no rules at all`() {
        assertThat(SmartListRulesCodec.encode(null)).isNull()
        assertThat(SmartListRulesCodec.decode(null)).isNull()
        assertThat(SmartListRulesCodec.decode("   ")).isNull()
    }

    @Test
    fun `an unknown status and an extra key degrade instead of failing`() {
        val raw = """{"mediaType":"movie","status":"FROM_THE_FUTURE","director":42}"""

        val rules = SmartListRulesCodec.decode(raw)

        assertThat(rules).isNotNull()
        assertThat(rules?.mediaType).isEqualTo("movie")
        assertThat(rules?.status).isEqualTo(SmartListStatus.ANY)
    }

    @Test
    fun `corrupt json reads as a plain list`() {
        assertThat(SmartListRulesCodec.decode("""{"yearFrom":}""")).isNull()
    }
}
