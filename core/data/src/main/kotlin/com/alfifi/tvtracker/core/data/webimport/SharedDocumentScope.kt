package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

private val SCOPE_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * Cuts an account document down to what one share token actually grants before it leaves the
 * repository. The transport still downloads the owner's document (the token map lives inside it),
 * but the caller only ever receives this scoped copy — never the raw document, its password hash,
 * its own share tokens, hidden lists or another list.
 *
 * Pure and JSON-shaped: the same web wire format both the uploader and recipient speak, with no
 * Android or repository dependency. Failures return null so the caller can answer CORRUPT_PAYLOAD.
 */
object SharedDocumentScope {

    /**
     * The public profile document for a profile token: secrets removed; with [noLists] every list
     * (and its private per-list rows, posters) removed, leaving only the wider shelves/counters.
     */
    fun profile(text: String, noLists: Boolean): String? = runCatching {
        val root = SCOPE_JSON.parseToJsonElement(text).jsonObject
        val cleaned = root.toMutableMap()
        stripSecrets(cleaned)
        if (!noLists) {
            JsonObject(cleaned).toString()
        } else {
            val kept = cleaned.filterKeys(::keepForProfileWithoutLists)
            JsonObject(kept).toString()
        }
    }.getOrNull()

    /**
     * One named list alone, with the folder chain it lives in and the personal rows/posters written
     * on that list's own items. Everything else — other lists, title ratings, watchlist, episode
     * progress, subscriptions, notification history — is dropped.
     */
    @Suppress("CyclomaticComplexMethod") // one scoped whitelist: each branch names one allowed key
    fun onlyList(text: String, listName: String, listId: String? = null): String? = runCatching {
        val root = SCOPE_JSON.parseToJsonElement(text).jsonObject
        val tabsElement = root[WebPayloadRules.KEY_TABS]
        val tabsText = tabsElement?.let(::stringContent) ?: return@runCatching null
        val tabs = SCOPE_JSON.parseToJsonElement(tabsText).jsonArray
        val target = findListTab(tabs, listName, listId) ?: return@runCatching null
        val keptTabs = target.ancestors + target.tab
        // Keep the original tab order so folders precede their lists as the writer emits them.
        val keptElements = tabs.filter { element ->
            val tab = element as? JsonObject ?: return@filter false
            keptTabs.any { kept -> kept === tab || kept == tab }
        }
        val kept = mutableMapOf<String, JsonElement>()
        root.forEach { (key, value) ->
            if (key == WebPayloadRules.KEY_TABS) {
                kept[key] = JsonPrimitive(JsonArray(keptElements).toString())
            } else {
                keptEntry(key, value, target.itemKey)?.let { kept[key] = it }
            }
        }
        stripSecrets(kept)
        JsonObject(kept).toString()
    }.getOrNull()
}

/** The entries a one-list document may retain; null means the key is outside the grant. */
@Suppress("CyclomaticComplexMethod") // one scoped whitelist: each branch names one allowed key
private fun keptEntry(key: String, value: JsonElement, targetItemKey: String): JsonElement? = when {
    key == WebPayloadRules.KEY_PROFILE ||
        key == "cloud_profile_image" ||
        key == WebPayloadRules.KEY_INDEX_SCALE -> value

    key == WebPayloadRules.KEY_ITEMS_PREFIX + targetItemKey -> value
    key.startsWith(WebPayloadRules.KEY_PERSONAL_PREFIX + targetItemKey + "_") -> value
    key.startsWith(WebPayloadRules.KEY_PERSONAL_PREFIX + "shared_") -> value
    key.startsWith("listPoster_" + targetItemKey + "_") -> value
    key.startsWith("listSecondaryPoster_" + targetItemKey + "_") -> value
    key.startsWith("listPoster_shared_") -> value
    key.startsWith("listSecondaryPoster_shared_") -> value
    key == WebPayloadRules.KEY_SMART_LISTS -> filterSmartLists(value, targetItemKey)
    else -> null
}

/** Removes credentials and the owner's own share tokens from any public copy. */
private fun stripSecrets(root: MutableMap<String, JsonElement>) {
    root.keys.filter { key -> key.contains("sync_code") }.forEach(root::remove)
    root.remove(WebPayloadRules.KEY_PROFILE)?.let { profile ->
        sanitizedProfile(profile)?.let { root[WebPayloadRules.KEY_PROFILE] = it }
    }
    root.remove("cloud_password_hash")
    root.remove("cloud_username")
    root.remove("_shareTokens")
    val avatar = root.remove("cloud_profile_image")
    val image = avatar?.let(::stringContent).orEmpty().trim()
    if (image.isNotEmpty() && image != "null" && isPortableAvatar(image)) {
        root["cloud_profile_image"] = JsonPrimitive(image)
    }
}

