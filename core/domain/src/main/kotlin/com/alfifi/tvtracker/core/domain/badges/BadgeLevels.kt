package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.ProfileLevel

/** Points → level curve, a faithful port of the web's `getLevelInfo()`. */
object BadgeLevels {

    private const val LEGEND = 300
    private const val PRO = 150
    private const val EXPERT = 75
    private const val AMATEUR = 30

    fun levelFor(points: Int): ProfileLevel {
        // A negative score is corrupt input, never a level below beginner: clamp it here, at
        // the one place every caller funnel through, so no band math can see it.
        val safePoints = points.coerceAtLeast(0)
        return when {
            safePoints >= LEGEND -> level("legend", next = null, progress = 100f)
            safePoints >= PRO -> level("pro", next = LEGEND, progress = (safePoints - PRO) / 150f * 100f)
            safePoints >= EXPERT ->
                level("expert", next = PRO, progress = (safePoints - EXPERT) / 75f * 100f)
            safePoints >= AMATEUR ->
                level("amateur", next = EXPERT, progress = (safePoints - AMATEUR) / 45f * 100f)
            else -> level("beginner", next = AMATEUR, progress = safePoints / 30f * 100f)
        }
    }

    private fun level(id: String, next: Int?, progress: Float): ProfileLevel =
        ProfileLevel(id = id, next = next, progress = progress.coerceIn(0f, 100f))
}
