package com.alfifi.tvtracker.feature.settings

import com.google.common.truth.Truth.assertThat
import com.zaki.dynamic.core.model.ThemeId
import com.zaki.dynamic.core.themes.DefaultMaterial3Themes
import org.junit.Test

/** Both ends of a family must survive a round trip through the stored theme id. */
class ThemeFamilyNamesTest {

    @Test
    fun `a family light and dark ids resolve back to that same family`() {
        val families = DefaultMaterial3Themes.getFamilies()
        assertThat(families).isNotEmpty()

        families.forEach { family ->
            assertThat(families.familyOf(family.light.id)).isSameInstanceAs(family)
            assertThat(families.familyOf(family.dark.id)).isSameInstanceAs(family)
        }
    }

    @Test
    fun `an id no family owns resolves to null`() {
        val families = DefaultMaterial3Themes.getFamilies()
        val owned = families.flatMap { listOf(it.id.value, it.light.id.value, it.dark.id.value) }
        var candidate = "missing_family"
        while (candidate in owned) candidate += "_extra"

        assertThat(families.familyOf(ThemeId(candidate))).isNull()
    }
}
