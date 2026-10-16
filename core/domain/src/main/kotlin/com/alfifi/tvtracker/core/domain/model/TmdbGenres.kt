package com.alfifi.tvtracker.core.domain.model

/**
 * TMDB genre ids → Arabic names, used by the profile taste map without a network round-trip
 * (TMDB genre ids are stable; MODIFICATIONS §6).
 */
object TmdbGenres {

    private val names: Map<Int, String> = mapOf(
        28 to "أكشن",
        12 to "مغامرة",
        16 to "رسوم متحركة",
        35 to "كوميديا",
        80 to "جريمة",
        99 to "وثائقي",
        18 to "دراما",
        10751 to "عائلي",
        14 to "فانتازيا",
        36 to "تاريخي",
        27 to "رعب",
        10402 to "موسيقى",
        9648 to "غموض",
        10749 to "رومانسي",
        878 to "خيال علمي",
        10770 to "فيلم تلفزيوني",
        53 to "إثارة",
        10752 to "حربي",
        37 to "غربي",
        10759 to "أكشن ومغامرة",
        10762 to "أطفال",
        10763 to "أخبار",
        10764 to "واقعي",
        10765 to "خيال علمي وفانتازيا",
        10766 to "دراما مستمرة",
        10767 to "حوار",
        10768 to "حرب وسياسة",
    )

    fun name(id: Int): String = names[id] ?: "أخرى"
}
