package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.ProfileLevel

/** Points → level curve, a faithful port of the web's `getLevelInfo()`. */
object BadgeLevels {

    private const val LEGEND = 300
    private const val PRO = 150
    private const val EXPERT = 75
    private const val AMATEUR = 30

    fun levelFor(points: Int): ProfileLevel = when {
        points >= LEGEND -> ProfileLevel(name = "أسطوري", next = null, progress = 100f)
        points >= PRO -> ProfileLevel(name = "محترف", next = LEGEND, progress = (points - PRO) / 150f * 100f)
        points >= EXPERT -> ProfileLevel(name = "خبير", next = PRO, progress = (points - EXPERT) / 75f * 100f)
        points >= AMATEUR -> ProfileLevel(name = "هاوي", next = EXPERT, progress = (points - AMATEUR) / 45f * 100f)
        else -> ProfileLevel(name = "مبتدئ", next = AMATEUR, progress = points / 30f * 100f)
    }
}
