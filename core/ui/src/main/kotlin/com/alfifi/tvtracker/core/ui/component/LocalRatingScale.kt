package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.staticCompositionLocalOf
import com.alfifi.tvtracker.core.domain.model.RatingScale

/**
 * The scale the user chose for entering and reading a personal rating.
 *
 * Storage is always 0–10 (`RatingScale.WEB_SCALE`); this only changes the grid the control offers
 * and the number it shows, which is why it is a composition local instead of a parameter on every
 * card that draws stars.
 */
val LocalRatingScale = staticCompositionLocalOf { RatingScale.WEB_SCALE }
