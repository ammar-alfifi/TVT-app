package com.alfifi.tvtracker.core.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * The debounce is the difference between one document per edit and a rate limit. The test drives
 * the same operator the scheduler uses, with the same constant, under virtual time.
 */
@OptIn(FlowPreview::class)
class BackupTriggerPolicyTest {

    @Test
    fun `a burst of writes collapses into one trigger`() = runTest {
        val writes = flow {
            emit("drag")
            delay(1_000)
            emit("drag")
            delay(1_000)
            emit("drag")
        }

        val collected = writes.debounce(BackupTriggerPolicy.DEBOUNCE_MILLIS).toList()

        assertThat(collected).containsExactly("drag")
    }

    @Test
    fun `two quiet writes are two triggers`() = runTest {
        val writes = flow {
            emit("first")
            delay(BackupTriggerPolicy.DEBOUNCE_MILLIS + 1)
            emit("second")
        }

        val collected = writes.debounce(BackupTriggerPolicy.DEBOUNCE_MILLIS).toList()

        assertThat(collected).containsExactly("first", "second").inOrder()
    }

    @Test
    fun `the window matches the web's five seconds`() {
        assertThat(BackupTriggerPolicy.DEBOUNCE_MILLIS).isEqualTo(5_000L)
    }

    @Test
    fun `only a signed-in account uploads`() {
        assertThat(BackupTriggerPolicy.shouldEnqueue(hasSession = false)).isFalse()
        assertThat(BackupTriggerPolicy.shouldEnqueue(hasSession = true)).isTrue()
    }

    @Test
    fun `every table the backup reads is watched`() {
        assertThat(BackupTriggerPolicy.WATCHED_TABLES.asList()).containsExactly(
            "custom_lists",
            "custom_list_items",
            "list_folders",
            "smart_list_definitions",
            "smart_list_exclusions",
            "user_media",
            "episodes", // WebExportRepositoryImpl reads marked episodes into `episodeProgress`.
            "favorite_people",
            "notification_follows",
            "season_numbering", // each episode's exported season total is the seal's count.
        )
    }
}
