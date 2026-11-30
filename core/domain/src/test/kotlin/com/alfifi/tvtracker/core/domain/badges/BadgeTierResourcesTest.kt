package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The tier is stored as a wire key (`silver`) and must never be drawn as one: the achievement
 * notification printed it inside an Arabic sentence. Each tier therefore carries its own resource,
 * and an unknown key has to be distinguishable from a known one so the caller can degrade instead
 * of guessing.
 */
class BadgeTierResourcesTest {

    @Test
    fun `every tier carries a text resource`() {
        assertThat(BadgeTier.entries.filter { it.titleRes == 0 }.map { it.raw }).isEmpty()
    }

    @Test
    fun `no two tiers share a resource`() {
        assertThat(BadgeTier.entries.map { it.titleRes }.toSet()).hasSize(BadgeTier.entries.size)
    }

    @Test
    fun `an unknown tier is null instead of a substituted one`() {
        // fromRaw() has a bronze fallback for DB reads; naming a real tier would be a lie in a
        // sentence, so the notification path asks this question instead.
        assertThat(BadgeTier.fromRawOrNull("diamond")).isNull()
        assertThat(BadgeTier.fromRawOrNull("")).isNull()
        assertThat(BadgeTier.fromRawOrNull("gold")).isEqualTo(BadgeTier.GOLD)
        BadgeTier.entries.forEach { tier ->
            assertThat(BadgeTier.fromRawOrNull(tier.raw)).isEqualTo(tier)
        }
    }
}
