package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.ui.R

/**
 * A genre's display name, resolved from its TMDB id so the label follows the app language instead
 * of whatever language the cached payload happens to carry. Falls back to the source name for an
 * id the app does not know yet.
 */
@Composable
fun genreLabel(id: Int, fallback: String): String {
    val res = GENRE_LABELS[id] ?: return fallback
    return stringResource(res)
}

/** Source names the cached payloads carry, mapped back to the canonical id. */
internal val GENRE_SOURCE_IDS: Map<String, Int> = mapOf(
    "أكشن" to 28, "Action" to 28,
    "مغامرة" to 12, "Adventure" to 12,
    "رسوم متحركة" to 16, "أنيميشن" to 16, "Animation" to 16,
    "كوميديا" to 35, "Comedy" to 35,
    "جريمة" to 80, "جرائم" to 80, "Crime" to 80,
    "وثائقي" to 99, "Documentary" to 99,
    "دراما" to 18, "Drama" to 18,
    "عائلي" to 10751, "عائلة" to 10751, "Family" to 10751,
    "فانتازيا" to 14, "خيال" to 14, "Fantasy" to 14,
    "تاريخ" to 36, "تاريخي" to 36, "History" to 36,
    "رعب" to 27, "Horror" to 27,
    "موسيقى" to 10402, "Music" to 10402,
    "غموض" to 9648, "ألغاز" to 9648, "Mystery" to 9648,
    "رومانسي" to 10749, "رومانسية" to 10749, "Romance" to 10749,
    "خيال علمي" to 878, "Science Fiction" to 878,
    "فيلم تلفزيوني" to 10770, "TV Movie" to 10770,
    "إثارة" to 53, "تشويق" to 53, "Thriller" to 53,
    "حرب" to 10752, "حربي" to 10752, "War" to 10752,
    "غربي" to 37, "Western" to 37,
    // Series-only genres (TMDB TV list): imported rows carry names without ids, and the
    // name path is the only way back to the localized label for them.
    "حركة ومغامرة" to 10759, "Action & Adventure" to 10759,
    "أطفال" to 10762, "Kids" to 10762,
    "أخبار" to 10763, "News" to 10763,
    "واقع" to 10764, "Reality" to 10764,
    "فانتازيا وخيال علمي" to 10765, "Sci-Fi & Fantasy" to 10765,
    "أوبرا الصابون" to 10766, "Soap" to 10766,
    "برامج حوارية" to 10767, "Talk" to 10767,
    "حرب وسياسة" to 10768, "War & Politics" to 10768,
)

/** A stored genre name (payloads keep the source wording) resolved to the canonical label. */
@Composable
fun genreLabel(name: String): String {
    val id = GENRE_SOURCE_IDS[name] ?: return name
    return stringResource(GENRE_LABELS.getValue(id))
}

internal val GENRE_LABELS: Map<Int, Int> = mapOf(
    28 to R.string.genre_28,
    12 to R.string.genre_12,
    16 to R.string.genre_16,
    35 to R.string.genre_35,
    80 to R.string.genre_80,
    99 to R.string.genre_99,
    18 to R.string.genre_18,
    10751 to R.string.genre_10751,
    14 to R.string.genre_14,
    36 to R.string.genre_36,
    27 to R.string.genre_27,
    10402 to R.string.genre_10402,
    9648 to R.string.genre_9648,
    10749 to R.string.genre_10749,
    878 to R.string.genre_878,
    10770 to R.string.genre_10770,
    53 to R.string.genre_53,
    10752 to R.string.genre_10752,
    37 to R.string.genre_37,
    10759 to R.string.genre_10759,
    10762 to R.string.genre_10762,
    10763 to R.string.genre_10763,
    10764 to R.string.genre_10764,
    10765 to R.string.genre_10765,
    10766 to R.string.genre_10766,
    10767 to R.string.genre_10767,
    10768 to R.string.genre_10768,
)
