package com.alfifi.tvtracker.core.ui.share

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ShareTempFileTest {

    /** A root holding a `share/` directory and a sibling escape hatch, cleaned up by the caller. */
    private fun fixture(): Pair<File, File> {
        val root = Files.createTempDirectory("share-temp-test").toFile()
        val shareDir = File(root, "share").apply { mkdirs() }
        return root to shareDir
    }

    @Test
    fun `a temp file directly inside the share directory is deleted`() {
        val (root, shareDir) = fixture()
        try {
            val file = File(shareDir, "card.png").apply { writeBytes(byteArrayOf(1)) }

            assertTrue(deleteShareTempFile(shareDir, file))
            assertFalse(file.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `a file outside the share directory is refused untouched`() {
        val (root, shareDir) = fixture()
        try {
            val outside = File(root, "keep.png").apply { writeBytes(byteArrayOf(1)) }

            assertFalse(deleteShareTempFile(shareDir, outside))
            assertTrue(outside.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `a nested file is refused even though it sits under the share directory`() {
        val (root, shareDir) = fixture()
        try {
            val nestedDir = File(shareDir, "nested").apply { mkdirs() }
            val nested = File(nestedDir, "card.png").apply { writeBytes(byteArrayOf(1)) }

            assertFalse(deleteShareTempFile(shareDir, nested))
            assertTrue(nested.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `a parent hop that lands outside is refused`() {
        val (root, shareDir) = fixture()
        try {
            val outside = File(root, "keep.png").apply { writeBytes(byteArrayOf(1)) }
            val hopping = File(shareDir, "../keep.png")

            assertFalse(deleteShareTempFile(shareDir, hopping))
            assertTrue(outside.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `the share directory itself and a missing file are refused`() {
        val (root, shareDir) = fixture()
        try {
            assertFalse(deleteShareTempFile(shareDir, shareDir))
            assertFalse(deleteShareTempFile(shareDir, File(shareDir, "gone.png")))
            assertTrue(shareDir.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