/** `_profile` with only the display identity and avatar: never the password verifier. */
private fun sanitizedProfile(element: JsonElement): JsonObject? {
    val obj = when (element) {
        is JsonObject -> element
        is JsonPrimitive -> runCatching {
            SCOPE_JSON.parseToJsonElement(element.content).jsonObject
        }.getOrNull()

        else -> null
    } ?: return null
    val kept = mutableMapOf<String, JsonElement>()
    obj["username"]?.let { kept["username"] = it }
    obj["profileImage"]?.let { value ->
        val image = stringContent(value).orEmpty().trim()
        if (image.isEmpty() || image == "null" || isPortableAvatar(image)) {
            kept["profileImage"] = JsonPrimitive(if (image == "null") "" else image)
        }
    }
    return JsonObject(kept)
}

private fun isPortableAvatar(value: String): Boolean =
    value.startsWith("data:image/") ||
        value.startsWith("https://") ||
        (value.startsWith("/") && !value.startsWith("//") && !value.contains("://"))

private fun keepForProfileWithoutLists(key: String): Boolean = when {
    key == WebPayloadRules.KEY_PROFILE || key == "cloud_profile_image" -> true
    key == WebPayloadRules.KEY_INDEX_SCALE -> true
    key == WebPayloadRules.KEY_WATCHLIST_MOVIES || key == WebPayloadRules.KEY_WATCHLIST_SERIES -> true
    key.startsWith(WebPayloadRules.KEY_PERSONAL_PREFIX) -> {
        val remainder = key.removePrefix(WebPayloadRules.KEY_PERSONAL_PREFIX)
        remainder.startsWith("shared_") || parseListItemKey(remainder) != null
    }
    WebPayloadRules.FLAT_PREFIXES.any { prefix -> key.startsWith(prefix) } -> true
    else -> false
}

/** Keeps the one smart-list definition linked to the shared list (never other lists' rules). */
private fun filterSmartLists(element: JsonElement, targetItemKey: String): JsonElement? {
    val kept = stringContent(element)?.let { raw ->
        runCatching { SCOPE_JSON.parseToJsonElement(raw).jsonObject }.getOrNull()
    }?.filterKeys { key -> key == targetItemKey }.orEmpty()
    return kept.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(JsonObject(it).toString()) }
}

private data class TargetListTab(
    val tab: JsonObject,
    val itemKey: String,
    /** The folder chain from the outermost ancestor down to the target's direct parent. */
    val ancestors: List<JsonObject>,
)

private fun findListTab(tabs: JsonArray, listName: String, listId: String?): TargetListTab? {
    tabs.forEachIndexed { index, element ->
        val tab = element as? JsonObject ?: return@forEachIndexed
        if (isFolder(tab)) return@forEachIndexed
        val name = stringContent(tab["tabName"])?.takeIf { it.isNotBlank() }
            ?: return@forEachIndexed
        val id = stringContent(tab["id"])?.takeIf { it.isNotBlank() }
        val matches = if (listId != null && id != null) id == listId else name == listName
        if (!matches) return@forEachIndexed
        return TargetListTab(
            tab = tab,
            itemKey = id ?: index.toString(),
            ancestors = ancestorFolders(tabs, tab),
        )
    }
    return null
}

private fun ancestorFolders(tabs: JsonArray, tab: JsonObject): List<JsonObject> {
    val foldersById = mutableMapOf<String, JsonObject>()
    tabs.forEach { element ->
        val obj = element as? JsonObject ?: return@forEach
        if (!isFolder(obj)) return@forEach
        val id = stringContent(obj["id"])?.takeIf { it.isNotBlank() } ?: return@forEach
        foldersById[id] = obj
    }
    val chain = mutableListOf<JsonObject>()
    var parent = stringContent(tab["parentId"])?.takeIf { it.isNotBlank() && it != "null" }
    var guard = 0
    while (parent != null && guard++ < 64) {
        val folder = foldersById[parent] ?: break
        chain += folder
        parent = stringContent(folder["parentId"])?.takeIf { it.isNotBlank() && it != "null" }
    }
    return chain.asReversed()
}

private fun isFolder(tab: JsonObject): Boolean =
    stringContent(tab["type"]).equals("folder", ignoreCase = true)

private fun stringContent(element: JsonElement?): String? =
    (element as? JsonPrimitive)?.content
