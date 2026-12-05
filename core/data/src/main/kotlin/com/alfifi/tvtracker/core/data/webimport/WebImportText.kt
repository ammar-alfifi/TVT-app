package com.alfifi.tvtracker.core.data.webimport

import android.content.Context
import com.alfifi.tvtracker.core.data.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The copy the importer writes into stored names and user-visible warnings.
 *
 * Parsing stays a pure JVM function: it asks for text through this interface instead of reaching
 * for a `Context`, so a unit test can hand over stable text and the app can hand over the user's
 * language. Without it, an English-language phone imported a malformed web backup into a folder
 * literally named «مجلد» and read every warning in Arabic.
 */
interface WebImportText {
    fun listFallback(): String
    fun sharedListFallback(): String
    fun folderFallback(): String
    fun unreadableTabs(): String
    fun unreadableItems(): String
    fun unreadableEpisodes(): String
    fun unreadableSmartLists(): String
    fun unreadableValue(key: String): String
    fun unreadableRef(key: String): String
}

/** Fixed copy for tests and for callers that parse a payload outside Android. */
object DefaultWebImportText : WebImportText {
    override fun listFallback(): String = "قائمة"
    override fun sharedListFallback(): String = "قائمة مشتركة"
    override fun folderFallback(): String = "مجلد"
    override fun unreadableTabs(): String = "تعذّرت قراءة إحدى القوائم."
    override fun unreadableItems(): String = "تعذّر قراءة عناصر إحدى القوائم."
    override fun unreadableEpisodes(): String = "تعذّرت قراءة سجل الحلقات."
    override fun unreadableSmartLists(): String = "تعذّرت قراءة إحدى القوائم الذكية."
    override fun unreadableValue(key: String): String = "قيمة غير مفهومة: $key"
    override fun unreadableRef(key: String): String = "مرجع غير مفهوم: $key"
}

/** Resource-backed copy, localized the same way as the app's other generated text. */
@Singleton
class AndroidWebImportText @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : WebImportText {
    override fun listFallback(): String = context.getString(R.string.web_import_fallback_list)
    override fun sharedListFallback(): String = context.getString(R.string.web_import_fallback_shared_list)
    override fun folderFallback(): String = context.getString(R.string.web_import_fallback_folder)
    override fun unreadableTabs(): String = context.getString(R.string.web_import_warning_tabs)
    override fun unreadableItems(): String = context.getString(R.string.web_import_warning_items)
    override fun unreadableEpisodes(): String = context.getString(R.string.web_import_warning_episodes)
    override fun unreadableSmartLists(): String = context.getString(R.string.web_import_warning_smart_lists)
    override fun unreadableValue(key: String): String = context.getString(R.string.web_import_warning_value, key)
    override fun unreadableRef(key: String): String = context.getString(R.string.web_import_warning_ref, key)
}
