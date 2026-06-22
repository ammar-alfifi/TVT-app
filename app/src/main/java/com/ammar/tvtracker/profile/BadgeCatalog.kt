package com.ammar.tvtracker.profile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

data class BadgeDef(
    val id: String,
    val category: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val tier: String,
    val points: Int,
    val condition: (BadgeStats) -> Boolean,
)

data class BadgeStats(
    val moviesWatched: Int = 0,
    val seriesWatched: Int = 0,
    val totalRatings: Int = 0,
    val perfectRatings: Int = 0,
    val highRatings: Int = 0,
    val lowRatings: Int = 0,
    val totalLikes: Int = 0,
    val hasCloud: Boolean = false,
    val hasFavoritePerson: Boolean = false,
    val hasNotificationSub: Boolean = false,
    val classicMoviesCount: Int = 0,
)

object BadgeCatalog {
    val all: List<BadgeDef> = listOf(
        // WATCHING — المشاهدة
        BadgeDef("watch_first_movie", "watching", "شاهد أول فيلم", "شاهد فيلمك الأول على المنصة", Icons.Default.Movie, "bronze", 10) { it.moviesWatched >= 1 },
        BadgeDef("watch_10_movies", "watching", "شاهد 10 أفلام", "شاهد 10 أفلام أو أكثر", Icons.Default.Movie, "silver", 20) { it.moviesWatched >= 10 },
        BadgeDef("watch_50_movies", "watching", "شاهد 50 فيلم", "شاهد 50 فيلمًا أو أكثر", Icons.Default.Movie, "gold", 50) { it.moviesWatched >= 50 },
        BadgeDef("watch_100_movies", "watching", "شاهد 100 فيلم", "شاهد 100 فيلم أو أكثر", Icons.Default.Movie, "platinum", 100) { it.moviesWatched >= 100 },
        BadgeDef("watch_first_tv", "watching", "شاهد أول مسلسل", "شاهد مسلسلك الأول", Icons.Default.Tv, "bronze", 10) { it.seriesWatched >= 1 },
        BadgeDef("watch_10_tv", "watching", "شاهد 10 مسلسلات", "شاهد 10 مسلسلات أو أكثر", Icons.Default.Tv, "silver", 20) { it.seriesWatched >= 10 },
        BadgeDef("watch_50_tv", "watching", "شاهد 50 مسلسل", "شاهد 50 مسلسلًا أو أكثر", Icons.Default.Tv, "gold", 50) { it.seriesWatched >= 50 },
        BadgeDef("old_school", "watching", "قديم جداً", "شاهد 5 أعمال صدرت قبل 1990", Icons.Default.History, "silver", 30) { it.classicMoviesCount >= 5 },

        // RATING — التقييم
        BadgeDef("first_rating", "rating", "أول تقييم", "قم بتقييم عمل واحد", Icons.Default.Star, "bronze", 10) { it.totalRatings >= 1 },
        BadgeDef("rating_10_perfect", "rating", "تقييم مثالي", "قيّم عمل بتقييم كامل", Icons.Default.Star, "silver", 15) { it.perfectRatings >= 1 },
        BadgeDef("rating_25", "rating", "قيّم 25", "قم بتقييم 25 عملاً", Icons.Default.Star, "silver", 30) { it.totalRatings >= 25 },
        BadgeDef("perfect_10", "rating", "10 تقييمات كاملة", "قيّم 10 أعمال بتقييم كامل", Icons.Default.Star, "gold", 30) { it.perfectRatings >= 10 },
        BadgeDef("rating_100", "rating", "قيّم 100", "قم بتقييم 100 عمل", Icons.Default.Star, "gold", 50) { it.totalRatings >= 100 },
        BadgeDef("harsh_critic", "rating", "ناقد قاسٍ", "أعطِ تقييم نجمة واحدة لعمل ما", Icons.Default.StarBorder, "bronze", 15) { it.lowRatings >= 1 },

        // LIKING — الإعجاب
        BadgeDef("first_like", "liking", "أول إعجاب", "سجل إعجابك بعمل واحد", Icons.Default.FavoriteBorder, "bronze", 10) { it.totalLikes >= 1 },
        BadgeDef("like_25", "liking", "أعجب 25", "سجل إعجابك بـ 25 عملاً", Icons.Default.Favorite, "silver", 25) { it.totalLikes >= 25 },
        BadgeDef("like_100", "liking", "أعجب 100", "سجل إعجابك بـ 100 عمل", Icons.Default.Favorite, "gold", 50) { it.totalLikes >= 100 },

        // SPECIAL — خاص
        BadgeDef("cloud_sync", "special", "مزامنة سحابية", "قم بتسجيل حساب لحفظ بياناتك", Icons.Default.Cloud, "gold", 50) { it.hasCloud },
        BadgeDef("favorite_actor", "special", "ممثل مفضل", "أضف شخصاً إلى مفضلتك", Icons.Default.Person, "bronze", 15) { it.hasFavoritePerson },
        BadgeDef("notification_sub", "special", "متابعة مسلسل", "فعل الإشعارات لمسلسل واحد", Icons.Default.Notifications, "bronze", 15) { it.hasNotificationSub },
    )

    val categories = listOf("all", "watching", "rating", "liking", "special")
    val categoryLabels = mapOf(
        "all" to "الكل",
        "watching" to "المشاهدة",
        "rating" to "التقييم",
        "liking" to "الإعجاب",
        "special" to "خاص",
    )

    val tiers = mapOf(
        "bronze" to BadgeTierInfo("برونز", Color(0xFFCD7F32), Color(0xFFCD7F32).copy(alpha = 0.15f)),
        "silver" to BadgeTierInfo("فضة", Color(0xFFC0C0C0), Color(0xFFC0C0C0).copy(alpha = 0.15f)),
        "gold" to BadgeTierInfo("ذهب", Color(0xFFFFD700), Color(0xFFFFD700).copy(alpha = 0.15f)),
        "platinum" to BadgeTierInfo("بلاتين", Color(0xFFE5E4E2), Color(0xFFE5E4E2).copy(alpha = 0.15f)),
    )

    data class BadgeTierInfo(val label: String, val color: Color, val bgColor: Color)

    data class LevelInfo(val name: String, val nextThreshold: Int, val progress: Float)

    fun getLevelInfo(totalPoints: Int): LevelInfo {
        return when {
            totalPoints >= 300 -> LevelInfo("أسطوري", 300, 1f)
            totalPoints >= 150 -> LevelInfo("محترف", 300, (totalPoints - 150).toFloat() / 150)
            totalPoints >= 75 -> LevelInfo("خبير", 150, (totalPoints - 75).toFloat() / 75)
            totalPoints >= 30 -> LevelInfo("هاوي", 75, (totalPoints - 30).toFloat() / 45)
            else -> LevelInfo("مبتدئ", 30, totalPoints.toFloat() / 30)
        }
    }
}
