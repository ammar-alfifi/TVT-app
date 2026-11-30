package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * BUG-07: the hub's preview cache is keyed by a catalog epoch that moves on every write, and the
 * old map kept every past epoch — one entry per smart list per write, for the life of the process.
 *
 * These tests pin the bound, not just the lookup: the third one fails on the unbounded map.
 */
class SmartPreviewCacheTest {

    private val cache = SmartPreviewCache()

    private fun key(listId: Long, epoch: Int, hideAdult: Boolean = true) = SmartPreviewKey(
        listId = listId,
        rules = SmartListRules(),
        hideAdult = hideAdult,
        epoch = epoch,
    )

    @Test
    fun `a preview is reused within the same epoch`() {
        val key = key(listId = 1, epoch = 7)
        cache[key] = SmartListPreview(itemCount = 12, coverPath = "p.jpg")

        assertThat(cache[key]).isEqualTo(SmartListPreview(12, "p.jpg"))
    }

    @Test
    fun `different smart lists coexist inside one epoch`() {
        cache[key(listId = 1, epoch = 7)] = SmartListPreview(1, null)
        cache[key(listId = 2, epoch = 7)] = SmartListPreview(2, null)

        assertThat(cache.size).isEqualTo(2)
    }

    @Test
    fun `a new epoch drops the previous one instead of growing the map`() {
        // The write pattern that leaked: one preview per epoch, epoch after epoch.
        (0 until 100).forEach { epoch ->
            cache[key(listId = 1, epoch = epoch)] = SmartListPreview(epoch, null)
        }

        assertThat(cache.size).isEqualTo(1)
        // A stale key must not be served: the epoch is part of the identity.
        assertThat(cache[key(listId = 1, epoch = 0)]).isNull()
        // ...and the current epoch still answers.
        cache[key(listId = 1, epoch = 99)] = SmartListPreview(99, null)
        assertThat(cache[key(listId = 1, epoch = 99)]?.itemCount).isEqualTo(99)
    }

    @Test
    fun `the adult filter is part of the identity`() {
        cache[key(listId = 1, epoch = 3, hideAdult = true)] = SmartListPreview(5, null)
        cache[key(listId = 1, epoch = 3, hideAdult = false)] = SmartListPreview(9, null)

        assertThat(cache.size).isEqualTo(2)
        assertThat(cache[key(listId = 1, epoch = 3, hideAdult = false)]?.itemCount).isEqualTo(9)
    }

    @Test
    fun `a late write from an older epoch does not evict the current one`() {
        // A preview computed before a library write can land after it. The older key must miss,
        // not clear the map and move the epoch backwards.
        cache[key(listId = 1, epoch = 5)] = SmartListPreview(5, null)

        cache[key(listId = 1, epoch = 3)] = SmartListPreview(3, null)

        assertThat(cache.size).isEqualTo(1)
        assertThat(cache[key(listId = 1, epoch = 5)]?.itemCount).isEqualTo(5)
        assertThat(cache[key(listId = 1, epoch = 3)]).isNull()
    }
}
