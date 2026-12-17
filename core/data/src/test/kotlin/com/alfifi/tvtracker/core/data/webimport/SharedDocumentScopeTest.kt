package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class SharedDocumentScopeTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val document =
        """
        {
          "_profile": {"username": "ammar", "passwordHash": "secret", "profileImage": "data:image/jpeg;base64,AA"},
          "_shareTokens": {"t1": {"type": "profile", "nolists": false}},
          "cloud_password_hash": "hash",
          "telegram_sync_code": "999",
          "customTabs": "[{\"id\":\"folder-a\",\"type\":\"folder\",\"tabName\":\"F\"},{\"id\":\"list-a\",\"type\":\"list\",\"tabName\":\"A\",\"parentId\":\"folder-a\"},{\"id\":\"folder-b\",\"type\":\"folder\",\"tabName\":\"G\"},{\"id\":\"list-b\",\"type\":\"list\",\"tabName\":\"B\",\"parentId\":\"folder-b\"}]",
          "customTabItems_list-a": "[\"movie:1\"]",
          "customTabItems_list-b": "[\"movie:2\"]",
          "personalRating_list-a_movie:1": "{\"rating\":8,\"liked\":true,\"review\":\"a\",\"watchedDate\":null}",
          "personalRating_list-b_movie:2": "{\"rating\":5,\"liked\":false,\"review\":\"b\",\"watchedDate\":null}",
          "personalRating_movie:9": "{\"rating\":7,\"liked\":false,\"review\":\"g\",\"watchedDate\":null}",
          "listPoster_list-a_movie:1": "https://image.tmdb.org/t/p/w500/a.jpg",
          "listPoster_list-b_movie:2": "https://image.tmdb.org/t/p/w500/b.jpg",
          "rating_movie_9": "7",
          "mlate": "[9]",
          "smartLists": "{\"list-a\":{\"v\":1,\"definition\":{}},\"list-b\":{\"v\":1,\"definition\":{}}}"
        }
        """.trimIndent()

    @Test
    fun `a profile token never receives credentials, tokens or another account's secrets`() {
        val scoped = SharedDocumentScope.profile(document, noLists = false)!!
        assertThat(scoped).doesNotContain("secret")
        assertThat(scoped).doesNotContain("cloud_password_hash")
        assertThat(scoped).doesNotContain("_shareTokens")
        assertThat(scoped).doesNotContain("telegram_sync_code")
        val root = json.parseToJsonElement(scoped).jsonObject
        val profile = root["_profile"]!!.jsonObject
        assertThat(profile["username"].toString()).contains("ammar")
        assertThat(profile.keys).containsExactly("username", "profileImage")
        assertThat(root).containsKey("customTabs")
    }

    @Test
    fun `a no-lists profile keeps the wider shelves and drops every list and its private rows`() {
        val scoped = SharedDocumentScope.profile(document, noLists = true)!!
        val root = json.parseToJsonElement(scoped).jsonObject
        assertThat(root).doesNotContainKey("customTabs")
        assertThat(root.keys.none { it.startsWith("customTabItems_") }).isTrue()
        assertThat(root.keys.none { it.startsWith("listPoster_") }).isTrue()
        assertThat(root.keys).containsNoneOf(
            "personalRating_list-a_movie:1",
            "personalRating_list-b_movie:2",
            "smartLists",
        )
        assertThat(root).containsKey("personalRating_movie:9")
        assertThat(root).containsKey("rating_movie_9")
        assertThat(root).containsKey("mlate")
    }

    @Test
    fun `a list token keeps only the granted list, its folder chain and its own rows`() {
        val scoped = SharedDocumentScope.onlyList(document, "A", "list-a")!!
        val root = json.parseToJsonElement(scoped).jsonObject
        val tabs = root["customTabs"].toString()
        assertThat(tabs).contains("folder-a")
        assertThat(tabs).contains("list-a")
        assertThat(tabs).doesNotContain("folder-b")
        assertThat(tabs).doesNotContain("list-b")
        assertThat(root).containsKey("customTabItems_list-a")
        assertThat(root).doesNotContainKey("customTabItems_list-b")
        assertThat(root).containsKey("personalRating_list-a_movie:1")
        assertThat(root).doesNotContainKey("personalRating_list-b_movie:2")
        assertThat(root).containsKey("listPoster_list-a_movie:1")
        assertThat(root).doesNotContainKey("listPoster_list-b_movie:2")
        assertThat(scoped).doesNotContain("قائمة") // no list names leaked besides the tab itself
        assertThat(root.keys).containsNoneOf(
            "rating_movie_9",
            "mlate",
            "personalRating_movie:9",
        )
        val smart = root["smartLists"].toString()
        assertThat(smart).contains("list-a")
        assertThat(smart).doesNotContain("list-b")
    }

    @Test
    fun `a stable list id survives a renamed list while the old name would miss`() {
        val renamed = document.replace("\\\"tabName\\\":\\\"A\\\"", "\\\"tabName\\\":\\\"Renamed\\\"")
        assertThat(SharedDocumentScope.onlyList(renamed, "A", "list-a")).isNotNull()
        assertThat(SharedDocumentScope.onlyList(renamed, "A", null)).isNull()
    }

    @Test
    fun `a list token for a deleted list yields null instead of a wider document`() {
        assertThat(SharedDocumentScope.onlyList(document, "Missing", "missing-id")).isNull()
    }
}
