package com.ammar.tvtracker.profile

/**
 * تمثيل بيانات المعاينة لقائمة أو مجلد واحد.
 */
data class ListPreview(
    /**
     * مسار URL للبوستر الأساسي (أول عنصر داخل القائمة),
     * أو أول بوستر من الأبناء إذا كان هذا عنصر مُجلد فرعي.
     */
    val posterPath: String? = null,

    /**
     * للمجلدات فقط: مسارات البوسترات الأبناء (حتى 4) لعرض شبكي.
     * فارغة للقوائم العادية.
     */
    val childPreviews: List<String> = emptyList(),

    /**
     * true = هذا العنصر مجلد (folder), false = قائمة (list).
     */
    val isFolder: Boolean = false,
)

/**
 * تمثيل معبّر لمعرّف عنصر واحد داخل `itemsJson`.
 */
data class ListItemId(
    val raw: String,
    val type: String, // "tv", "movie", "series", "person", ...
    val id: Int,
    val seasonNum: Int? = null,
    val episodeNum: Int? = null,
)