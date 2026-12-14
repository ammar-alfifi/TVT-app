package com.alfifi.tvtracker.main

import com.alfifi.tvtracker.di.module.DEFAULT_THEME_FAMILY_ID
import com.google.common.truth.Truth.assertThat
import com.zaki.dynamic.core.themes.palettes.OceanBluePalette
import org.junit.Test

/**
 * Pins the product rule that a fresh install opens in the brand palette: the launcher icon's
 * blue is Ocean Blue's light primary, so the default family must stay Ocean Blue and must not
 * drift back to the wallpaper-derived System family (still selectable, no longer default).
 */
class DefaultThemeTest {

    @Test
    fun `the default theme family is the brand ocean blue`() {
        assertThat(DEFAULT_THEME_FAMILY_ID).isEqualTo(OceanBluePalette.FAMILY_ID)
        assertThat(DEFAULT_THEME_FAMILY_ID).isEqualTo("ocean_blue")
        assertThat(DEFAULT_THEME_FAMILY_ID).isNotEqualTo("system")
    }
}
