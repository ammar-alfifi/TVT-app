package com.alfifi.tvtracker.core.notifications.text

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The contract [AndroidNotificationText] depends on: the copy is rebuilt when — and only when — the
 * language or the zone moves. Notification text used to hold its context and formatter as
 * constructor fields, so the language the process started in was the language it kept forever; the
 * device only shows that with an emulator, the keying rule is what a JVM test can pin.
 */
class KeyedSnapshotTest {

    @Test
    fun `the value is built once while the key holds`() {
        var builds = 0
        val snapshot = KeyedSnapshot(keyOf = { "ar" }, create = { ++builds })

        assertThat(snapshot.get()).isEqualTo(1)
        assertThat(snapshot.get()).isEqualTo(1)
        assertThat(builds).isEqualTo(1)
    }

    @Test
    fun `a moved key rebuilds the value`() {
        var key = "ar"
        var builds = 0
        val snapshot = KeyedSnapshot(keyOf = { key }, create = { "copy-${++builds}" })

        assertThat(snapshot.get()).isEqualTo("copy-1")
        key = "en"
        assertThat(snapshot.get()).isEqualTo("copy-2")
        // ...and the rebuilt value is cached again under the new key.
        assertThat(snapshot.get()).isEqualTo("copy-2")
        assertThat(builds).isEqualTo(2)
    }

    @Test
    fun `the key is read on every access, never captured`() {
        var reads = 0
        val snapshot = KeyedSnapshot(
            keyOf = {
                reads++
                "ar"
            },
            create = { "built" },
        )

        snapshot.get()
        snapshot.get()

        assertThat(reads).isEqualTo(2)
    }
}
