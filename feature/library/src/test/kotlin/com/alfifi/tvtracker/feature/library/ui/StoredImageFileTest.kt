package com.alfifi.tvtracker.feature.library.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The guard that decides which file a removed poster may delete.
 *
 * A wrong answer here deletes a user's web-imported picture, so the cases below are the contract:
 * this app's own copies go, everything else stays.
 */
class StoredImageFileTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val filesDir: File get() = temporaryFolder.root

    @Test
    fun `a copy under the image store is ours`() {
        val file = imageFile("list-images/poster.jpg")

        assertThat(storedImageFile(filesDir, storedPath(file))).isEqualTo(file)
    }

    @Test
    fun `a web poster under another directory is not ours`() {
        val file = imageFile("web-images/poster.jpg")

        assertThat(storedImageFile(filesDir, storedPath(file))).isNull()
    }

    @Test
    fun `a sibling directory that shares the prefix is not ours`() {
        val file = imageFile("list-images-old/poster.jpg")

        assertThat(storedImageFile(filesDir, storedPath(file))).isNull()
    }

    @Test
    fun `a remote address is never a file to delete`() {
        assertThat(storedImageFile(filesDir, "https://example.com/poster.jpg")).isNull()
    }

    @Test
    fun `a missing path is nothing to delete`() {
        assertThat(storedImageFile(filesDir, null)).isNull()
    }

    /** The value the app stores: `Uri.fromFile` writes the same three slashes. */
    private fun storedPath(file: File): String = "file://" + file.absolutePath

    /** A real file under [relative], so the guard is asked about paths that exist. */
    private fun imageFile(relative: String): File =
        File(filesDir, relative).apply {
            parentFile?.mkdirs()
            writeText("x")
        }
}
