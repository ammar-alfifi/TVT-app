package com.alfifi.tvtracker.feature.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime

class BackupFileTest {

    @Test
    fun `backup file name is a json name with a sortable timestamp`() {
        val name = backupFileName(LocalDateTime.of(2026, 11, 25, 12, 34, 56))

        assertThat(name).isEqualTo("WatchTracker-backup-20261125-123456.json")
        assertThat(name).matches("[A-Za-z0-9.-]+\\.json")
    }

    @Test
    fun `writes the exact utf8 payload and closes the stream`() {
        val payload = """{"name":"عمار","items":[]}"""
        val output = TrackingOutputStream()

        assertThat(writeBackup(payload, output)).isTrue()
        assertThat(output.closed).isTrue()
        assertThat(output.toString(Charsets.UTF_8)).isEqualTo(payload)
    }

    @Test
    fun `reports a failed write instead of claiming the backup was saved`() {
        val output = object : OutputStream() {
            override fun write(value: Int) {
                throw IOException("disk full")
            }
        }

        assertThat(writeBackup("{}", output)).isFalse()
    }

    private class TrackingOutputStream : ByteArrayOutputStream() {
        var closed = false

        override fun close() {
            closed = true
            super.close()
        }
    }
}
