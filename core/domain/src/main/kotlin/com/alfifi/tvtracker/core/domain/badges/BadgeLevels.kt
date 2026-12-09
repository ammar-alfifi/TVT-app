package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.ProfileLevel

/** Points → level curve, a faithful port of the web's `getLevelInfo()`. */
object BadgeLevels {

    private const val LEGEND = 300
    private const val PRO = 150
    private const val EXPERT = 75
    private const val AMATEUR = 30

    fun levelFor(points: Int): ProfileLevel = when {
        points >= LEGEND -> level("legend", next = null, progress = 100f)
        points >= PRO -> level("pro", next = LEGEND, progress = (points - PRO) / 150f * 100f)
        points >= EXPERT -> level("expert", next = PRO, progress = (points - EXPERT) / 75f * 100f)
        points >= AMATEUR -> level("amateur", next = EXPERT, progress = (points - AMATEUR) / 45f * 100f)
        else -> level("beginner", next = AMATEUR, progress = points / 30f * 100f)
    }

    private fun level(id: String, next: Int?, progress: Float): ProfileLevel =
        ProfileLevel(id = id, next = next, progress = progress.coerceIn(0f, 100f))
}
