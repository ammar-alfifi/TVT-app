package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ListItemRefTest {

    @Test
    fun `every kind produces the web item key`() {
        assertThat(ListItemRef.Movie(278).itemKey).isEqualTo("movie:278")
        assertThat(ListItemRef.Series(1396).itemKey).isEqualTo("tv:1396")
        assertThat(ListItemRef.Season(1396, 2).itemKey).isEqualTo("tv:1396:s2")
        assertThat(ListItemRef.Episode(1396, 2, 5).itemKey).isEqualTo("tv:1396:s2:e5")
        assertThat(ListItemRef.Person(31).itemKey).isEqualTo("person:31")
        assertThat(ListItemRef.Character(personId = 31, workId = 1396).itemKey)
            .isEqualTo("character:31:1396")
        assertThat(ListItemRef.Character(personId = 31, workId = 278, isMovie = true).itemKey)
            .isEqualTo("character:31:278:movie")
    }

    @Test
    fun `every key parses back to its reference`() {
        assertThat(parseListItemKey("movie:278")).isEqualTo(ListItemRef.Movie(278))
        assertThat(parseListItemKey("tv:1396")).isEqualTo(ListItemRef.Series(1396))
        assertThat(parseListItemKey("tv:1396:s2")).isEqualTo(ListItemRef.Season(1396, 2))
        assertThat(parseListItemKey("tv:1396:s2:e5")).isEqualTo(ListItemRef.Episode(1396, 2, 5))
        assertThat(parseListItemKey("person:31")).isEqualTo(ListItemRef.Person(31))
        assertThat(parseListItemKey("character:31:1396"))
            .isEqualTo(ListItemRef.Character(31, 1396, isMovie = false))
        assertThat(parseListItemKey("character:31:278:movie"))
            .isEqualTo(ListItemRef.Character(31, 278, isMovie = true))
    }

    @Test
    fun `malformed keys parse to null`() {
        assertThat(parseListItemKey("")).isNull()
        assertThat(parseListItemKey("movie:")).isNull()
        assertThat(parseListItemKey("movie:abc")).isNull()
        assertThat(parseListItemKey("tv:1396:sX")).isNull()
        assertThat(parseListItemKey("tv:1396:s2:eX")).isNull()
        assertThat(parseListItemKey("character:31")).isNull()
        assertThat(parseListItemKey("unknown:1")).isNull()
    }

    @Test
    fun `round trip is stable for all kinds`() {
        val refs = listOf(
            ListItemRef.Movie(1),
            ListItemRef.Series(2),
            ListItemRef.Season(3, 4),
            ListItemRef.Episode(5, 6, 7),
            ListItemRef.Person(8),
            ListItemRef.Character(9, 10, isMovie = true),
        )
        refs.forEach { ref ->
            assertThat(parseListItemKey(ref.itemKey)).isEqualTo(ref)
        }
    }
}
